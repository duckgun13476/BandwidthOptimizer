package com.PinkCats.bandwidthoptimizer.chunk.integration.transport;

import com.PinkCats.bandwidthoptimizer.debug.DiagnosticLog;

import com.PinkCats.bandwidthoptimizer.Bandwidthoptimizer;
import com.PinkCats.bandwidthoptimizer.channel.ChannelTransportHooks;
import com.PinkCats.bandwidthoptimizer.channel.ChannelTransportPacketCodec;
import com.PinkCats.bandwidthoptimizer.channel.ChannelTransportRuntimeGuard;
import com.PinkCats.bandwidthoptimizer.channel.ChannelTransportSession;
import com.PinkCats.bandwidthoptimizer.channel.ChannelTransportStateManager;
import com.PinkCats.bandwidthoptimizer.channel.ChannelTransportStreamingEpochGate;
import com.PinkCats.bandwidthoptimizer.channel.access.PacketEncoderFlowAccess;
import com.PinkCats.bandwidthoptimizer.channel.algorithm.KineticChannel;
import com.PinkCats.bandwidthoptimizer.channel.capture.ChannelTransportTelemetry;
import com.PinkCats.bandwidthoptimizer.chunk.classify.ChunkHotspotKind;
import com.PinkCats.bandwidthoptimizer.chunk.classify.ChunkLaneKind;
import com.PinkCats.bandwidthoptimizer.chunk.classify.packet.ChunkPacketCoordinate;
import com.PinkCats.bandwidthoptimizer.chunk.classify.packet.ChunkPacketDescriptor;
import com.PinkCats.bandwidthoptimizer.chunk.debug.ChunkLoadDelayProbe;
import com.PinkCats.bandwidthoptimizer.chunk.integration.transport.envelope.ChunkTransportEnvelope;
import com.PinkCats.bandwidthoptimizer.chunk.integration.transport.envelope.ChunkTransportEnvelopeCodec;
import com.PinkCats.bandwidthoptimizer.chunk.persistent.ChunkPersistentServerScope;
import com.PinkCats.bandwidthoptimizer.chunk.persistent.ChunkPersistentManifestGate;
import com.PinkCats.bandwidthoptimizer.recipe.RecipeSyncNegotiationGate;
import com.PinkCats.bandwidthoptimizer.chunk.protocol.hotspot.ChunkHotspotFrame;
import com.PinkCats.bandwidthoptimizer.chunk.protocol.hotspot.ChunkHotspotFrameCodec;
import com.PinkCats.bandwidthoptimizer.chunk.protocol.hotspot.ChunkHotspotFrameOp;
import com.PinkCats.bandwidthoptimizer.chunk.peer.ChunkPeerChunkStateSnapshot;
import com.PinkCats.bandwidthoptimizer.chunk.verify.ChunkHotspotStats;
import com.PinkCats.bandwidthoptimizer.chunk.verify.ChunkHotspotVerifyHooks;
import com.PinkCats.bandwidthoptimizer.integration.minecraft.ConnectionProtocolNameCompat;
import com.PinkCats.bandwidthoptimizer.debug.DiagnosticToolRegistry;
import io.netty.channel.Channel;
import io.netty.channel.ChannelFuture;
import io.netty.channel.ChannelHandlerContext;
import io.netty.util.AttributeKey;
import io.netty.util.concurrent.ScheduledFuture;
import net.minecraft.network.protocol.game.ClientboundForgetLevelChunkPacket;
import net.minecraft.network.protocol.PacketFlow;

import java.io.IOException;
import java.nio.channels.ClosedChannelException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

public final class ChunkTransportControlFrameSender {

    private static final String BOUNDARY_BARRIER_PACKET_CLASS_NAME =
            "bandwidthoptimizer.chunk.transport.BoundaryBarrier";

    private static final AttributeKey<AckBatch> PENDING_ACKS =
            AttributeKey.valueOf("bandwidthoptimizer:pending_chunk_acks");
    private static final int MAX_ACKS = 16;
    private static final int MAX_ACK_BYTES = 1200;
    private static final int ACK_WINDOW_MILLIS = 16;
    private static final boolean BATCH_ACKS = Boolean.parseBoolean(
            System.getProperty("bandwidthoptimizer.chunk.ackBatch.enabled", "true"));

    private ChunkTransportControlFrameSender() {}

    // Only the channel event loop appends entries or writes a batch. The timer belongs to
    // this exact window, not to the next PLAY session that may reuse the same socket.
    private static final class AckBatch {
        final ChannelTransportSession session;
        final List<ChunkHotspotFrame> frames = new ArrayList<>(MAX_ACKS);
        final List<byte[]> envelopes = new ArrayList<>(MAX_ACKS);
        final long epoch;
        final long started;
        int bytes;
        ScheduledFuture<?> timer;

