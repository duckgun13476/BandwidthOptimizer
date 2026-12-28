package com.PinkCats.bandwidthoptimizer.channel.packet;

import com.PinkCats.bandwidthoptimizer.integration.minecraft.ChunkCoordinateCompat;
import com.PinkCats.bandwidthoptimizer.integration.minecraft.PlayPacketCompat;
import io.netty.buffer.ByteBuf;
import io.netty.channel.Channel;
import io.netty.channel.ChannelHandlerContext;
import io.netty.util.AttributeKey;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundForgetLevelChunkPacket;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.world.level.ChunkPos;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Exact-duplicate outbound ClientboundBlockEntityDataPacket deduplicator.
 *
 * Designed for modded industrial bases (e.g., Create fluid pipes/belts/machines) where
 * identical BlockEntity sync NBT is repeatedly broadcast every few ticks:
 *   - Never coalesces changing updates (requires 100% byte-for-byte equality on same BlockPos).
 *   - Automatically invalidates on Login/Respawn/StartConfiguration, ChunkLoad, ChunkUnload,
 *     BlockUpdate, and SectionBlocksUpdate so clients can never observe stale state.
 *   - Enforces a 10-second periodic safety refresh and a bounded 4096-entry LRU per channel.
 *   - Zero allocation on duplicate drop; saves both wire bandwidth AND server/client Zstd+NBT CPU.
 *
 * Toggle via JVM property: -Dbandwidthoptimizer.transport.blockEntityDedupEnabled=true|false (default: true).
 */
public final class ClientboundBlockEntityDataDeduplicator {

    public static final String ENABLED_PROPERTY = "bandwidthoptimizer.transport.blockEntityDedupEnabled";
    static final int MAX_BASELINE_BYTES = 16 * 1024;
    static final int MAX_ENTRIES_PER_CHANNEL = 4096;
    static final long REFRESH_NANOS = 10_000_000_000L;

    private static final AttributeKey<State> STATE_KEY =
            AttributeKey.valueOf("bandwidthoptimizer:block_entity_data_dedup");

    private static final AtomicLong SAVED_BYTES = new AtomicLong();
    private static final AtomicLong DROPPED_PACKETS = new AtomicLong();
    private static final AtomicLong ACCEPTED_BYTES = new AtomicLong();
    private static final AtomicLong ACCEPTED_PACKETS = new AtomicLong();

    private ClientboundBlockEntityDataDeduplicator() {}

    public static boolean isEnabled() {
        String raw = System.getProperty(ENABLED_PROPERTY);
        return raw == null || raw.isBlank() || Boolean.parseBoolean(raw.trim());
    }

    public static Candidate inspect(
            ChannelHandlerContext context,
            Packet<?> packet,
            PacketFlow flow,
            ByteBuf out,
            int start
    ) {
        if (context == null || packet == null || out == null || flow != PacketFlow.CLIENTBOUND) {
            return Candidate.NONE;
        }
        return inspect(context.channel(), packet, out, start, System.nanoTime());
    }

    static Candidate inspect(Channel channel, Packet<?> packet, ByteBuf out, int start, long now) {
        if (channel == null || packet == null || out == null) {
            return Candidate.NONE;
        }
        String className = packet.getClass().getName();
        if (className.endsWith("ClientboundLoginPacket")
                || className.endsWith("ClientboundStartConfigurationPacket")
                || className.endsWith("ClientboundRespawnPacket")) {
            reset(channel);
            return Candidate.NONE;
        }

        // Invalidate affected chunk/position baselines on any state-mutating chunk/block packet
        if (packet instanceof ClientboundForgetLevelChunkPacket forget) {
            ChunkPos chunkPos = ChunkCoordinateCompat.forgetPosition(forget);
            if (chunkPos != null) {
                invalidateChunk(channel, ChunkCoordinateCompat.x(chunkPos), ChunkCoordinateCompat.z(chunkPos));
            }
            return Candidate.NONE;
        }
        if (packet instanceof ClientboundLevelChunkWithLightPacket chunkPkt) {
            invalidateChunk(channel, PlayPacketCompat.x(chunkPkt), PlayPacketCompat.z(chunkPkt));
            return Candidate.NONE;
        }
        if (packet instanceof ClientboundBlockUpdatePacket blockUpdate) {
            invalidatePos(channel, blockUpdate.getPos().asLong());
            return Candidate.NONE;
        }
        if (className.endsWith("ClientboundSectionBlocksUpdatePacket")) {
            // Section update can replace multiple blocks; conservative clear or let individual updates refresh
            // Extract section pos long from wire if needed; simplest & zero-cost: skip full clear only if no cache
            State st = channel.attr(STATE_KEY).get();
            if (st != null && !st.entries.isEmpty()) {
                // Wire format after packetId VarInt is 8-byte SectionPos long: (cx << 42) | (cz << 20) | (cy)
                long secLong = readSectionPosFromWire(out, start);
                if (secLong != Long.MIN_VALUE) {
                    int cx = (int) (secLong >> 42);
                    int cz = (int) ((secLong << 22) >> 42);
                    invalidateChunk(channel, cx, cz);
                } else {
                    st.clear();
                }
            }
            return Candidate.NONE;
        }

        if (!(packet instanceof ClientboundBlockEntityDataPacket bePacket)) {
            return Candidate.NONE;
        }
        if (!isEnabled()) {
            reset(channel);
            return Candidate.NONE;
        }

        int length = out.writerIndex() - start;
        if (start < 0 || length <= 0) {
            return Candidate.NONE;
        }

        long posLong = bePacket.getPos().asLong();
        return inspectRaw(channel, posLong, out, start, length, now);
    }

