package com.PinkCats.bandwidthoptimizer.test;

import com.PinkCats.bandwidthoptimizer.channel.ChannelTransportBytePayload;
import com.PinkCats.bandwidthoptimizer.channel.ChannelTransportPacketCodec;
import com.PinkCats.bandwidthoptimizer.channel.ChannelTransportRuntimeGuard;
import com.PinkCats.bandwidthoptimizer.channel.ChannelTransportSession;
import com.PinkCats.bandwidthoptimizer.channel.ChannelTransportStateManager;
import com.PinkCats.bandwidthoptimizer.channel.ChannelTransportStreamingEpochGate;
import com.PinkCats.bandwidthoptimizer.channel.PlayReconfigurationTransportBoundary;
import com.PinkCats.bandwidthoptimizer.channel.access.PacketEncoderFlowAccess;
import com.PinkCats.bandwidthoptimizer.chunk.classify.ChunkHotspotKind;
import com.PinkCats.bandwidthoptimizer.chunk.classify.ChunkLaneKind;
import com.PinkCats.bandwidthoptimizer.chunk.classify.packet.ChunkPacketCoordinate;
import com.PinkCats.bandwidthoptimizer.chunk.integration.transport.ChunkTransportControlFrameSender;
import com.PinkCats.bandwidthoptimizer.chunk.integration.transport.envelope.ChunkTransportEnvelopeCodec;
import com.PinkCats.bandwidthoptimizer.chunk.protocol.hotspot.ChunkHotspotFrame;
import com.PinkCats.bandwidthoptimizer.chunk.protocol.hotspot.ChunkHotspotFrameCodec;
import com.PinkCats.bandwidthoptimizer.chunk.protocol.hotspot.ChunkHotspotFrameOp;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelOutboundHandlerAdapter;
import io.netty.channel.ChannelPromise;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/** Exercise the real control sender, carrier and receiving codec with a deterministic Netty clock. */
public final class ChunkAckBatchRegressionMain {
    private static final boolean BATCH = Boolean.parseBoolean(
            System.getProperty("bandwidthoptimizer.chunk.ackBatch.enabled", "true"));
    private static final boolean STREAM = Boolean.getBoolean("bandwidthoptimizer.streamingZstd");

    public static void main(String[] args) {
        ChannelTransportRuntimeGuard.initialize();
        require(ChannelTransportRuntimeGuard.isTransportAvailable(), ChannelTransportRuntimeGuard.unavailableReason());
        burst(false);
        burst(true);
        if (BATCH && STREAM) {
            ordering();
            boundaries();
            failedWrite();
            delayedFailure();
            missingEncoder();
        }
        System.out.println("ACK regression passed, streaming=" + STREAM + ", batch=" + BATCH);
    }

    private static void burst(boolean varied) {
        try (Link link = new Link()) {
            for (int id = 1; id <= 40; id++) {
                ChunkHotspotFrame original = source(id, 1, varied);
                require(ChunkTransportControlFrameSender.sendAck(link.context, original, "runtime_full_received"),
                        "burst rejected");
            }
            require(!link.channel.outboundMessages().isEmpty(), "threshold never flushed");
            link.tick(16);
            List<ChunkHotspotFrame> frames = link.drain();
            require(frames.size() == 40, "missing or duplicate ACK");
            for (int i = 0; i < frames.size(); i++) {
                ChunkHotspotFrame sent = frames.get(i);
                require(sent.operation() == ChunkHotspotFrameOp.ACK && sent.observedPacketCount() == i + 1
                        && sent.coordinate().equals(ChunkPacketCoordinate.ofChunk(i + 1, 0))
                        && sent.payloadHash().equals(source(i + 1, 1, varied).payloadHash())
                        && sent.reason().equals("runtime_full_received"), "incorrect ACK " + i);
            }
            require(BATCH && STREAM ? link.carriers < 40 : link.carriers == 40, "unexpected carrier count");
            System.out.println("40 ACKs, varied=" + varied + ", carriers=" + link.carriers + ", transport bytes=" + link.bytes);
        }
    }

    private static void ordering() {
        try (Link link = new Link()) {
            link.ack(1);
            link.tick(15);
            require(link.drain().isEmpty(), "early ACK");
            link.ack(2);
            link.tick(1);
            require(link.drain().size() == 2, "deadline extended");
            link.ack(3);
            require(ChunkTransportControlFrameSender.sendNack(link.context, source(4, 1), "miss"), "NACK rejected");
            List<ChunkHotspotFrame> frames = link.drain();
            require(frames.size() == 2 && frames.get(0).operation() == ChunkHotspotFrameOp.ACK
                    && frames.get(1).operation() == ChunkHotspotFrameOp.NACK, "NACK overtook ACK");
            link.ack(5);
            require(ChunkTransportControlFrameSender.sendAck(link.context, source(6, 2), "new_epoch"), "epoch");
            require(link.drain().getFirst().epoch() == 1, "epoch not drained");
            link.tick(16);
            require(link.drain().getFirst().epoch() == 2, "epoch mixed");
            link.ack(7);
            ChannelTransportStreamingEpochGate.closeForEpoch(link.channel, 1, 1);
            link.tick(16);
            require(link.drain().isEmpty(), "closed gate bypassed");
            ChannelTransportStreamingEpochGate.release(link.channel);
            require(link.drain().size() == 1, "gate lost ACK");
        }
    }

