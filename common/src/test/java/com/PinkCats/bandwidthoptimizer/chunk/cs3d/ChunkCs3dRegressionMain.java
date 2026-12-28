package com.PinkCats.bandwidthoptimizer.chunk.cs3d;

import com.PinkCats.bandwidthoptimizer.chunk.classify.ChunkHotspotKind;
import com.PinkCats.bandwidthoptimizer.chunk.classify.ChunkLaneKind;
import com.PinkCats.bandwidthoptimizer.chunk.classify.packet.ChunkPacketCoordinate;
import com.PinkCats.bandwidthoptimizer.chunk.integration.ChunkInboundDecodeResult;
import com.PinkCats.bandwidthoptimizer.chunk.integration.transport.ChunkTransportDispatcher;
import com.PinkCats.bandwidthoptimizer.chunk.integration.transport.envelope.ChunkTransportEnvelope;
import com.PinkCats.bandwidthoptimizer.chunk.integration.transport.envelope.ChunkTransportEnvelopeCodec;
import com.PinkCats.bandwidthoptimizer.chunk.protocol.hotspot.ChunkHotspotFrame;
import com.PinkCats.bandwidthoptimizer.chunk.protocol.hotspot.ChunkHotspotFrameCodec;
import com.PinkCats.bandwidthoptimizer.chunk.protocol.hotspot.ChunkHotspotFrameOp;
import com.PinkCats.bandwidthoptimizer.chunk.snapshot.ChunkSnapshotFingerprint;
import com.PinkCats.bandwidthoptimizer.chunk.snapshot.ChunkSnapshotFingerprintService;
import io.netty.channel.embedded.EmbeddedChannel;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Random;

/**
 * End-to-end regression suite for native BO CS3D-v2 integration:
 *   1. Bilateral capability negotiation (SERVER_CACHE_SCOPE <-> ACK/BLOOM) + legacy peer compatibility.
 *   2. Bit-exact full-packet round-trip across 16 / 24 / 34 sections (unnamed & named NBT).
 *   3. Checkered architectural section passthrough gate & >256-state fallback.
 *   4. BO ChunkTransportEnvelopeCodec + ChunkTransportDispatcher PUBLISH_FULL decode + SHA-256 verification.
 *   5. Corrupted CS3D payload rejection (zero silent corruption; returns consumeControlFrame + triggers NACK).
 */
public final class ChunkCs3dRegressionMain {

    public static void main(String[] args) {
        testBilateralCapabilityNegotiation();
        testFullPacketDynamicHeightsAndNbt();
        testCheckeredAndHighStateFallback();
        testDispatcherFullRoundTripAndCorruptionRejection();
        System.out.println("ALL ChunkCs3dRegressionMain TESTS PASSED! stats: " + ChunkCs3dCapability.statsSummary());
    }

