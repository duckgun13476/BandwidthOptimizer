package com.PinkCats.bandwidthoptimizer.test;

import com.PinkCats.bandwidthoptimizer.channel.ChannelTransportPacketCodec;
import com.PinkCats.bandwidthoptimizer.channel.ChannelTransportSession;
import com.PinkCats.bandwidthoptimizer.channel.algorithm.ChannelTransportPayloadLimits;
import io.netty.channel.embedded.EmbeddedChannel;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

public final class CrossFrameZstdRegressionMain {

    private static final int EPOCHS = 12;
    private static final int FRAMES_PER_EPOCH = 64;
    private static final int LOGIN_BURST_EPOCHS = 96;

    private CrossFrameZstdRegressionMain() {}

    public static void main(String[] args) {
        verifyClosedChannelBoundaryReset();
        verifySustainedCrossFrameReuse();
        verifyLargeLoginBurst();
        verifyOutboundFallbackPreservesInboundStream();
        verifyTimeoutFallbackRetainsRecoverySuffix();
        verifyGapRecoveryAndResume();
        verifyEpochFirstFrameSelfSynchronizes();
        verifyNewEpochGapRecoversFromFirstFrame();
        verifyClosedEpochIndependentSpillover();
        verifySoftRetentionLimitKeepsItsClosingFrame();
        verifyHardRetentionLimitRejectsBeforeMutation();
        System.out.println("Cross-frame Zstd regression passed.");
    }

    private static void verifyClosedChannelBoundaryReset() {
        EmbeddedChannel channel = new EmbeddedChannel();
        ChannelTransportSession session = new ChannelTransportSession();
        session.close();
        boolean failedWhileOpen = false;
        try {
            session.resetInboundStreamingEpochIfChannelOpen(channel);
        } catch (IllegalStateException expected) {
            failedWhileOpen = true;
        }
        if (!failedWhileOpen) {
            throw new AssertionError("Closed session on an open channel must remain an error");
        }
        channel.close();
        session.resetInboundStreamingEpochIfChannelOpen(channel);
        channel.finishAndReleaseAll();
    }

    private static void verifySustainedCrossFrameReuse() {
        long independentBytes = 0L;
        long streamingBytes = 0L;
        int restoredFrames = 0;
        try (ChannelTransportSession independentSender = new ChannelTransportSession();
             ChannelTransportSession independentReceiver = new ChannelTransportSession();
             ChannelTransportSession streamingSender = new ChannelTransportSession();
             ChannelTransportSession streamingReceiver = new ChannelTransportSession()) {
            streamingSender.setCrossFrameZstdEnabled(true);
            streamingReceiver.setCrossFrameZstdEnabled(true);

            for (int epochIndex = 0; epochIndex < EPOCHS; epochIndex++) {
                int epoch = streamingSender.outboundStreamingEpoch();
                for (int frameIndex = 0; frameIndex < FRAMES_PER_EPOCH; frameIndex++) {
                    List<byte[]> packets = payload(epochIndex, frameIndex);
                    var independent = ChannelTransportPacketCodec.wrapBatchPackets(independentSender, packets);
                    var streaming = ChannelTransportPacketCodec.wrapBatchPackets(streamingSender, packets);
                    if (independent == null || independent.frameKind() != ChannelTransportPacketCodec.FrameKind.BATCH) {
                        throw new IllegalStateException("Independent batch did not use the END carrier");
                    }
                    if (streaming == null
                            || streaming.frameKind() != ChannelTransportPacketCodec.FrameKind.STREAM_BATCH) {
                        throw new IllegalStateException("Streaming frame metadata changed at epoch " + epoch);
                    }
                    assertRestored(packets, ChannelTransportPacketCodec.tryUnwrapPacket(
                            independentReceiver,
                            independent.transportFrameBytes()
                    ));
                    var restoredStreaming = ChannelTransportPacketCodec.tryUnwrapPacket(
                            streamingReceiver,
                            streaming.transportFrameBytes()
                    );
                    assertRestored(packets, restoredStreaming);
                    if (restoredStreaming.streamingEpoch() != epoch
                            || restoredStreaming.streamingSequence() != frameIndex + 1) {
                        throw new IllegalStateException("Streaming frame metadata changed at epoch " + epoch);
                    }
                    boolean expectedEpochComplete = frameIndex == FRAMES_PER_EPOCH - 1;
                    if (restoredStreaming.streamingEpochComplete() != expectedEpochComplete) {
                        throw new IllegalStateException("Streaming epoch boundary was not carried by its final frame");
                    }
                    independentBytes += independent.zstdBodyBytes();
                    streamingBytes += streaming.zstdBodyBytes();
                    restoredFrames++;
                }

                ChannelTransportSession.StreamingEpochBoundary boundary =
                        streamingSender.outboundStreamingEpochBoundary();
                if (boundary == null
                        || boundary.epoch() != epoch
                        || boundary.lastSequence() != FRAMES_PER_EPOCH
                        || !streamingReceiver.acceptInboundStreamingEpochComplete(
                                boundary.epoch(),
                                boundary.lastSequence())) {
                    throw new IllegalStateException("Streaming epoch did not close cleanly: " + epoch);
                }
                streamingSender.acceptOutboundStreamingEpochOk(boundary.epoch(), boundary.lastSequence());
                streamingSender.restartOutboundStreamingEpoch();
                streamingReceiver.resetInboundStreamingEpoch();
                if (streamingSender.outboundStreamingEpoch() == epoch) {
                    throw new IllegalStateException("Streaming epoch did not advance after acknowledgement");
                }
            }
        }

        if (streamingBytes >= independentBytes) {
            throw new IllegalStateException(
                    "Cross-frame history did not reduce bytes: streaming=" + streamingBytes
                            + ", independent=" + independentBytes
            );
        }
        System.out.printf(
                Locale.ROOT,
                "sustained-reuse: frames=%d, independentBytes=%d, streamingBytes=%d, saved=%.2f%%%n",
                restoredFrames,
                independentBytes,
                streamingBytes,
                100.0D * (independentBytes - streamingBytes) / independentBytes
        );
    }