        AckBatch(ChannelTransportSession session, long epoch, long started) {
            this.epoch = epoch;
            this.session = session;
            this.started = started;
        }
    }

    public static void discardPendingAcks(Channel channel) {
        AckBatch pending = channel.attr(PENDING_ACKS).getAndSet(null);
        if (pending != null) {
            pending.timer.cancel(false);
        }
    }

    public static boolean flushPendingAcks(Channel channel) {
        AckBatch batch = channel.attr(PENDING_ACKS).getAndSet(null);
        if (batch == null) {
            return true;
        }
        batch.timer.cancel(false);
        try {
            // Normal outbound traffic may have closed a streaming epoch during the window.
            if (ChannelTransportStreamingEpochGate.deferTaskIfClosed(channel, batch.bytes,
                    () -> writeAckBatch(channel, batch))) {
                return true;
            }
            return writeAckBatch(channel, batch);
        } catch (RuntimeException failure) {
            return controlFailure(channel, failure, true);
        }
    }

    private static boolean writeAckBatch(Channel channel, AckBatch batch) {
        try {
            if (isChannelClosing(channel) || ChannelTransportStateManager.existingSession(channel) != batch.session
                    || !"PLAY".equalsIgnoreCase(readProtocolName(channel))) {
                return false;
            }
            ChannelHandlerContext encoder = channel.pipeline().context("encoder");
            if (encoder != null && encoder.handler() instanceof PacketEncoderFlowAccess access
                    && !access.bandwidthoptimizer$canEncodePlayPayload()) {
                // Some platforms still report PLAY after the encoder switched to CONFIGURATION.
                return false;
            }
            if (resolveOutboundPacketFlow(encoder) != PacketFlow.SERVERBOUND) {
                throw new IllegalStateException("Missing PLAY encoder for pending chunk acknowledgements");
            }
            return writeControlFrames(channel, PacketFlow.SERVERBOUND, batch.session, batch.frames, batch.envelopes,
                    0, 0, true, batch.started);
        } catch (RuntimeException failure) {
            return controlFailure(channel, failure, true);
        }
    }

    private static boolean enqueueAck(Channel channel, ChannelTransportSession session, ChunkHotspotFrame frame,
                                      byte[] envelope, long started) {
        AckBatch batch = channel.attr(PENDING_ACKS).get();
        if (batch != null && batch.bytes + envelope.length > MAX_ACK_BYTES) {
            if (!flushPendingAcks(channel)) {
                return false;
            }
            batch = null;
        }
        if (envelope.length >= MAX_ACK_BYTES) {
            return writeControlFrames(channel, PacketFlow.SERVERBOUND, session, List.of(frame), List.of(envelope),
                    0, 0, true, started);
        }
        if (batch == null) {
            AckBatch window = new AckBatch(session, frame.epoch(), started);
            window.timer = channel.eventLoop().schedule(() -> {
                if (channel.attr(PENDING_ACKS).get() == window) {
                    flushPendingAcks(channel);
                }
            }, ACK_WINDOW_MILLIS, TimeUnit.MILLISECONDS);
            channel.attr(PENDING_ACKS).set(window);
            batch = window;
        }
        batch.frames.add(frame);
        batch.envelopes.add(envelope);
        batch.bytes += envelope.length;
        if (batch.frames.size() >= MAX_ACKS || batch.bytes >= MAX_ACK_BYTES) {
            return flushPendingAcks(channel);
        }
        return true;
    }

    public static boolean sendAck(ChannelHandlerContext context, ChunkHotspotFrame sourceFrame, String reason) {
        return sendControlFrame(context, buildControlFrame(ChunkHotspotFrameOp.ACK, sourceFrame, reason));
    }


    public static boolean sendNack(ChannelHandlerContext context, ChunkHotspotFrame sourceFrame, String reason) {
        if (isRuntimeFailureReason(reason) && context != null && sourceFrame != null) {
            ChunkTransportBoundaryController.recordRuntimeFailure(context.channel(), sourceFrame.coordinate(), reason);
        }
        return sendControlFrame(context, buildControlFrame(ChunkHotspotFrameOp.NACK, sourceFrame, reason));
    }

    public static boolean sendInvalidate(ChannelHandlerContext context, ChunkHotspotFrame sourceFrame, String reason) {
        if (isRuntimeFailureReason(reason) && context != null && sourceFrame != null) {
            ChunkTransportBoundaryController.recordRuntimeFailure(context.channel(), sourceFrame.coordinate(), reason);
        }
        return sendControlFrame(context, buildControlFrame(ChunkHotspotFrameOp.INVALIDATE, sourceFrame, reason));
    }