    private static void boundaries() {
        try (Link link = new Link()) {
            link.ack(1);
            link.tick(8);
            ChannelTransportStateManager.clearSession(link.channel, "switch");
            link.ack(2);
            link.tick(8);
            require(link.drain().isEmpty(), "stale session timer");
            PlayReconfigurationTransportBoundary.beforeOutboundTransition(link.context);
            require(link.drain().getFirst().observedPacketCount() == 2, "terminal packet overtook ACK");
            PlayReconfigurationTransportBoundary.acknowledge(link.channel);
            link.ack(3);
            link.encoder.play = false;
            link.tick(16);
            require(link.drain().isEmpty() && link.channel.isActive(), "sent through configuration encoder");
            link.encoder.play = true;
            link.ack(4);
            link.channel.close();
            link.tick(16);
            require(link.drain().isEmpty(), "wrote after close");
        }
    }

    private static void failedWrite() {
        try (Link link = new Link()) {
            link.ack(1);
            link.encoder.reject = true;
            require(!ChunkTransportControlFrameSender.flushPendingAcks(link.channel), "failed write accepted");
            link.channel.runPendingTasks();
            require(!link.channel.isActive() && link.drain().isEmpty(), "failed write silently dropped");
        }
    }

    private static void delayedFailure() {
        try (Link link = new Link()) {
            link.encoder.delay = true;
            link.ack(1);
            link.tick(16);
            require(link.channel.isActive() && link.encoder.delayed != null, "write was not pending");
            link.encoder.delayed.setFailure(new IllegalStateException("simulated delayed write failure"));
            link.channel.runPendingTasks();
            require(!link.channel.isActive(), "delayed write failure ignored");
        }
    }

    private static void missingEncoder() {
        try (Link link = new Link()) {
            link.ack(1);
            link.channel.pipeline().remove("encoder");
            link.tick(16);
            require(!link.channel.isActive(), "missing PLAY encoder silently lost pending ACKs");
        }
    }

    private static ChunkHotspotFrame source(int id, long epoch) {
        return source(id, epoch, false);
    }

    private static ChunkHotspotFrame source(int id, long epoch, boolean varied) {
        byte[] digest = new byte[32];
        new java.util.Random(id).nextBytes(digest);
        String hash = varied ? java.util.HexFormat.of().formatHex(digest) : "a".repeat(64);
        return new ChunkHotspotFrame(ChunkHotspotFrameCodec.PROTOCOL_VERSION, ChunkHotspotFrameOp.PUBLISH_FULL,
                epoch, id, "PLAY", "net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket",
                ChunkHotspotKind.FULL_CHUNK, ChunkLaneKind.FULL, ChunkPacketCoordinate.ofChunk(id, 0),
                400, 1L, 0L, "", hash, 0L, "runtime_full_publish");
    }

    private static final class Link implements AutoCloseable {
        final EmbeddedChannel channel = new EmbeddedChannel();
        final Encoder encoder = new Encoder();
        final ChannelTransportSession receiver = new ChannelTransportSession();
        final ChannelHandlerContext context;
        int carriers;
        int bytes;

        Link() {
            channel.freezeTime();
            channel.pipeline().addLast("encoder", encoder);
            context = channel.pipeline().context("encoder");
            receiver.setCrossFrameZstdEnabled(STREAM);
        }

        void ack(int id) {
            require(ChunkTransportControlFrameSender.sendAck(context, source(id, 1), "runtime_full_received"),
                    "sender rejected " + id);
        }

        void tick(int millis) {
            channel.advanceTimeBy(millis, TimeUnit.MILLISECONDS);
            channel.runScheduledPendingTasks();
        }

        List<ChunkHotspotFrame> drain() {
            List<ChunkHotspotFrame> frames = new ArrayList<>();
            ServerboundCustomPayloadPacket packet;
            while ((packet = channel.readOutbound()) != null) {
                byte[] carrier = ((ChannelTransportBytePayload) packet.payload()).bytes();
                carriers++;
                bytes += carrier.length;
                require(ChannelTransportPacketCodec.isStreamingFrame(carrier) == STREAM, "wrong streaming mode");
                var restored = ChannelTransportPacketCodec.tryUnwrapPacket(receiver, carrier);
                require(restored.restoredPacketCount() <= 16 && restored.restoredPacketBytes() <= 1200,
                        "carrier exceeded window limits");
                for (byte[] envelope : restored.restoredPacketBytesList()) {
                    frames.add(ChunkTransportEnvelopeCodec.decodeEnvelope(channel, envelope).frame());
                }
            }
            return frames;
        }

        @Override
        public void close() {
            channel.finishAndReleaseAll();
            receiver.close();
        }
    }

    private static final class Encoder extends ChannelOutboundHandlerAdapter implements PacketEncoderFlowAccess {
        boolean play = true;
        boolean reject;
        boolean delay;
        ChannelPromise delayed;

        @Override
        public PacketFlow bandwidthoptimizer$getPacketFlow() {
            return PacketFlow.SERVERBOUND;
        }

        @Override
        public boolean bandwidthoptimizer$canEncodePlayPayload() {
            return play;
        }

        @Override
        public void write(ChannelHandlerContext context, Object message, ChannelPromise promise) {
            if (delay) {
                delayed = promise;
            } else if (reject) {
                promise.setFailure(new IllegalStateException("simulated write failure"));
            } else {
                context.write(message, promise);
            }
        }
    }

    private static void require(boolean value, String reason) {
        if (!value) {
            throw new AssertionError(reason);
        }
    }
}