    private static void verifyGapRecoveryAndResume() {
        try (ChannelTransportSession sender = new ChannelTransportSession();
             ChannelTransportSession receiver = new ChannelTransportSession()) {
            sender.setCrossFrameZstdEnabled(true);
            receiver.setCrossFrameZstdEnabled(true);
            List<ChannelTransportPacketCodec.WrappedTransportFrame> frames = List.of(
                    wrapStreaming(sender, "frame-one"),
                    wrapStreaming(sender, "frame-two"),
                    wrapStreaming(sender, "frame-three"),
                    wrapStreaming(sender, "frame-four")
            );
            int epoch = sender.outboundStreamingEpoch();
            assertRestored(List.of(bytes("frame-one")), ChannelTransportPacketCodec.tryUnwrapPacket(
                    receiver,
                    frames.get(0).transportFrameBytes()
            ));

            try {
                ChannelTransportPacketCodec.tryUnwrapPacket(receiver, frames.get(2).transportFrameBytes());
                throw new IllegalStateException("A missing streaming frame was not detected");
            } catch (ChannelTransportPacketCodec.StreamingRecoveryException expected) {
                if (expected.recoveryRequest().epoch() != epoch
                        || expected.recoveryRequest().expectedSequence() != 2) {
                    throw expected;
                }
            }

            receiver.resetInboundStreamingForRecovery();
            List<ChannelTransportSession.StreamingFallbackBatch> fallback =
                    sender.fallbackOutboundStreamingBatches(epoch, 2);
            if (fallback.size() != 3) {
                throw new IllegalStateException("Recovery did not retain the missing suffix");
            }
            String[] expectedValues = {"frame-two", "frame-three", "frame-four"};
            for (int index = 0; index < fallback.size(); index++) {
                var recoveryFrame = ChannelTransportPacketCodec.wrapStreamingFallbackBatch(sender, fallback.get(index));
                if (recoveryFrame == null
                        || recoveryFrame.frameKind() != ChannelTransportPacketCodec.FrameKind.RECOVERY_BATCH) {
                    throw new IllegalStateException("Recovery suffix was not independently framed");
                }
                assertRestored(List.of(bytes(expectedValues[index])), ChannelTransportPacketCodec.tryUnwrapPacket(
                        receiver,
                        recoveryFrame.transportFrameBytes()
                ));
            }

            sender.restartOutboundStreamingEpoch();
            receiver.resetInboundStreamingEpoch();
            var resumed = wrapStreaming(sender, "resumed-frame");
            var restoredResumed = ChannelTransportPacketCodec.tryUnwrapPacket(
                    receiver,
                    resumed.transportFrameBytes()
            );
            assertRestored(List.of(bytes("resumed-frame")), restoredResumed);
            if (restoredResumed.streamingEpoch() == epoch || restoredResumed.streamingSequence() != 1) {
                throw new IllegalStateException("Recovery did not resume in a fresh streaming epoch");
            }
        }
        System.out.println("gap-recovery: missing suffix restored and fresh epoch resumed");
    }