    private static void testBilateralCapabilityNegotiation() {
        EmbeddedChannel srvCh = new EmbeddedChannel();
        EmbeddedChannel cliCh = new EmbeddedChannel();
        try {
            assertFalse(ChunkCs3dCapability.supported(srvCh), "Server should not assume support before negotiation");
            assertFalse(ChunkCs3dCapability.supported(cliCh), "Client should not assume support before negotiation");

            // 1. Server sends SERVER_CACHE_SCOPE
            ChunkHotspotFrame scopeFrame = makeFrame(ChunkHotspotFrameOp.SERVER_CACHE_SCOPE, "scope_init", 0, "");
            byte[] wireScope = ChunkTransportEnvelopeCodec.encodeEnvelope(srvCh, new ChunkTransportEnvelope(scopeFrame, new byte[0]));
            ChunkTransportEnvelope cliScope = ChunkTransportEnvelopeCodec.decodeEnvelope(cliCh, wireScope);
            assertEquals("scope_init", cliScope.frame().reason(), "Client must strip capability marker cleanly");
            assertTrue(ChunkCs3dCapability.supported(cliCh), "Client must mark CS3D supported after SERVER_CACHE_SCOPE");

            // 2. Client echoes on ACK (works even if persistent cache / BLOOM is disabled!)
            ChunkHotspotFrame ackFrame = makeFrame(ChunkHotspotFrameOp.ACK, "runtime_full_received", 0, "");
            byte[] wireAck = ChunkTransportEnvelopeCodec.encodeEnvelope(cliCh, new ChunkTransportEnvelope(ackFrame, new byte[0]));
            ChunkTransportEnvelope srvAck = ChunkTransportEnvelopeCodec.decodeEnvelope(srvCh, wireAck);
            assertEquals("runtime_full_received", srvAck.frame().reason(), "Server must strip capability marker cleanly");
            assertTrue(ChunkCs3dCapability.supported(srvCh), "Server must mark CS3D supported after client echo");

            // 3. Legacy client (does not echo) leaves server unsupported
            EmbeddedChannel srvLegacy = new EmbeddedChannel();
            ChunkTransportEnvelopeCodec.encodeEnvelope(srvLegacy, new ChunkTransportEnvelope(scopeFrame, new byte[0]));
            byte[] plainAck = ChunkTransportEnvelopeCodec.encodeEnvelope(new ChunkTransportEnvelope(ackFrame, new byte[0]));
            ChunkTransportEnvelopeCodec.decodeEnvelope(srvLegacy, plainAck);
            assertFalse(ChunkCs3dCapability.supported(srvLegacy), "Server must stay false for legacy client");
            srvLegacy.finishAndReleaseAll();
        } finally {
            srvCh.finishAndReleaseAll();
            cliCh.finishAndReleaseAll();
        }
        System.out.println("  [PASS] testBilateralCapabilityNegotiation");
    }

    private static void testFullPacketDynamicHeightsAndNbt() {
        Random rng = new Random(2026);
        for (int sections : new int[]{16, 24, 34}) {
            for (boolean namedNbt : new boolean[]{false, true}) {
                byte[] full = buildSyntheticFullChunk(sections, namedNbt, false, false, rng);
                byte[] encoded = ChunkCs3dFullPacketCodec.tryEncodeFullPacket(full);
                assertTrue(encoded != null, "Expected CS3D encode success for sections=" + sections + ", named=" + namedNbt);
                assertTrue(encoded.length < full.length, "Expected raw size reduction");
                byte[] decoded = ChunkCs3dFullPacketCodec.decodeFullPacket(encoded);
                assertTrue(Arrays.equals(full, decoded), "Bit-exact mismatch for sections=" + sections + ", named=" + namedNbt);
            }
        }
        System.out.println("  [PASS] testFullPacketDynamicHeightsAndNbt (16/24/34 sections x unnamed/named NBT)");
    }

    private static void testCheckeredAndHighStateFallback() {
        Random rng = new Random(99);
        byte[] checkered = buildSyntheticFullChunk(24, false, true, false, rng);
        assertTrue(ChunkCs3dFullPacketCodec.tryEncodeFullPacket(checkered) == null,
                "All-checkered chunk must cleanly fall back to null");

        byte[] gt256 = buildSyntheticFullChunk(24, false, false, true, rng);
        assertTrue(ChunkCs3dFullPacketCodec.tryEncodeFullPacket(gt256) == null,
                ">256-state chunk must cleanly fall back to null");
        System.out.println("  [PASS] testCheckeredAndHighStateFallback");
    }