    public static boolean sendBoundaryBarrier(Channel channel, long barrierId, String reason) {
        if (barrierId <= 0L) {
            return false;
        }

        String safeReason = reason == null || reason.isBlank() ? "post_boundary_barrier" : reason;
        String barrierToken = Long.toUnsignedString(barrierId, 16);
        return sendControlFrame(channel, new ChunkHotspotFrame(
                ChunkHotspotFrameCodec.PROTOCOL_VERSION,
                ChunkHotspotFrameOp.BARRIER,
                0L,
                barrierId,
                "PLAY",
                BOUNDARY_BARRIER_PACKET_CLASS_NAME,
                ChunkHotspotKind.FULL_CHUNK,
                ChunkLaneKind.FULL,
                ChunkPacketCoordinate.unknown(),
                0,
                0L,
                0L,
                "",
                barrierToken,
                0L,
                safeReason
        ));
    }


    public static boolean sendBarrierAck(ChannelHandlerContext context, ChunkHotspotFrame sourceFrame, String reason) {
        return sendControlFrame(context, buildControlFrame(ChunkHotspotFrameOp.BARRIER_ACK, sourceFrame, reason));
    }

    public static boolean sendLifecycleInvalidate(
            Channel channel,
            ChunkPacketCoordinate coordinate,
            ChunkPeerChunkStateSnapshot chunkSnapshot,
            String reason
    ) {
        if (channel == null || coordinate == null || !coordinate.present() || chunkSnapshot == null) {
            return false;
        }

        return sendControlFrame(channel, new ChunkHotspotFrame(
                ChunkHotspotFrameCodec.PROTOCOL_VERSION,
                ChunkHotspotFrameOp.INVALIDATE,
                chunkSnapshot.epoch(),
                chunkSnapshot.lastObservedChannelPacketCount(),
                "PLAY",
                ClientboundForgetLevelChunkPacket.class.getName(),
                ChunkHotspotKind.FULL_CHUNK,
                ChunkLaneKind.FULL,
                coordinate,
                0,
                chunkSnapshot.fullSnapshotVersion(),
                0L,
                chunkSnapshot.knownSnapshotHash(),
                chunkSnapshot.knownSnapshotHash(),
                0L,
                reason == null ? "" : reason
        ));
    }

    public static boolean sendClientCacheBudgetInvalidate(
            Channel channel,
            long scopeId,
            ChunkPacketCoordinate coordinate,
            long fullSnapshotVersion,
            String fullSnapshotHash,
            String reason
    ) {
        if (channel == null || coordinate == null || !coordinate.present() || fullSnapshotVersion <= 0L) {
            return false;
        }

        String safeFullSnapshotHash = fullSnapshotHash == null ? "" : fullSnapshotHash;
        return sendControlFrame(channel, new ChunkHotspotFrame(
                ChunkHotspotFrameCodec.PROTOCOL_VERSION,
                ChunkHotspotFrameOp.INVALIDATE,
                Math.max(scopeId, 0L),
                0L,
                "PLAY",
                ClientboundForgetLevelChunkPacket.class.getName(),
                ChunkHotspotKind.FULL_CHUNK,
                ChunkLaneKind.FULL,
                coordinate,
                0,
                Math.max(fullSnapshotVersion, 0L),
                0L,
                safeFullSnapshotHash,
                safeFullSnapshotHash,
                0L,
                reason == null ? "" : reason
        ));
    }

    // server chunk invoke reuse
    public static boolean sendPersistentClientCacheManifest(Channel channel, ChunkHotspotFrame manifestFrame) {
        if (manifestFrame == null || manifestFrame.operation() != ChunkHotspotFrameOp.CLIENT_CACHE_MANIFEST) {
            return false;
        }
        return sendControlFrame(channel, manifestFrame);
    }

    // Sends many persistent cache manifest entries as one control payload.
    public static boolean sendPersistentClientCacheManifestBatch(
            Channel channel,
            byte[] batchPayloadBytes,
            int entryCount,
            String serverScopeHash,
            long manifestGeneration,
            String reason
    ) {
        if (batchPayloadBytes == null || batchPayloadBytes.length == 0 || entryCount <= 0) {
            return false;
        }
        return sendEnvelopeFrame(channel, buildPersistentManifestBatchFrame(
                batchPayloadBytes.length, entryCount, serverScopeHash, manifestGeneration, reason
        ), batchPayloadBytes, batchPayloadBytes.length);
    }

    static ChunkHotspotFrame buildPersistentManifestBatchFrame(
            int payloadBytes,
            int entryCount,
            String serverScopeHash,
            long manifestGeneration,
            String reason
    ) {
        String safeServerScopeHash = ChunkPersistentServerScope.isSafeScopeHash(serverScopeHash) ? serverScopeHash : "";
        return new ChunkHotspotFrame(
                ChunkHotspotFrameCodec.PROTOCOL_VERSION,
                ChunkHotspotFrameOp.CLIENT_CACHE_MANIFEST,
                Math.max(manifestGeneration, 0L),
                0L,
                "PLAY",
                "bandwidthoptimizer.chunk.transport.ClientCacheManifestBatch",
                ChunkHotspotKind.FULL_CHUNK,
                ChunkLaneKind.FULL,
                ChunkPacketCoordinate.unknown(),
                Math.max(payloadBytes, 0),
                Math.max(entryCount, 1),
                0L,
                safeServerScopeHash,
                safeServerScopeHash,
                0L,
                reason == null || reason.isBlank() ? "persistent_client_cache_manifest_batch" : reason
        );
    }