    private static void verifyEpochFirstFrameSelfSynchronizes() {
        try (ChannelTransportSession sender = new ChannelTransportSession();
             ChannelTransportSession receiver = new ChannelTransportSession()) {
            sender.setCrossFrameZstdEnabled(true);
            receiver.setCrossFrameZstdEnabled(true);

            assertRestored(List.of(bytes("old-epoch")), ChannelTransportPacketCodec.tryUnwrapPacket(
                    receiver,
                    wrapStreaming(sender, "old-epoch").transportFrameBytes()
            ));
            int oldEpoch = sender.outboundStreamingEpoch();
            sender.restartOutboundStreamingEpoch();

            var firstNewEpochFrame = wrapStreaming(sender, "new-epoch-first");
            var restored = ChannelTransportPacketCodec.tryUnwrapPacket(
                    receiver,
                    firstNewEpochFrame.transportFrameBytes()
            );
            assertRestored(List.of(bytes("new-epoch-first")), restored);
            if (restored.streamingEpoch() == oldEpoch || restored.streamingSequence() != 1) {
                throw new IllegalStateException("New epoch first frame did not self-synchronize the receiver");
            }
        }
        System.out.println("epoch-transition: first frame reset the inbound stream without dropping payload");
    }

    private static void verifyNewEpochGapRecoversFromFirstFrame() {
        try (ChannelTransportSession sender = new ChannelTransportSession();
             ChannelTransportSession receiver = new ChannelTransportSession()) {
            sender.setCrossFrameZstdEnabled(true);
            receiver.setCrossFrameZstdEnabled(true);

            assertRestored(List.of(bytes("old-epoch")), ChannelTransportPacketCodec.tryUnwrapPacket(
                    receiver,
                    wrapStreaming(sender, "old-epoch").transportFrameBytes()
            ));
            sender.restartOutboundStreamingEpoch();
            var missingFirst = wrapStreaming(sender, "new-epoch-first");
            var observedSecond = wrapStreaming(sender, "new-epoch-second");

            ChannelTransportPacketCodec.StreamingRecoveryException gap;
            try {
                ChannelTransportPacketCodec.tryUnwrapPacket(receiver, observedSecond.transportFrameBytes());
                throw new IllegalStateException("A new epoch gap skipped its missing first frame");
            } catch (ChannelTransportPacketCodec.StreamingRecoveryException expected) {
                gap = expected;
            }
            if (gap.recoveryRequest().epoch() != sender.outboundStreamingEpoch()
                    || gap.recoveryRequest().expectedSequence() != 1
                    || !receiver.beginInboundStreamingRecovery(gap.recoveryRequest())) {
                throw new IllegalStateException("A new epoch gap exposed the wrong recovery point", gap);
            }

            List<ChannelTransportSession.StreamingFallbackBatch> fallback =
                    sender.fallbackOutboundStreamingBatches(sender.outboundStreamingEpoch(), 1);
            if (fallback.size() != 2) {
                throw new IllegalStateException("New epoch recovery did not retain both frames");
            }
            String[] expectedValues = {"new-epoch-first", "new-epoch-second"};
            for (int index = 0; index < fallback.size(); index++) {
                assertRestored(List.of(bytes(expectedValues[index])), ChannelTransportPacketCodec.tryUnwrapPacket(
                        receiver,
                        ChannelTransportPacketCodec.wrapStreamingFallbackBatch(sender, fallback.get(index))
                                .transportFrameBytes()
                ));
            }
        }
        System.out.println("epoch-transition-gap: recovery retained the new epoch from sequence one");
    }