    /** Direct raw-buffer entry point (also used by offline replay & unit tests). */
    static Candidate inspectRaw(Channel channel, long posLong, ByteBuf out, int start, int length, long now) {
        State state = state(channel);
        if (length > MAX_BASELINE_BYTES) {
            synchronized (state) {
                state.entries.remove(posLong);
            }
            return new Candidate(state, posLong, null, length, now, false);
        }

        synchronized (state) {
            Entry existing = state.entries.get(posLong);
            if (existing != null
                    && existing.bytes.length == length
                    && (now - existing.committedAt) < REFRESH_NANOS
                    && equal(out, start, existing.bytes)) {
                out.writerIndex(start);
                SAVED_BYTES.addAndGet(length);
                DROPPED_PACKETS.incrementAndGet();
                return Candidate.DROPPED;
            }
        }

        byte[] copy = new byte[length];
        out.getBytes(start, copy);
        return new Candidate(state, posLong, copy, length, now, false);
    }

    public static void commit(Candidate candidate) {
        if (candidate == null || candidate.state == null || candidate.dropped) {
            return;
        }
        State st = candidate.state;
        synchronized (st) {
            if (candidate.bytes == null) {
                st.entries.remove(candidate.posLong);
            } else {
                st.entries.put(candidate.posLong, new Entry(candidate.bytes, candidate.now));
            }
        }
        ACCEPTED_BYTES.addAndGet(candidate.length);
        ACCEPTED_PACKETS.incrementAndGet();
    }

    public static void invalidatePos(Channel channel, long posLong) {
        if (channel == null) return;
        State st = channel.attr(STATE_KEY).get();
        if (st == null) return;
        synchronized (st) {
            st.entries.remove(posLong);
        }
    }

    public static void invalidateChunk(Channel channel, int chunkX, int chunkZ) {
        if (channel == null) return;
        State st = channel.attr(STATE_KEY).get();
        if (st == null) return;
        synchronized (st) {
            if (st.entries.isEmpty()) return;
            Iterator<Map.Entry<Long, Entry>> it = st.entries.entrySet().iterator();
            while (it.hasNext()) {
                long posLong = it.next().getKey();
                int bx = BlockPos.getX(posLong);
                int bz = BlockPos.getZ(posLong);
                if ((bx >> 4) == chunkX && (bz >> 4) == chunkZ) {
                    it.remove();
                }
            }
        }
    }

    public static void reset(Channel channel) {
        if (channel == null) return;
        State st = channel.attr(STATE_KEY).get();
        if (st != null) {
            synchronized (st) {
                st.clear();
            }
        }
    }

    public static String statsSummary() {
        return "dropped=" + DROPPED_PACKETS.get()
                + ", savedBytes=" + SAVED_BYTES.get()
                + ", accepted=" + ACCEPTED_PACKETS.get()
                + ", acceptedBytes=" + ACCEPTED_BYTES.get();
    }

    public static void resetStatsForTest() {
        SAVED_BYTES.set(0);
        DROPPED_PACKETS.set(0);
        ACCEPTED_BYTES.set(0);
        ACCEPTED_PACKETS.set(0);
    }

    private static State state(Channel channel) {
        State st = channel.attr(STATE_KEY).get();
        if (st != null) return st;
        State created = new State();
        State raced = channel.attr(STATE_KEY).setIfAbsent(created);
        if (raced != null) return raced;
        channel.closeFuture().addListener(ignored -> {
            synchronized (created) {
                created.clear();
            }
        });
        return created;
    }

    private static boolean equal(ByteBuf buf, int start, byte[] bytes) {
        for (int i = 0; i < bytes.length; i++) {
            if (buf.getByte(start + i) != bytes[i]) return false;
        }
        return true;
    }

    private static long readSectionPosFromWire(ByteBuf out, int start) {
        int end = out.writerIndex();
        int pos = start;
        // Skip packetId VarInt
        for (int i = 0; i < 5; i++) {
            if (pos >= end) return Long.MIN_VALUE;
            int b = out.getByte(pos++) & 0xFF;
            if ((b & 0x80) == 0) break;
        }
        if (pos + 8 > end) return Long.MIN_VALUE;
        return out.getLong(pos);
    }

    private static final class Entry {
        final byte[] bytes;
        final long committedAt;

        Entry(byte[] bytes, long committedAt) {
            this.bytes = bytes;
            this.committedAt = committedAt;
        }
    }

    private static final class State {
        final LinkedHashMap<Long, Entry> entries = new LinkedHashMap<>(256, 0.75f, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<Long, Entry> eldest) {
                return size() > MAX_ENTRIES_PER_CHANNEL;
            }
        };

        void clear() {
            entries.clear();
        }
    }

    public static final class Candidate {
        static final Candidate NONE = new Candidate(null, 0L, null, 0, 0L, false);
        static final Candidate DROPPED = new Candidate(null, 0L, null, 0, 0L, true);
        final State state;
        final long posLong;
        final byte[] bytes;
        final int length;
        final long now;
        final boolean dropped;

        Candidate(State state, long posLong, byte[] bytes, int length, long now, boolean dropped) {
            this.state = state;
            this.posLong = posLong;
            this.bytes = bytes;
            this.length = length;
            this.now = now;
            this.dropped = dropped;
        }

        public boolean dropped() {
            return this.dropped;
        }
    }
}