    // ensure server know is complete
    public static boolean sendPersistentClientCacheManifestComplete(
            Channel channel,
            String serverScopeHash,
            long manifestGeneration,
            String reason
    ) {
        return sendControlFrame(channel, buildPersistentManifestCompleteFrame(
                serverScopeHash, manifestGeneration, reason
        ));
    }

    static ChunkHotspotFrame buildPersistentManifestCompleteFrame(
            String serverScopeHash,
            long manifestGeneration,
            String reason
    ) {
        String safeServerScopeHash = ChunkPersistentServerScope.isSafeScopeHash(serverScopeHash) ? serverScopeHash : "";
        return new ChunkHotspotFrame(
                ChunkHotspotFrameCodec.PROTOCOL_VERSION,
                ChunkHotspotFrameOp.CLIENT_CACHE_MANIFEST,
                Math.max(manifestGeneration, 0L),
                0L,
                "PLAY",
                "bandwidthoptimizer.chunk.transport.ClientCacheManifestComplete",
                ChunkHotspotKind.FULL_CHUNK,
                ChunkLaneKind.FULL,
                ChunkPacketCoordinate.unknown(),
                0,
                0L,
                0L,
                safeServerScopeHash,
                safeServerScopeHash,
                0L,
                reason == null || reason.isBlank() ? "persistent_client_cache_manifest_complete" : reason
        );
    }

    public static boolean sendPersistentClientCacheBloom(
            Channel channel,
            byte[] bloomPayloadBytes,
            int entryCount,
            String serverScopeHash
    ) {
        if (bloomPayloadBytes == null
                || bloomPayloadBytes.length == 0
                || !ChunkPersistentServerScope.isSafeScopeHash(serverScopeHash)) {
            return false;
        }
        ChunkHotspotFrame frame = new ChunkHotspotFrame(
                ChunkHotspotFrameCodec.PROTOCOL_VERSION,
                ChunkHotspotFrameOp.CLIENT_CACHE_BLOOM,
                0L,
                Math.max(entryCount, 0),
                "PLAY",
                "bandwidthoptimizer.chunk.transport.ClientCacheBloom",
                ChunkHotspotKind.FULL_CHUNK,
                ChunkLaneKind.FULL,
                ChunkPacketCoordinate.unknown(),
                bloomPayloadBytes.length,
                0L,
                0L,
                serverScopeHash,
                serverScopeHash,
                0L,
                "persistent_client_cache_bloom"
        );
        return sendEnvelopeFrame(channel, frame, bloomPayloadBytes, bloomPayloadBytes.length, false);
    }

    public static boolean sendPersistentCachePrepare(
            Channel channel,
            long epoch,
            long token,
            ChunkPacketDescriptor descriptor,
            String expectedHash,
            int encodedBytes,
            String serverScopeHash
    ) {
        if (descriptor == null
                || descriptor.coordinate() == null
                || !descriptor.coordinate().present()
                || token <= 0L
                || !ChunkPersistentServerScope.isSafeScopeHash(serverScopeHash)) {
            return false;
        }
        ChunkHotspotFrame frame = new ChunkHotspotFrame(
                ChunkHotspotFrameCodec.PROTOCOL_VERSION,
                ChunkHotspotFrameOp.CACHE_PREPARE,
                Math.max(epoch, 0L),
                token,
                descriptor.protocolName(),
                descriptor.packetClassName(),
                descriptor.hotspotKind(),
                descriptor.laneKind(),
                descriptor.coordinate(),
                Math.max(encodedBytes, 0),
                1L,
                0L,
                serverScopeHash,
                expectedHash == null ? "" : expectedHash,
                0L,
                "persistent_cache_prepare"
        );
        return sendControlFrame(channel, frame, false);
    }

    public static boolean sendPersistentCacheReady(
            Channel channel,
            ChunkHotspotFrame prepareFrame,
            String cachedHash,
            String protocolName,
            String packetClassName,
            long fullSnapshotVersion,
            int encodedBytes
    ) {
        if (prepareFrame == null || cachedHash == null || cachedHash.isBlank()) {
            return false;
        }
        return sendControlFrame(channel, new ChunkHotspotFrame(
                ChunkHotspotFrameCodec.PROTOCOL_VERSION,
                ChunkHotspotFrameOp.CACHE_READY,
                prepareFrame.epoch(),
                prepareFrame.observedPacketCount(),
                protocolName == null || protocolName.isBlank() ? "PLAY" : protocolName,
                packetClassName == null ? "" : packetClassName,
                ChunkHotspotKind.FULL_CHUNK,
                ChunkLaneKind.FULL,
                prepareFrame.coordinate(),
                Math.max(encodedBytes, 0),
                Math.max(fullSnapshotVersion, 1L),
                0L,
                prepareFrame.baseSnapshotHash(),
                cachedHash,
                0L,
                "persistent_cache_ready"
        ), false);
    }