    private static void verifyOutboundFallbackPreservesInboundStream() {
        try (ChannelTransportSession client = new ChannelTransportSession();
             ChannelTransportSession server = new ChannelTransportSession()) {
            client.setCrossFrameZstdEnabled(true);
            server.setCrossFrameZstdEnabled(true);

            for (int index = 1; index <= 3; index++) {
                String value = "clientbound-before-fallback-" + index;
                assertRestored(List.of(bytes(value)), ChannelTransportPacketCodec.tryUnwrapPacket(
                        client,
                        wrapStreaming(server, value).transportFrameBytes()
                ));
            }

            assertRestored(List.of(bytes("serverbound-awaiting-ack")), ChannelTransportPacketCodec.tryUnwrapPacket(
                    server,
                    wrapStreaming(client, "serverbound-awaiting-ack").transportFrameBytes()
            ));
            client.fallbackOutboundStreamingEpoch();
            if (client.isCrossFrameZstdEnabled()) {
                throw new IllegalStateException("Outbound streaming remained enabled after fallback");
            }

            for (int index = 4; index <= 8; index++) {
                String value = "clientbound-after-fallback-" + index;
                var restored = ChannelTransportPacketCodec.tryUnwrapPacket(
                        client,
                        wrapStreaming(server, value).transportFrameBytes()
                );
                assertRestored(List.of(bytes(value)), restored);
                if (restored.streamingSequence() != index) {
                    throw new IllegalStateException("Opposite-direction sequence was reset by outbound fallback");
                }
            }
        }
        System.out.println("cross-direction-fallback: outbound reset preserved active inbound stream");
    }

    private static void verifyTimeoutFallbackRetainsRecoverySuffix() {
        verifyTimeoutFallbackRetainsRecoverySuffix("clientbound");
        verifyTimeoutFallbackRetainsRecoverySuffix("serverbound");
        System.out.println("timeout-fallback: retained recovery suffix in both directions");
    }

    private static void verifyTimeoutFallbackRetainsRecoverySuffix(String direction) {
        try (ChannelTransportSession sender = new ChannelTransportSession();
             ChannelTransportSession receiver = new ChannelTransportSession()) {
            sender.setCrossFrameZstdEnabled(true);
            receiver.setCrossFrameZstdEnabled(true);
            List<ChannelTransportPacketCodec.WrappedTransportFrame> frames = new java.util.ArrayList<>();
            for (int index = 1; index <= FRAMES_PER_EPOCH; index++) {
                frames.add(wrapStreaming(sender, direction + "-frame-" + index));
            }
            ChannelTransportSession.StreamingEpochBoundary boundary = sender.outboundStreamingEpochBoundary();
            if (boundary == null || boundary.lastSequence() != FRAMES_PER_EPOCH) {
                throw new IllegalStateException("Timeout regression did not close the outbound epoch");
            }

            int missingSequence = FRAMES_PER_EPOCH - 12;
            for (int sequence = 1; sequence < missingSequence; sequence++) {
                assertRestored(List.of(bytes(direction + "-frame-" + sequence)),
                        ChannelTransportPacketCodec.tryUnwrapPacket(receiver, frames.get(sequence - 1).transportFrameBytes()));
            }
            try {
                ChannelTransportPacketCodec.tryUnwrapPacket(receiver, frames.get(missingSequence).transportFrameBytes());
                throw new IllegalStateException("Timeout regression did not detect its injected gap");
            } catch (ChannelTransportPacketCodec.StreamingRecoveryException expected) {
                if (expected.recoveryRequest().epoch() != boundary.epoch()
                        || expected.recoveryRequest().expectedSequence() != missingSequence) {
                    throw expected;
                }
            }

            receiver.resetInboundStreamingForRecovery();
            sender.fallbackOutboundStreamingEpoch();
            if (sender.isCrossFrameZstdEnabled()) {
                throw new IllegalStateException("Timeout fallback did not disable streaming");
            }
            List<ChannelTransportSession.StreamingFallbackBatch> fallback =
                    sender.fallbackOutboundStreamingBatches(boundary.epoch(), missingSequence);
            if (fallback.size() != FRAMES_PER_EPOCH - missingSequence + 1) {
                throw new IllegalStateException("Timeout fallback discarded the retained recovery suffix");
            }
            for (int index = 0; index < fallback.size(); index++) {
                int sequence = missingSequence + index;
                ChannelTransportPacketCodec.WrappedTransportFrame recoveryFrame =
                        ChannelTransportPacketCodec.wrapStreamingFallbackBatch(sender, fallback.get(index));
                assertRestored(List.of(bytes(direction + "-frame-" + sequence)),
                        ChannelTransportPacketCodec.tryUnwrapPacket(receiver, recoveryFrame.transportFrameBytes()));
            }

            sender.restartOutboundStreamingEpoch();
            receiver.resetInboundStreamingEpoch();
            assertRestored(List.of(bytes(direction + "-resumed")), ChannelTransportPacketCodec.tryUnwrapPacket(
                    receiver,
                    wrapStreaming(sender, direction + "-resumed").transportFrameBytes()
            ));
        }
    }

