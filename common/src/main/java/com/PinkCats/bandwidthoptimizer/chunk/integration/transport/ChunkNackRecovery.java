package com.PinkCats.bandwidthoptimizer.chunk.integration.transport;

import com.PinkCats.bandwidthoptimizer.chunk.classify.ChunkHotspotKind;
import com.PinkCats.bandwidthoptimizer.chunk.debug.ChunkLoadDelayProbe;
import com.PinkCats.bandwidthoptimizer.chunk.protocol.hotspot.ChunkHotspotFrame;
import com.PinkCats.bandwidthoptimizer.chunk.protocol.hotspot.ChunkHotspotFrameOp;
import com.PinkCats.bandwidthoptimizer.chunk.peer.ChunkPeerStateManager;
import io.netty.channel.ChannelHandlerContext;

final class ChunkNackRecovery {

    private ChunkNackRecovery() {}

    static final String WATCH_BOUNDARY_REUSE_PROBE_MISS_REASON =
            "runtime_ref_missing_base_after_watch_boundary_reuse_probe";

    private static final String WATCH_BOUNDARY_REUSE_PROBE_FALLBACK_FULL_REASON =
            "fallback_full_after_watch_boundary_reuse_probe_miss";
    private static final String WATCH_BOUNDARY_REUSE_PROBE_FALLBACK_INVALIDATE_REASON =
            "runtime_watch_boundary_reuse_probe_fallback_unavailable";

    private static final String WATCH_BOUNDARY_REFRESH_PATCH_FALLBACK_FULL_REASON =
            "fallback_full_after_watch_boundary_refresh_patch_miss";
    private static final String WATCH_BOUNDARY_REFRESH_PATCH_FALLBACK_INVALIDATE_REASON =
            "runtime_watch_boundary_refresh_patch_fallback_unavailable";
    private static final String RUNTIME_REF_FALLBACK_FULL_REASON =
            "fallback_full_after_runtime_ref_missing_base";
    private static final String RUNTIME_PATCH_FALLBACK_FULL_REASON =
            "fallback_full_after_runtime_patch_missing_full_base";
    private static final String RUNTIME_REF_FALLBACK_INVALIDATE_REASON =
            "runtime_ref_fallback_unavailable";
    private static final String RUNTIME_PATCH_FALLBACK_INVALIDATE_REASON =
            "runtime_patch_fallback_unavailable";

    private static boolean isWatchBoundaryReuseProbeMiss(ChunkHotspotFrame frame) {
        return frame != null
                && frame.operation() == ChunkHotspotFrameOp.NACK
                && WATCH_BOUNDARY_REUSE_PROBE_MISS_REASON.equals(frame.reason());
    }

    private static boolean isWatchBoundaryRefreshPatchMiss(ChunkHotspotFrame frame) {
        return frame != null
                && frame.operation() == ChunkHotspotFrameOp.NACK
                && frame.hotspotKind() == ChunkHotspotKind.FULL_CHUNK
                && hasDistinctTargetFullSnapshot(frame);
    }

    static boolean tryRecover(
            ChannelHandlerContext context,
            ChunkHotspotFrame frame
    ) {
        if (!isRecoverableFullChunkMiss(frame)) {
            return false;
        }

        ChunkPeerStateManager.negativeAcknowledgeOutboundChunk(context, frame);
        ChunkWatchBoundaryReusePendingStore.PendingFullReplay pendingReplay =
                ChunkWatchBoundaryReusePendingStore.takePendingFull(context.channel(), frame);
        if (pendingReplay != null
                && ChunkTransportControlFrameSender.sendReplayFullFrame(
                context.channel(),
                pendingReplay.probeFrame(),
                pendingReplay.copyOriginalPacketBytes(),
                resolveRecoverableFallbackFullReason(frame)
        )) {
            ChunkLoadDelayProbe.logServerNackRecovery(
                    context,
                    frame,
                    true,
                    pendingReplay.copyOriginalPacketBytes().length,
                    resolveRecoverableFallbackFullReason(frame)
            );
            return true;
        }

        ChunkTransportControlFrameSender.sendInvalidate(
                context,
                frame,
                resolveRecoverableFallbackInvalidateReason(frame)
        );
        ChunkLoadDelayProbe.logServerNackRecovery(
                context,
                frame,
                false,
                0,
                resolveRecoverableFallbackInvalidateReason(frame)
        );
        return true;
    }

    private static boolean isRecoverableFullChunkMiss(ChunkHotspotFrame frame) {
        return isWatchBoundaryReuseProbeMiss(frame)
                || isWatchBoundaryRefreshPatchMiss(frame)
                || isRuntimeRefMissingBase(frame)
                || isRuntimePatchMissingFullBase(frame);
    }

    private static boolean isRuntimeRefMissingBase(ChunkHotspotFrame frame) {
        return frame != null
                && frame.operation() == ChunkHotspotFrameOp.NACK
                && frame.hotspotKind() == ChunkHotspotKind.FULL_CHUNK
                && "runtime_ref_missing_base".equals(frame.reason());
    }

    private static boolean isRuntimePatchMissingFullBase(ChunkHotspotFrame frame) {
        return frame != null
                && frame.operation() == ChunkHotspotFrameOp.NACK
                && frame.hotspotKind() == ChunkHotspotKind.FULL_CHUNK
                && "runtime_patch_missing_full_base".equals(frame.reason());
    }

    private static String resolveRecoverableFallbackFullReason(ChunkHotspotFrame frame) {
        return isWatchBoundaryRefreshPatchMiss(frame)
                ? WATCH_BOUNDARY_REFRESH_PATCH_FALLBACK_FULL_REASON
                : isWatchBoundaryReuseProbeMiss(frame)
                ? WATCH_BOUNDARY_REUSE_PROBE_FALLBACK_FULL_REASON
                : isRuntimePatchMissingFullBase(frame)
                ? RUNTIME_PATCH_FALLBACK_FULL_REASON
                : RUNTIME_REF_FALLBACK_FULL_REASON;
    }

    private static String resolveRecoverableFallbackInvalidateReason(ChunkHotspotFrame frame) {
        return isWatchBoundaryRefreshPatchMiss(frame)
                ? WATCH_BOUNDARY_REFRESH_PATCH_FALLBACK_INVALIDATE_REASON
                : isWatchBoundaryReuseProbeMiss(frame)
                ? WATCH_BOUNDARY_REUSE_PROBE_FALLBACK_INVALIDATE_REASON
                : isRuntimePatchMissingFullBase(frame)
                ? RUNTIME_PATCH_FALLBACK_INVALIDATE_REASON
                : RUNTIME_REF_FALLBACK_INVALIDATE_REASON;
    }

    static boolean hasDistinctTargetFullSnapshot(ChunkHotspotFrame frame) {
        return frame != null
                && frame.baseSnapshotHash() != null
                && !frame.baseSnapshotHash().isBlank()
                && frame.payloadHash() != null
                && !frame.payloadHash().isBlank()
                && !frame.baseSnapshotHash().equals(frame.payloadHash());
    }
}