    public static boolean sendPersistentCacheMiss(Channel channel, ChunkHotspotFrame prepareFrame, String reason) {
        if (prepareFrame == null) {
            return false;
        }
        ChunkHotspotFrame missFrame = new ChunkHotspotFrame(
                ChunkHotspotFrameCodec.PROTOCOL_VERSION,
                ChunkHotspotFrameOp.CACHE_MISS,
                prepareFrame.epoch(),
                prepareFrame.observedPacketCount(),
                prepareFrame.protocolName(),
                prepareFrame.packetClassName(),
                prepareFrame.hotspotKind(),
                prepareFrame.laneKind(),
                prepareFrame.coordinate(),
                0,
                prepareFrame.fullSnapshotVersion(),
                0L,
                prepareFrame.baseSnapshotHash(),
                prepareFrame.payloadHash(),
                0L,
                reason == null || reason.isBlank() ? "persistent_cache_miss" : reason
        );
        return sendControlFrame(channel, missFrame, false);
    }

    // server send scope
    public static boolean sendServerCacheScope(Channel channel, String reason) {
        String scopeHash = ChunkPersistentServerScope.currentScopeHash();
        if (!ChunkPersistentServerScope.isSafeScopeHash(scopeHash)) {
            return false;
        }
        return sendControlFrame(channel, buildServerCacheScopeFrame(
                scopeHash,
                ChunkPersistentManifestGate.currentGeneration(channel),
                RecipeSyncNegotiationGate.currentGeneration(channel),
                reason
        ));
    }

    static ChunkHotspotFrame buildServerCacheScopeFrame(
            String scopeHash,
            long manifestGeneration,
            long recipeGeneration,
            String reason
    ) {
        String safeScopeHash = ChunkPersistentServerScope.isSafeScopeHash(scopeHash) ? scopeHash : "";
        return new ChunkHotspotFrame(
                ChunkHotspotFrameCodec.PROTOCOL_VERSION,
                ChunkHotspotFrameOp.SERVER_CACHE_SCOPE,
                Math.max(manifestGeneration, 0L),
                Math.max(recipeGeneration, 0L),
                "PLAY",
                "bandwidthoptimizer.chunk.transport.ServerCacheScope",
                ChunkHotspotKind.FULL_CHUNK,
                ChunkLaneKind.FULL,
                ChunkPacketCoordinate.unknown(),
                0,
                0L,
                0L,
                safeScopeHash,
                safeScopeHash,
                0L,
                reason == null || reason.isBlank() ? "server_cache_scope" : reason
        );
    }

    static ChunkHotspotFrame buildServerCacheScopeFrame(String scopeHash, long manifestGeneration, String reason) {
        return buildServerCacheScopeFrame(scopeHash, manifestGeneration, 0L, reason);
    }

    public static boolean sendClientRecipeBase(
            Channel channel,
            String scopeHash,
            long generation,
            String recipeHash
    ) {
        return sendControlFrame(channel, new ChunkHotspotFrame(
                ChunkHotspotFrameCodec.PROTOCOL_VERSION,
                ChunkHotspotFrameOp.CLIENT_RECIPE_BASE,
                0L,
                0L,
                "PLAY",
                "bandwidthoptimizer.recipe.ClientRecipeBase",
                ChunkHotspotKind.FULL_CHUNK,
                ChunkLaneKind.FULL,
                ChunkPacketCoordinate.unknown(),
                0,
                Math.max(generation, 0L),
                0L,
                scopeHash == null ? "" : scopeHash,
                recipeHash == null ? "" : recipeHash,
                0L,
                "recipe_base_advertisement"
        ), false);
    }

    public static boolean sendRecipeBaseReady(Channel channel, String scopeHash, String recipeHash) {
        return sendControlFrame(channel, new ChunkHotspotFrame(
                ChunkHotspotFrameCodec.PROTOCOL_VERSION,
                ChunkHotspotFrameOp.RECIPE_BASE_READY,
                0L,
                0L,
                "PLAY",
                "bandwidthoptimizer.recipe.RecipeBaseReady",
                ChunkHotspotKind.FULL_CHUNK,
                ChunkLaneKind.FULL,
                ChunkPacketCoordinate.unknown(),
                0,
                0L,
                0L,
                scopeHash == null ? "" : scopeHash,
                recipeHash == null ? "" : recipeHash,
                0L,
                "recipe_base_ready"
        ), false);
    }