    private static void testDispatcherFullRoundTripAndCorruptionRejection() {
        ChunkCs3dCapability.resetStatsForTest();
        EmbeddedChannel cliCh = new EmbeddedChannel();
        cliCh.pipeline().addLast("noop", new io.netty.channel.ChannelInboundHandlerAdapter());
        try {
            byte[] full = buildSyntheticFullChunk(34, false, false, false, new Random(7));
            ChunkSnapshotFingerprint fp = ChunkSnapshotFingerprintService.fingerprintOutboundPacket(full);
            byte[] cs3dPayload = ChunkCs3dFullPacketCodec.tryEncodeFullPacket(full);
            assertTrue(cs3dPayload != null, "CS3D encode must succeed");

            // Valid PUBLISH_FULL with CS3D marker -> decodes to exact originalPacketBytes
            ChunkHotspotFrame baseFrame = makeFrame(ChunkHotspotFrameOp.PUBLISH_FULL, "runtime_full_publish", full.length, fp.hashHex());
            ChunkHotspotFrame cs3dFrame = ChunkCs3dCapability.markCs3dPayloadFrame(baseFrame);
            byte[] wire = ChunkTransportEnvelopeCodec.encodeEnvelope(cliCh, new ChunkTransportEnvelope(cs3dFrame, cs3dPayload));

            ChunkInboundDecodeResult res = ChunkTransportDispatcher.tryDecodeInboundPacket(cliCh.pipeline().firstContext(), wire);
            assertTrue(res != null && !res.consumeAsChunkControlFrame(), "Valid CS3D PUBLISH_FULL must passthrough restored packet");
            assertTrue(Arrays.equals(full, res.restoredPacketBytes()), "Dispatcher restored bytes must match original bit-for-bit");

            // Corrupted CS3D payload -> MUST be rejected (consumeAsChunkControlFrame=true, zero silent corruption!)
            byte[] badPayload = Arrays.copyOf(cs3dPayload, cs3dPayload.length);
            badPayload[badPayload.length / 2] ^= 0xFF;
            byte[] badWire = ChunkTransportEnvelopeCodec.encodeEnvelope(cliCh, new ChunkTransportEnvelope(cs3dFrame, badPayload));
            ChunkInboundDecodeResult badRes = ChunkTransportDispatcher.tryDecodeInboundPacket(cliCh.pipeline().firstContext(), badWire);
            assertTrue(badRes != null && badRes.consumeAsChunkControlFrame(), "Corrupted CS3D payload MUST be rejected");
        } finally {
            cliCh.finishAndReleaseAll();
        }
        System.out.println("  [PASS] testDispatcherFullRoundTripAndCorruptionRejection");
    }

    private static ChunkHotspotFrame makeFrame(ChunkHotspotFrameOp op, String reason, int origBytes, String hash) {
        return new ChunkHotspotFrame(
                ChunkHotspotFrameCodec.PROTOCOL_VERSION,
                op,
                1L,
                1L,
                "PLAY",
                "net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket",
                ChunkHotspotKind.FULL_CHUNK,
                ChunkLaneKind.FULL,
                ChunkPacketCoordinate.ofChunk(0, 0),
                origBytes,
                1L,
                1L,
                hash,
                hash,
                0L,
                reason
        );
    }

