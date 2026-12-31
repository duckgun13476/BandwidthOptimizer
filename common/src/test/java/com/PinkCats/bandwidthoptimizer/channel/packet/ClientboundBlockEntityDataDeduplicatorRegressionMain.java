package com.PinkCats.bandwidthoptimizer.channel.packet;

import com.PinkCats.bandwidthoptimizer.channel.algorithm.zstd.KineticStreamingLayer;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.BlockPos;

import java.io.BufferedReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Locale;

/**
 * Unit regression + real 44.7MB production capture replay benchmark for
 * ClientboundBlockEntityDataDeduplicator (measures BOTH wire bytes AND Zstd CPU savings!).
 */
public final class ClientboundBlockEntityDataDeduplicatorRegressionMain {

    public static void main(String[] args) throws Exception {
        testSafetyInvariants();
        replayRealProductionCapture();
        System.out.println("ALL ClientboundBlockEntityDataDeduplicatorRegressionMain TESTS PASSED!");
    }

    private static void testSafetyInvariants() {
        ClientboundBlockEntityDataDeduplicator.resetStatsForTest();
        EmbeddedChannel ch = new EmbeddedChannel();
        ByteBuf buf = Unpooled.buffer(256);
        try {
            long pos = BlockPos.asLong(100, 64, -200);
            byte[] payload1 = new byte[]{1, 2, 3, 4, 5, 6, 7, 8};
            byte[] payload2 = new byte[]{1, 2, 3, 4, 5, 6, 7, 9}; // 1-bit change

            // 1. First send accepted
            buf.clear().writeBytes(payload1);
            var c1 = ClientboundBlockEntityDataDeduplicator.inspectRaw(ch, pos, buf, 0, payload1.length, 1_000L);
            assertTrue(!c1.dropped(), "First BE send must be accepted");
            ClientboundBlockEntityDataDeduplicator.commit(c1);

            // 2. Exact duplicate within refresh window -> dropped & writerIndex rewound!
            buf.clear().writeBytes(payload1);
            var c2 = ClientboundBlockEntityDataDeduplicator.inspectRaw(ch, pos, buf, 0, payload1.length, 2_000_000_000L);
            assertTrue(c2.dropped() && buf.writerIndex() == 0, "Exact duplicate must be dropped and rewind writerIndex");

            // 3. 1-bit changed NBT -> MUST be accepted
            buf.clear().writeBytes(payload2);
            var c3 = ClientboundBlockEntityDataDeduplicator.inspectRaw(ch, pos, buf, 0, payload2.length, 2_500_000_000L);
            assertTrue(!c3.dropped() && buf.writerIndex() == payload2.length, "Changed BE must never be dropped");
            ClientboundBlockEntityDataDeduplicator.commit(c3);

            // 4. After 10s REFRESH_NANOS -> identical payload MUST be re-sent for periodic safety refresh
            buf.clear().writeBytes(payload2);
            var c4 = ClientboundBlockEntityDataDeduplicator.inspectRaw(ch, pos, buf, 0, payload2.length, 13_000_000_000L);
            assertTrue(!c4.dropped(), "Expired baseline must refresh after 10s");
            ClientboundBlockEntityDataDeduplicator.commit(c4);

            // 5. Chunk unload / reload invalidation -> identical payload MUST be re-sent!
            ClientboundBlockEntityDataDeduplicator.invalidateChunk(ch, 100 >> 4, -200 >> 4);
            buf.clear().writeBytes(payload2);
            var c5 = ClientboundBlockEntityDataDeduplicator.inspectRaw(ch, pos, buf, 0, payload2.length, 13_100_000_000L);
            assertTrue(!c5.dropped(), "Invalidated chunk must force re-send");
            ClientboundBlockEntityDataDeduplicator.commit(c5);

            // 6. BlockUpdate pos invalidation -> identical payload MUST be re-sent!
            ClientboundBlockEntityDataDeduplicator.invalidatePos(ch, pos);
            buf.clear().writeBytes(payload2);
            var c6 = ClientboundBlockEntityDataDeduplicator.inspectRaw(ch, pos, buf, 0, payload2.length, 13_200_000_000L);
            assertTrue(!c6.dropped(), "Invalidated BlockPos must force re-send");
        } finally {
            buf.release();
            ch.finishAndReleaseAll();
        }
        System.out.println("  [PASS] testSafetyInvariants (exact dup, 1-bit change, 10s refresh, chunk/pos invalidation)");
    }

    private record BeSample(long posLong, long capturedAtNanos, byte[] payload) {}