    public static boolean sendReplayFullFrame(
            Channel channel,
            ChunkHotspotFrame sourceFrame,
            byte[] originalPacketBytes,
            String reason
    ) {
        if (sourceFrame == null || originalPacketBytes == null || originalPacketBytes.length == 0) {
            return false;
        }

        ChunkHotspotFrame replayFullFrame = new ChunkHotspotFrame(
                ChunkHotspotFrameCodec.PROTOCOL_VERSION,
                ChunkHotspotFrameOp.PUBLISH_FULL,
                sourceFrame.epoch(),
                sourceFrame.observedPacketCount(),
                sourceFrame.protocolName(),
                sourceFrame.packetClassName(),
                sourceFrame.hotspotKind(),
                sourceFrame.laneKind(),
                sourceFrame.coordinate(),
                originalPacketBytes.length,
                sourceFrame.fullSnapshotVersion(),
                sourceFrame.laneVersion(),
                sourceFrame.payloadHash(),
                sourceFrame.payloadHash(),
                0L,
                reason == null ? "" : reason
        );
        return sendEnvelopeFrame(channel, replayFullFrame, originalPacketBytes, originalPacketBytes.length);
    }

    private static ChunkHotspotFrame buildControlFrame(
            ChunkHotspotFrameOp operation,
            ChunkHotspotFrame sourceFrame,
            String reason
    ) {
        if (sourceFrame == null) {
            throw new IllegalArgumentException("sourceFrame must not be null");
        }

        return new ChunkHotspotFrame(
                ChunkHotspotFrameCodec.PROTOCOL_VERSION,
                operation,
                sourceFrame.epoch(),
                sourceFrame.observedPacketCount(),
                sourceFrame.protocolName(),
                sourceFrame.packetClassName(),
                sourceFrame.hotspotKind(),
                sourceFrame.laneKind(),
                sourceFrame.coordinate(),
                0,
                sourceFrame.fullSnapshotVersion(),
                sourceFrame.laneVersion(),
                sourceFrame.baseSnapshotHash(),
                sourceFrame.payloadHash(),
                0L,
                reason == null ? "" : reason
        );
    }

    private static boolean sendControlFrame(ChannelHandlerContext context, ChunkHotspotFrame frame) {
        return sendControlFrame(context == null ? null : context.channel(), frame);
    }


    private static boolean sendControlFrame(Channel channel, ChunkHotspotFrame frame) {
        return sendControlFrame(channel, frame, true);
    }

    private static boolean sendControlFrame(Channel channel, ChunkHotspotFrame frame, boolean fatalOnFailure) {
        return sendEnvelopeFrame(channel, frame, new byte[0], 0, fatalOnFailure);
    }

    private static boolean sendEnvelopeFrame(
            Channel channel,
            ChunkHotspotFrame frame,
            byte[] payloadBytes,
            int logicalPacketBytes
    ) {
        return sendEnvelopeFrame(channel, frame, payloadBytes, logicalPacketBytes, true);
    }

    private static boolean sendEnvelopeFrame(
            Channel channel,
            ChunkHotspotFrame frame,
            byte[] payloadBytes,
            int logicalPacketBytes,
            boolean fatalOnFailure
    ) {
        if (channel == null
                || frame == null
                || isChannelClosing(channel)
                || !ChunkTransportRuntimeConfig.isEnabled()
                || !ChannelTransportRuntimeGuard.isTransportAvailable()
                || !"PLAY".equalsIgnoreCase(readProtocolName(channel))) {
            return false;
        }

        // The outbound encoder can enter CONFIGURATION before queued PLAY work runs.
        ChannelHandlerContext encoderContext = channel.pipeline().context("encoder");
        PacketFlow outboundPacketFlow = resolveOutboundPacketFlow(encoderContext);
        if (outboundPacketFlow == null) {
            return false;
        }

        boolean batchAck = BATCH_ACKS && outboundPacketFlow == PacketFlow.SERVERBOUND
                && frame.operation() == ChunkHotspotFrameOp.ACK && channel.eventLoop().inEventLoop();
        AckBatch pending = channel.attr(PENDING_ACKS).get();
        if (pending != null && (!batchAck || pending.epoch != frame.epoch()
                || pending.session.isOutboundStreamingEpochClosed())) {
            if (!channel.eventLoop().inEventLoop()) {
                byte[] copy = payloadBytes == null ? null : payloadBytes.clone();
                channel.eventLoop().execute(() -> {
                    if (ChannelTransportStateManager.existingSession(channel) == pending.session) {
                        sendEnvelopeFrame(channel, frame, copy, logicalPacketBytes, fatalOnFailure);
                    }
                });
                return true;
            }
            if (!flushPendingAcks(channel)) {
                return false;
            }
        }

        byte[] safePayloadBytes = payloadBytes == null ? new byte[0] : payloadBytes.clone();
        if (ChannelTransportStreamingEpochGate.deferTaskIfClosed(
                channel,
                safePayloadBytes.length + 256,
                () -> sendEnvelopeFrame(channel, frame, safePayloadBytes, logicalPacketBytes, fatalOnFailure)
        )) {
            return true;
        }

        try {
            long totalStartNanos = ChunkLoadDelayProbe.isEnabled() ? System.nanoTime() : 0L;
            long envelopeStartNanos = ChunkLoadDelayProbe.isEnabled() ? System.nanoTime() : 0L;
            byte[] encodedEnvelopeBytes = ChunkTransportEnvelopeCodec.encodeEnvelope(channel,
                    new ChunkTransportEnvelope(frame, safePayloadBytes)
            );
            ChunkLoadDelayProbe.logStage(
                    channel,
                    frame,
                    "control",
                    "control_encode_envelope",
                    ChunkLoadDelayProbe.elapsedMillisSince(envelopeStartNanos),
                    encodedEnvelopeBytes.length,
                    ""
            );
            ChannelTransportSession transportSession = ChannelTransportStateManager.getOrCreateSession(channel);
            // Without streaming, single ACKs benefit from the shared mapping dictionary.
            // A self-contained batch would pay for the same literals on every flush.
            if (batchAck && transportSession.isCrossFrameZstdEnabled()) {
                return enqueueAck(channel, transportSession, frame, encodedEnvelopeBytes, totalStartNanos);
            }
            return writeControlFrames(channel, outboundPacketFlow, transportSession, List.of(frame),
                    List.of(encodedEnvelopeBytes), logicalPacketBytes, safePayloadBytes.length,
                    fatalOnFailure, totalStartNanos);
        } catch (Throwable throwable) {
            return controlFailure(channel, throwable, fatalOnFailure);
        }
    }