    private static byte[] buildSyntheticFullChunk(int sections, boolean namedNbt, boolean checkered, boolean gt256, Random rng) {
        ByteArrayOutputStream pkt = new ByteArrayOutputStream(32768);
        writeVarInt(pkt, 0x27);
        writeIntBE(pkt, 0);
        writeIntBE(pkt, 0);
        // Heightmaps NBT
        pkt.write(10);
        if (namedNbt) writeStr(pkt, "");
        pkt.write(12);
        writeStr(pkt, "WORLD_SURFACE");
        writeIntBE(pkt, 37);
        for (int i = 0; i < 37; i++) writeLongBE(pkt, 0x0102030405060708L);
        pkt.write(0);

        ByteArrayOutputStream cd = new ByteArrayOutputStream(16384);
        for (int s = 0; s < sections; s++) {
            if (s >= 6) {
                // Uniform air section
                cd.write(0); cd.write(0); // nonEmpty = 0
                cd.write(0); // bpe = 0
                writeVarInt(cd, 28);
                writeVarInt(cd, 0);
            } else if (gt256 && s == 0) {
                // Direct palette bpe=13 (>256 states)
                cd.write(16); cd.write(0);
                cd.write(13);
                int entriesPerLong = 64 / 13;
                int numLongs = (4096 + entriesPerLong - 1) / entriesPerLong;
                writeVarInt(cd, numLongs);
                for (int l = 0; l < numLongs; l++) writeLongBE(cd, l * 31L);
            } else {
                // 4-bit indirect palette (4 states)
                cd.write(16); cd.write(0);
                cd.write(4);
                writeVarInt(cd, 4);
                writeVarInt(cd, 11); writeVarInt(cd, 20); writeVarInt(cd, 14); writeVarInt(cd, 28);
                writeVarInt(cd, 256); // 4096 / 16 = 256 longs
                int idx = 0;
                for (int l = 0; l < 256; l++) {
                    long w = 0L;
                    for (int e = 0; e < 16; e++, idx++) {
                        int x = idx & 15, z = (idx >>> 4) & 15, y = idx >>> 8;
                        int val;
                        if (checkered) {
                            val = (x + z + y) & 1;
                        } else {
                            // Smooth 3D blob
                            val = (x >= 4 && x < 10 && z >= 4 && z < 10 && y >= 2 && y < 8) ? 1 : 0;
                        }
                        w |= ((long) val) << (e * 4);
                    }
                    writeLongBE(cd, w);
                }
            }
            // Single biome
            cd.write(0);
            writeVarInt(cd, 1);
            writeVarInt(cd, 0);
        }
        byte[] cdBytes = cd.toByteArray();
        writeVarInt(pkt, cdBytes.length);
        pkt.write(cdBytes, 0, cdBytes.length);

        // 0 block entities
        writeVarInt(pkt, 0);
        // Light masks (4 bitsets + 2 realistic 2048B sky light arrays + 1 block light array)
        for (int m = 0; m < 4; m++) writeVarInt(pkt, 0);
        writeVarInt(pkt, 2);
        for (int a = 0; a < 2; a++) {
            writeVarInt(pkt, 2048);
            for (int i = 0; i < 2048; i++) pkt.write((i + a * 17) & 0xFF);
        }
        writeVarInt(pkt, 1);
        writeVarInt(pkt, 2048);
        for (int i = 0; i < 2048; i++) pkt.write(((i / 128) * 17) & 0xFF);
        return pkt.toByteArray();
    }

    private static void writeVarInt(ByteArrayOutputStream out, int v) {
        while ((v & ~0x7F) != 0) { out.write((v & 0x7F) | 0x80); v >>>= 7; }
        out.write(v);
    }
    private static void writeStr(ByteArrayOutputStream out, String s) {
        byte[] b = s.getBytes(StandardCharsets.UTF_8);
        out.write((b.length >>> 8) & 0xFF); out.write(b.length & 0xFF);
        out.write(b, 0, b.length);
    }
    private static void writeIntBE(ByteArrayOutputStream out, int v) {
        out.write(v >>> 24); out.write(v >>> 16); out.write(v >>> 8); out.write(v);
    }
    private static void writeLongBE(ByteArrayOutputStream out, long v) {
        out.write((int) (v >>> 56)); out.write((int) (v >>> 48)); out.write((int) (v >>> 40)); out.write((int) (v >>> 32));
        out.write((int) (v >>> 24)); out.write((int) (v >>> 16)); out.write((int) (v >>> 8)); out.write((int) v);
    }
    private static void assertTrue(boolean cond, String msg) { if (!cond) throw new AssertionError(msg); }
    private static void assertFalse(boolean cond, String msg) { if (cond) throw new AssertionError(msg); }
    private static void assertEquals(Object a, Object b, String msg) { if (!java.util.Objects.equals(a, b)) throw new AssertionError(msg + ": expected=" + a + ", actual=" + b); }
}