    private static void verifyClosedEpochIndependentSpillover() {
        try (ChannelTransportSession sender = new ChannelTransportSession();
             ChannelTransportSession receiver = new ChannelTransportSession()) {
            sender.setCrossFrameZstdEnabled(true);
            receiver.setCrossFrameZstdEnabled(true);
            for (int index = 0; index < FRAMES_PER_EPOCH; index++) {
                List<byte[]> packets = List.of(bytes("stream-" + index));
                assertRestored(packets, ChannelTransportPacketCodec.tryUnwrapPacket(
                        receiver,
                        wrapStreaming(sender, "stream-" + index).transportFrameBytes()
                ));
            }
            ChannelTransportSession.StreamingEpochBoundary boundary = sender.outboundStreamingEpochBoundary();
            if (boundary == null || !receiver.acceptInboundStreamingEpochComplete(
                    boundary.epoch(),
                    boundary.lastSequence()
            )) {
                throw new IllegalStateException("Streaming epoch did not close before spillover");
            }
            receiver.resetInboundStreamingEpoch();

            List<byte[]> spilloverPackets = List.of(bytes("spillover-one"), bytes("spillover-two"));
            var spillover = ChannelTransportPacketCodec.wrapIndependentBatchPackets(sender, spilloverPackets);
            if (spillover == null || spillover.frameKind() != ChannelTransportPacketCodec.FrameKind.RECOVERY_BATCH) {
                throw new IllegalStateException("Closed epoch spillover was not independently framed");
            }
            assertRestored(spilloverPackets, ChannelTransportPacketCodec.tryUnwrapPacket(
                    receiver,
                    spillover.transportFrameBytes()
            ));
        }
        System.out.println("epoch-spillover: closed epoch continued with an independent batch");
    }

    private static void verifySoftRetentionLimitKeepsItsClosingFrame() {
        byte[] firstPacket = new byte[4 * 1024 * 1024];
        byte[] secondPacket = new byte[4 * 1024 * 1024];
        new java.util.Random(0xB0A7L).nextBytes(firstPacket);
        new java.util.Random(0x57EAFL).nextBytes(secondPacket);
        List<byte[]> packets = List.of(firstPacket, secondPacket);

        try (ChannelTransportSession sender = new ChannelTransportSession();
             ChannelTransportSession receiver = new ChannelTransportSession();
             ChannelTransportSession recoveryReceiver = new ChannelTransportSession()) {
            sender.setCrossFrameZstdEnabled(true);
            receiver.setCrossFrameZstdEnabled(true);
            var closingFrame = ChannelTransportPacketCodec.wrapBatchPackets(sender, packets);
            var restored = ChannelTransportPacketCodec.tryUnwrapPacket(receiver, closingFrame.transportFrameBytes());
            assertRestored(packets, restored);
            if (!restored.streamingEpochComplete()) {
                throw new IllegalStateException("A soft-limit closing frame omitted its epoch boundary");
            }

            ChannelTransportSession.StreamingEpochBoundary boundary = sender.outboundStreamingEpochBoundary();
            if (boundary == null || boundary.lastSequence() != 1) {
                throw new IllegalStateException("A soft-limit closing frame did not close sequence one");
            }
            List<ChannelTransportSession.StreamingFallbackBatch> fallback =
                    sender.fallbackOutboundStreamingBatches(boundary.epoch(), 1);
            if (fallback.size() != 1) {
                throw new IllegalStateException("A soft-limit closing frame was not retained for recovery");
            }
            assertRestored(packets, ChannelTransportPacketCodec.tryUnwrapPacket(
                    recoveryReceiver,
                    ChannelTransportPacketCodec.wrapStreamingFallbackBatch(sender, fallback.get(0)).transportFrameBytes()
            ));
        }
        System.out.println("retention-soft-limit: closing frame retained and recovered byte-for-byte");
    }