    private static boolean writeControlFrames(
            Channel channel, PacketFlow outboundPacketFlow, ChannelTransportSession transportSession,
            List<ChunkHotspotFrame> frames, List<byte[]> envelopes, int logicalPacketBytes,
            int payloadBytes, boolean fatalOnFailure, long totalStartNanos
    ) {
        try {
            ChunkHotspotFrame frame = frames.get(0);
            int envelopeBytes = 0;
            for (byte[] envelope : envelopes) {
                envelopeBytes += envelope.length;
            }
            long wrapStartNanos = ChunkLoadDelayProbe.isEnabled() ? System.nanoTime() : 0L;
            boolean independentFrame = transportSession.isOutboundStreamingEpochClosed();
            ChannelTransportPacketCodec.WrappedTransportFrame wrappedFrame;
            if (independentFrame) {
                wrappedFrame = ChannelTransportPacketCodec.wrapIndependentBatchPackets(transportSession, envelopes);
            } else if (envelopes.size() == 1) {
                wrappedFrame = KineticChannel.processOutboundPacket(transportSession, envelopes.get(0));
            } else {
                wrappedFrame = ChannelTransportPacketCodec.wrapBatchPackets(transportSession, envelopes);
            }
            ChunkLoadDelayProbe.logStage(
                    channel,
                    frame,
                    "control",
                    "control_transport_wrap",
                    ChunkLoadDelayProbe.elapsedMillisSince(wrapStartNanos),
                    envelopeBytes,
                    wrappedFrame == null ? "wrapped=false" : "wrapped=true"
            );
            if (wrappedFrame == null) {
                throw new IllegalStateException("Cannot wrap chunk control frame");
            }

            ChannelTransportSession.StreamingEpochBoundary epochBoundary =
                    independentFrame ? null : transportSession.outboundStreamingEpochBoundary();
            if (epochBoundary != null) {
                ChannelTransportStreamingEpochGate.closeForEpoch(
                        channel,
                        epochBoundary.epoch(),
                        epochBoundary.lastSequence()
                );
            }

            long writeStartNanos = ChunkLoadDelayProbe.isEnabled() ? System.nanoTime() : 0L;
            ChannelFuture writeFuture = ChannelTransportHooks.writeTransportCarrierPacketToPipeline(
                    channel,
                    outboundPacketFlow,
                    wrappedFrame.transportFrameBytes()
            );
            ChunkLoadDelayProbe.logStage(
                    channel,
                    frame,
                    "control",
                    "control_pipeline_write",
                    ChunkLoadDelayProbe.elapsedMillisSince(writeStartNanos),
                    wrappedFrame.transportFrameBytes().length,
                    writeFuture == null ? "future=false" : "future=true"
            );
            if (writeFuture == null) {
                throw new IllegalStateException("Missing chunk control write future");
            }
            writeFuture.addListener(future -> {
                if (!future.isSuccess()) {
                    Throwable failure = future.cause() == null
                            ? new IllegalStateException("Unknown chunk control frame send failure")
                            : future.cause();
                    if (shouldIgnoreControlFrameSendFailure(channel, failure)) {
                        return;
                    }
                    if (fatalOnFailure) {
                        failConnection(channel, "chunk-control-frame-send", failure);
                    }
                }
            });
            if (writeFuture.isDone() && !writeFuture.isSuccess()) {
                return false;
            }
            ChannelTransportTelemetry.recordOutboundWrap(readProtocolName(channel), wrappedFrame);
            for (int i = 0; i < frames.size(); i++) {
                ChunkHotspotFrame sent = frames.get(i);
                ChunkHotspotStats.recordOutboundFrame(sent, Math.max(logicalPacketBytes, 0), envelopes.get(i).length);
                logControlSend(channel, sent, payloadBytes);
            }
            ChunkHotspotVerifyHooks.flushCurrentReport();
            ChunkLoadDelayProbe.logStage(
                    channel,
                    frame,
                    "control",
                    "control_send_total",
                    ChunkLoadDelayProbe.elapsedMillisSince(totalStartNanos),
                    envelopeBytes,
                    "wireBytes=" + wrappedFrame.transportFrameBytes().length
            );
            return true;
        } catch (Throwable throwable) {
            return controlFailure(channel, throwable, fatalOnFailure);
        }
    }

