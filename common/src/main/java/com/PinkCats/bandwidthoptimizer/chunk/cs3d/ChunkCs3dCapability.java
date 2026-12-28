package com.PinkCats.bandwidthoptimizer.chunk.cs3d;

import com.PinkCats.bandwidthoptimizer.chunk.integration.transport.envelope.ChunkTransportEnvelope;
import com.PinkCats.bandwidthoptimizer.chunk.protocol.hotspot.ChunkHotspotFrame;
import com.PinkCats.bandwidthoptimizer.chunk.protocol.hotspot.ChunkHotspotFrameOp;
import io.netty.channel.Channel;
import io.netty.util.AttributeKey;

import java.util.concurrent.atomic.AtomicLong;

/**
 * Connection-scoped capability negotiation and per-frame marker for no-seed CS3D-v2
 * full-chunk block encoding.
 *
 * Negotiation flow (zero extra control packets, backwards-compatible with older BO peers):
 *   1. Server appends "|bo_cs3d_v2" to SERVER_CACHE_SCOPE reason.
 *   2. Client observes it on SERVER_CACHE_SCOPE -> marks peer supported, strips marker.
 *   3. Client echoes "|bo_cs3d_v2" on CLIENT_CACHE_BLOOM, CLIENT_CACHE_MANIFEST, or ACK.
 *   4. Server observes echo when offered -> marks peer supported, strips marker.
 *
 * Toggle via JVM property: -Dbandwidthoptimizer.chunk.cs3d.enabled=true|false (default: true).
 */
public final class ChunkCs3dCapability {

    private static final String ENABLED_PROP = "bandwidthoptimizer.chunk.cs3d.enabled";
    private static final String CAP_MARKER = "|bo_cs3d_v2";
    private static final String PKT_MARKER = "|bo_cs3d_v2_pkt";
    private static final AttributeKey<State> KEY = AttributeKey.valueOf("bandwidthoptimizer.cs3d.v2");

    private static final AtomicLong ENCODED_CHUNKS = new AtomicLong();
    private static final AtomicLong FALLBACK_CHUNKS = new AtomicLong();
    private static final AtomicLong RAW_BYTES_BEFORE = new AtomicLong();
    private static final AtomicLong RAW_BYTES_AFTER = new AtomicLong();
    private static final AtomicLong DECODED_CHUNKS = new AtomicLong();
    private static final AtomicLong DECODE_FAILURES = new AtomicLong();

    private static final class State {
        volatile boolean peer;
        volatile boolean offered;
        volatile boolean echoed;
    }

    private ChunkCs3dCapability() {}

    public static boolean isEnabled() {
        String prop = System.getProperty(ENABLED_PROP);
        return prop == null || prop.isBlank() || Boolean.parseBoolean(prop.trim());
    }

    private static State state(Channel channel) {
        if (channel == null || !channel.isOpen()) {
            return null;
        }
        State s = channel.attr(KEY).get();
        if (s == null) {
            State fresh = new State();
            State old = channel.attr(KEY).setIfAbsent(fresh);
            s = old == null ? fresh : old;
            if (old == null) {
                channel.closeFuture().addListener(f -> {
                    System.out.println("[BO-CS3D-STATS] " + statsSummary());
                    channel.attr(KEY).set(null);
                });
            }
        }
        return s;
    }

    public static boolean supported(Channel channel) {
        if (!isEnabled() || channel == null) {
            return false;
        }
        State s = channel.attr(KEY).get();
        return s != null && s.peer;
    }

    /** Test/unit helper to mark a channel as peer-supported without full handshake. */
    public static void forcePeerSupportedForTest(Channel channel, boolean supported) {
        State s = state(channel);
        if (s != null) {
            s.offered = supported;
            s.peer = supported;
        }
    }

    public static ChunkHotspotFrame advertise(Channel channel, ChunkHotspotFrame frame) {
        if (!isEnabled() || frame == null || channel == null) {
            return frame;
        }
        ChunkHotspotFrameOp op = frame.operation();
        if (op == ChunkHotspotFrameOp.SERVER_CACHE_SCOPE) {
            State s = state(channel);
            if (s == null) return frame;
            s.offered = true;
            return withReason(frame, (frame.reason() == null ? "" : frame.reason()) + CAP_MARKER);
        }
        if (op == ChunkHotspotFrameOp.CLIENT_CACHE_BLOOM
                || op == ChunkHotspotFrameOp.CLIENT_CACHE_MANIFEST
                || op == ChunkHotspotFrameOp.ACK) {
            State s = state(channel);
            if (s == null || !s.peer || s.echoed) {
                return frame;
            }
            // Echo once on client -> server control frame to complete bilateral negotiation
            s.echoed = true;
            return withReason(frame, (frame.reason() == null ? "" : frame.reason()) + CAP_MARKER);
        }
        return frame;
    }