    private static void replayRealProductionCapture() throws Exception {
        Path dumpPath = Path.of("D:\\GPT-4\\BandwidthOptimizer-BO-combined\\dump\\packettest-20260404-094728-6eabf199-server_to_client.jsonl");
        if (!Files.exists(dumpPath)) {
            System.out.println("  [SKIP] Production dump not found");
            return;
        }
        List<BeSample> samples = new ArrayList<>(5500);
        try (BufferedReader br = Files.newBufferedReader(dumpPath, StandardCharsets.UTF_8)) {
            String line;
            while ((line = br.readLine()) != null) {
                if (!line.contains("ClientboundBlockEntityDataPacket")) continue;
                JsonObject obj = JsonParser.parseString(line).getAsJsonObject();
                if (!"packet".equals(obj.get("type").getAsString())) continue;
                if (!obj.has("packet_class") || !obj.get("packet_class").getAsString().endsWith("ClientboundBlockEntityDataPacket")) continue;
                long tsNs = obj.get("captured_at_ms").getAsLong() * 1_000_000L;
                JsonObject posObj = obj.getAsJsonObject("packet_fields").getAsJsonObject("f_131690_");
                int x = Integer.parseInt(posObj.get("f_123285_").getAsString());
                int y = Integer.parseInt(posObj.get("f_123286_").getAsString());
                int z = Integer.parseInt(posObj.get("f_123289_").getAsString());
                byte[] raw = Base64.getDecoder().decode(obj.get("serialized_payload_base64").getAsString());
                samples.add(new BeSample(BlockPos.asLong(x, y, z), tsNs, raw));
            }
        }

        // Group A: No BE-Dedup -> BO Streaming Zstd(4, FLUSH)
        long rawA = 0, wireA = 0;
        long t0 = System.nanoTime();
        try (KineticStreamingLayer enc = new KineticStreamingLayer(4, KineticStreamingLayer.FrameTermination.FLUSH);
             KineticStreamingLayer dec = new KineticStreamingLayer(4, KineticStreamingLayer.FrameTermination.FLUSH)) {
            for (BeSample s : samples) {
                rawA += s.payload.length;
                byte[] c = enc.encode(s.payload);
                wireA += c.length;
                dec.decode(c);
            }
        }
        long cpuANs = System.nanoTime() - t0;

        // Group B: With BE-Dedup -> BO Streaming Zstd(4, FLUSH)
        ClientboundBlockEntityDataDeduplicator.resetStatsForTest();
        EmbeddedChannel ch = new EmbeddedChannel();
        ByteBuf buf = Unpooled.buffer(4096);
        long rawB = 0, wireB = 0;
        int sentB = 0, droppedB = 0;
        t0 = System.nanoTime();
        try (KineticStreamingLayer enc = new KineticStreamingLayer(4, KineticStreamingLayer.FrameTermination.FLUSH);
             KineticStreamingLayer dec = new KineticStreamingLayer(4, KineticStreamingLayer.FrameTermination.FLUSH)) {
            for (BeSample s : samples) {
                buf.clear().writeBytes(s.payload);
                var cand = ClientboundBlockEntityDataDeduplicator.inspectRaw(ch, s.posLong, buf, 0, s.payload.length, s.capturedAtNanos);
                if (cand.dropped()) {
                    droppedB++;
                    continue;
                }
                ClientboundBlockEntityDataDeduplicator.commit(cand);
                sentB++;
                rawB += s.payload.length;
                byte[] c = enc.encode(s.payload);
                wireB += c.length;
                dec.decode(c);
            }
        } finally {
            buf.release();
            ch.finishAndReleaseAll();
        }
        long cpuBNs = System.nanoTime() - t0;

        System.out.printf(Locale.ROOT,
            "  [Production Capture Replay: %d real BlockEntityData packets]%n" +
            "    Group A (Baseline BO Zstd4) : sent=%d pkts | raw=%9d B | Zstd4 wire=%7d B | total CPU=%.2f ms%n" +
            "    Group B (+ BE-Dedup)        : sent=%d pkts (-%.1f%%) | raw=%9d B (-%.1f%%) | Zstd4 wire=%7d B (-%.2f%%) | total CPU=%.2f ms (-%.1f%%)%n",
            samples.size(),
            samples.size(), rawA, wireA, cpuANs / 1e6,
            sentB, droppedB * 100.0 / samples.size(),
            rawB, (rawA - rawB) * 100.0 / rawA,
            wireB, (wireA - wireB) * 100.0 / wireA,
            cpuBNs / 1e6, (cpuANs - cpuBNs) * 100.0 / cpuANs);
    }

    private static void assertTrue(boolean cond, String msg) {
        if (!cond) throw new AssertionError(msg);
    }
}