    private static void logControlSend(Channel channel, ChunkHotspotFrame frame, int payloadBytes) {
        if (BO_Diag_chunkTransportFrames()) {
            DiagnosticLog.info(DiagnosticToolRegistry.Tool.CHUNK_TRANSPORT_FRAMES, "event=control_send channel={}, op={}, epoch={}, observedPackets={}, chunk={}, fullVersion={}, payloadHash={}, payloadBytes={}, reason={}",
                    com.PinkCats.bandwidthoptimizer.channel.ChannelIdentity.longText(channel),
                    frame.operation().logName(),
                    frame.epoch(),
                    frame.observedPacketCount(),
                    frame.coordinate().logText(),
                    frame.fullSnapshotVersion(),
                    shortenHash(frame.payloadHash()),
                    payloadBytes,
                    frame.reason()
            );
        }
    }

    private static boolean controlFailure(Channel channel, Throwable throwable, boolean fatalOnFailure) {
        if (fatalOnFailure && !shouldIgnoreControlFrameSendFailure(channel, throwable)) {
            failConnection(channel, "chunk-control-frame-send", throwable);
        }
        return false;
    }

    private static void failConnection(Channel channel, String stageName, Throwable throwable) {
        ChannelTransportRuntimeGuard.reportRuntimeFailure(stageName, throwable);
        if (channel != null) {
            channel.close();
        }
    }

    private static PacketFlow resolveOutboundPacketFlow(ChannelHandlerContext encoderContext) {
        if (encoderContext == null
                || !(encoderContext.handler() instanceof PacketEncoderFlowAccess flowAccess)
                || !flowAccess.bandwidthoptimizer$canEncodePlayPayload()) {
            return null;
        }
        return flowAccess.bandwidthoptimizer$getPacketFlow();
    }

    private static String readProtocolName(Channel channel) {
        return ConnectionProtocolNameCompat.readProtocolName(channel);
    }

    private static boolean isRuntimeFailureReason(String reason) {
        return reason != null && reason.startsWith("runtime_");
    }

    private static boolean shouldIgnoreControlFrameSendFailure(Channel channel, Throwable throwable) {
        return isChannelClosing(channel) || isExpectedShutdownFailure(throwable);
    }

    private static boolean isChannelClosing(Channel channel) {
        return channel == null || !channel.isOpen() || !channel.isActive();
    }

    private static boolean isExpectedShutdownFailure(Throwable throwable) {
        Throwable current = throwable;
        while (current != null) {
            if (current instanceof ClosedChannelException) {
                return true;
            }
            if (current instanceof IOException && hasExpectedShutdownMessage(current.getMessage())) {
                return true;
            }
            current = current.getCause();
        }
        return false;
    }

    private static boolean hasExpectedShutdownMessage(String message) {
        if (message == null || message.isBlank()) {
            return false;
        }
        String lowerCaseMessage = message.toLowerCase(Locale.ROOT);
        return lowerCaseMessage.contains("connection reset")
                || lowerCaseMessage.contains("broken pipe")
                || lowerCaseMessage.contains("forcibly closed")
                || lowerCaseMessage.contains("existing connection was forcibly closed");
    }

    private static String shortenHash(String hashHex) {
        if (hashHex == null || hashHex.isBlank()) {
            return "<none>";
        }
        return hashHex.length() <= 12 ? hashHex : hashHex.substring(0, 12);
    }

    private static boolean BO_Diag_chunkTransportFrames() {
        return DiagnosticToolRegistry.isEnabled(DiagnosticToolRegistry.Tool.CHUNK_TRANSPORT_FRAMES);
    }
}