    public static ChunkTransportEnvelope accept(Channel channel, ChunkTransportEnvelope envelope) {
        if (envelope == null || envelope.frame() == null) {
            return envelope;
        }
        ChunkHotspotFrame f = envelope.frame();
        String r = f.reason();
        if (r == null || !r.endsWith(CAP_MARKER)) {
            return envelope;
        }
        ChunkHotspotFrameOp op = f.operation();
        if (op != ChunkHotspotFrameOp.SERVER_CACHE_SCOPE
                && op != ChunkHotspotFrameOp.CLIENT_CACHE_BLOOM
                && op != ChunkHotspotFrameOp.CLIENT_CACHE_MANIFEST
                && op != ChunkHotspotFrameOp.ACK) {
            return envelope;
        }
        if (isEnabled() && channel != null) {
            State s = state(channel);
            if (s != null && (op == ChunkHotspotFrameOp.SERVER_CACHE_SCOPE || s.offered)) {
                s.peer = true;
            }
        }
        ChunkHotspotFrame cleaned = withReason(f, r.substring(0, r.length() - CAP_MARKER.length()));
        return new ChunkTransportEnvelope(cleaned, envelope.copyOriginalPacketBytes());
    }

    public static ChunkHotspotFrame markCs3dPayloadFrame(ChunkHotspotFrame frame) {
        String r = frame.reason() == null ? "" : frame.reason();
        return withReason(frame, r + PKT_MARKER);
    }

    public static boolean isCs3dPayloadFrame(ChunkHotspotFrame frame) {
        return frame != null && frame.reason() != null && frame.reason().endsWith(PKT_MARKER);
    }

    public static ChunkHotspotFrame stripCs3dPayloadMarker(ChunkHotspotFrame frame) {
        if (!isCs3dPayloadFrame(frame)) {
            return frame;
        }
        String r = frame.reason();
        return withReason(frame, r.substring(0, r.length() - PKT_MARKER.length()));
    }

    public static void recordEncoded(int rawBefore, int rawAfter) {
        ENCODED_CHUNKS.incrementAndGet();
        RAW_BYTES_BEFORE.addAndGet(rawBefore);
        RAW_BYTES_AFTER.addAndGet(rawAfter);
    }

    public static void recordFallback() {
        FALLBACK_CHUNKS.incrementAndGet();
    }

    public static void recordDecoded() {
        DECODED_CHUNKS.incrementAndGet();
    }

    public static void recordDecodeFailure() {
        DECODE_FAILURES.incrementAndGet();
    }

    public static String statsSummary() {
        return "encoded=" + ENCODED_CHUNKS.get()
                + ", fallback=" + FALLBACK_CHUNKS.get()
                + ", rawBefore=" + RAW_BYTES_BEFORE.get()
                + ", rawAfter=" + RAW_BYTES_AFTER.get()
                + ", decoded=" + DECODED_CHUNKS.get()
                + ", decodeFailures=" + DECODE_FAILURES.get();
    }

    public static void resetStatsForTest() {
        ENCODED_CHUNKS.set(0);
        FALLBACK_CHUNKS.set(0);
        RAW_BYTES_BEFORE.set(0);
        RAW_BYTES_AFTER.set(0);
        DECODED_CHUNKS.set(0);
        DECODE_FAILURES.set(0);
    }

    private static ChunkHotspotFrame withReason(ChunkHotspotFrame f, String r) {
        return new ChunkHotspotFrame(
                f.protocolVersion(), f.operation(), f.epoch(), f.observedPacketCount(),
                f.protocolName(), f.packetClassName(), f.hotspotKind(), f.laneKind(),
                f.coordinate(), f.originalEncodedBytes(), f.fullSnapshotVersion(), f.laneVersion(),
                f.baseSnapshotHash(), f.payloadHash(), f.deltaBytesSinceFullSnapshot(), r
        );
    }
}
