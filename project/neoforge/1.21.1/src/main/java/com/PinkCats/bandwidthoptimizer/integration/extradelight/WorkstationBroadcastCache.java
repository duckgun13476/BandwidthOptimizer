package com.PinkCats.bandwidthoptimizer.integration.extradelight;

import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.ChunkWatchEvent;

import java.lang.ref.WeakReference;
import java.util.LinkedHashMap;
import java.util.List;

@EventBusSubscriber(modid = "bandwidthoptimizer")
public final class WorkstationBroadcastCache {
    // Only watched chunks with actual workstation broadcasts allocate baselines.
    private static final Cache<LevelChunk, WorkstationBroadcastCache> CHUNKS =
            CacheBuilder.newBuilder().weakKeys().maximumSize(256).build();
    private final LinkedHashMap<Long, Snapshot> baselines = new LinkedHashMap<>();
    private int[] viewers = new int[0];

    public static WorkstationBroadcastCache forChunk(LevelChunk chunk) {
        return CHUNKS.asMap().computeIfAbsent(chunk, ignored -> new WorkstationBroadcastCache());
    }

    @SubscribeEvent
    public static void sent(ChunkWatchEvent.Sent event) {
        CHUNKS.invalidate(event.getChunk());
    }

    public void observeViewers(List<ServerPlayer> players) {
        if (viewers.length == players.size()) {
            int i = 0;
            while (i < viewers.length && viewers[i] == players.get(i).getId()) i++;
            if (i == viewers.length) return;
        }
        baselines.clear();
        viewers = new int[players.size()];
        for (int i = 0; i < viewers.length; i++) viewers[i] = players.get(i).getId();
    }

    public boolean duplicate(long pos, BlockEntity entity, BlockState state, CompoundTag tag, long tick) {
        Snapshot previous = baselines.get(pos);
        return previous != null && previous.owner.get() == entity && previous.state == state
                && tick >= previous.tick && tick - previous.tick < 100 && previous.tag.equals(tag);
    }

    public void forget(long pos) {
        baselines.remove(pos);
    }

    public void remember(long pos, BlockEntity entity, BlockState state, CompoundTag tag, long tick) {
        if (tag == null || tag.sizeInBytes() > 4096) {
            forget(pos);
            return;
        }
        if (baselines.size() >= 32 && !baselines.containsKey(pos)) baselines.remove(baselines.keySet().iterator().next());
        baselines.put(pos, new Snapshot(new WeakReference<>(entity), state, tag.copy(), tick));
    }

    private record Snapshot(WeakReference<BlockEntity> owner, BlockState state, CompoundTag tag, long tick) {}
}