    private static void verifyHardRetentionLimitRejectsBeforeMutation() {
        try (ChannelTransportSession sender = new ChannelTransportSession()) {
            byte[] oversizedFallback = new byte[ChannelTransportPayloadLimits.MAX_STREAMING_FRAME_PAYLOAD_BYTES + 1];
            try {
                sender.retainOutboundStreamingFrame(71, 1, new byte[1], 0, oversizedFallback, 0, 0);
                throw new IllegalStateException("An oversized retained fallback was accepted");
            } catch (IllegalArgumentException expected) {
                if (sender.outboundStreamingEpochBoundary() != null) {
                    throw new IllegalStateException("Rejected retention mutated the outbound epoch", expected);
                }
            }
        }
        System.out.println("retention-hard-limit: oversized frame rejected before state mutation");
    }

    private static ChannelTransportPacketCodec.WrappedTransportFrame wrapStreaming(
            ChannelTransportSession sender,
            String value
    ) {
        var frame = ChannelTransportPacketCodec.wrapBatchPackets(sender, List.of(bytes(value)));
        if (frame == null || frame.frameKind() != ChannelTransportPacketCodec.FrameKind.STREAM_BATCH) {
            throw new IllegalStateException("Expected a streaming batch frame");
        }
        return frame;
    }

    private static void assertRestored(
            List<byte[]> expected,
            ChannelTransportPacketCodec.UnwrappedTransportFrame restored
    ) {
        if (restored == null || restored.restoredPacketBytesList().size() != expected.size()) {
            throw new IllegalStateException("Transport frame restored the wrong packet count");
        }
        for (int index = 0; index < expected.size(); index++) {
            if (!Arrays.equals(expected.get(index), restored.restoredPacketBytesList().get(index))) {
                throw new IllegalStateException("Transport frame changed packet bytes at index " + index);
            }
        }
    }

    private static List<byte[]> payload(int epochIndex, int frameIndex) {
        byte[] first = new byte[4096];
        byte[] second = new byte[1536];
        Arrays.fill(first, (byte) 0x5A);
        Arrays.fill(second, (byte) 0x31);
        first[7] = (byte) epochIndex;
        first[31] = (byte) frameIndex;
        first[1024] = (byte) (frameIndex * 17);
        second[9] = (byte) epochIndex;
        second[511] = (byte) (frameIndex * 29);
        return List.of(first, second);
    }

    private static byte[] bytes(String value) {
        return value.getBytes(java.nio.charset.StandardCharsets.UTF_8);
    }

    private static void verifyLargeLoginBurst() {
        long restoredBytes = 0L;
        try (ChannelTransportSession sender = new ChannelTransportSession();
             ChannelTransportSession receiver = new ChannelTransportSession()) {
            sender.setCrossFrameZstdEnabled(true);
            receiver.setCrossFrameZstdEnabled(true);
            for (int epochIndex = 0; epochIndex < LOGIN_BURST_EPOCHS; epochIndex++) {
                int epoch = sender.outboundStreamingEpoch();
                for (int frameIndex = 0; frameIndex < FRAMES_PER_EPOCH; frameIndex++) {
                    List<byte[]> packets = payload(epochIndex, frameIndex);
                    var restored = ChannelTransportPacketCodec.tryUnwrapPacket(
                            receiver,
                            ChannelTransportPacketCodec.wrapBatchPackets(sender, packets).transportFrameBytes()
                    );
                    assertRestored(packets, restored);
                    restoredBytes += restored.restoredPacketBytes();
                    if (frameIndex == FRAMES_PER_EPOCH - 1 && !restored.streamingEpochComplete()) {
                        throw new IllegalStateException("Large login burst omitted an embedded epoch boundary");
                    }
                }
                ChannelTransportSession.StreamingEpochBoundary boundary = sender.outboundStreamingEpochBoundary();
                if (boundary == null
                        || boundary.epoch() != epoch
                        || !receiver.acceptInboundStreamingEpochComplete(boundary.epoch(), boundary.lastSequence())) {
                    throw new IllegalStateException("Large login burst epoch did not complete cleanly");
                }
                sender.acceptOutboundStreamingEpochOk(boundary.epoch(), boundary.lastSequence());
                sender.restartOutboundStreamingEpoch();
                receiver.resetInboundStreamingEpoch();
            }
        }
        if (restoredBytes <= 32L * 1024L * 1024L) {
            throw new IllegalStateException("Large login burst did not exceed 32 MiB");
        }
        System.out.printf(Locale.ROOT, "large-login-burst: restored=%.2f MiB, epochs=%d%n",
                restoredBytes / (1024.0D * 1024.0D), LOGIN_BURST_EPOCHS);
    }

}
