package com.PinkCats.bandwidthoptimizer.mixin.extradelight;

import com.PinkCats.bandwidthoptimizer.integration.extradelight.WorkstationBroadcastCache;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

import java.util.List;

@Mixin(ChunkHolder.class)
public abstract class WorkstationBroadcastMixin {
    @Unique
    private static final boolean bandwidthoptimizer$deduplicateVats = Boolean.parseBoolean(
            System.getProperty("bandwidthoptimizer.compat.vatBroadcastDedupEnabled", "true"));
    @Unique
    private static final ResourceLocation bandwidthoptimizer$vat = ResourceLocation.fromNamespaceAndPath("extradelight", "vat");

    @Unique
    private static final boolean bandwidthoptimizer$deduplicateChillers = Boolean.parseBoolean(
            System.getProperty("bandwidthoptimizer.compat.chillerBroadcastDedupEnabled", "true"));
    @Unique
    private static final ResourceLocation bandwidthoptimizer$chiller = ResourceLocation.fromNamespaceAndPath("extradelight", "chiller");

    @Unique
    private static boolean bandwidthoptimizer$canDeduplicate(ClientboundBlockEntityDataPacket update) {
        ResourceLocation type = BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(update.getType());
        return (bandwidthoptimizer$deduplicateVats && bandwidthoptimizer$vat.equals(type))
                || (bandwidthoptimizer$deduplicateChillers && bandwidthoptimizer$chiller.equals(type));
    }

    // Only routine chunk-holder broadcasts. Initial chunk data and explicit correction sends keep their own path.
    @WrapOperation(method = "broadcastBlockEntity", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/ChunkHolder;broadcast(Ljava/util/List;Lnet/minecraft/network/protocol/Packet;)V"))
    private void bandwidthoptimizer$broadcastWorkstation(ChunkHolder holder, List<ServerPlayer> recipients, Packet<?> packet,
            Operation<Void> original, List<ServerPlayer> watching, Level level, BlockPos pos) {
        if (!(packet instanceof ClientboundBlockEntityDataPacket update)
                || !bandwidthoptimizer$canDeduplicate(update)
                || recipients.isEmpty() || !pos.equals(update.getPos())) {
            original.call(holder, recipients, packet);
            return;
        }
        LevelChunk chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        BlockEntity entity = chunk == null ? null : chunk.getBlockEntity(pos);
        if (entity == null || entity.getType() != update.getType()) {
            original.call(holder, recipients, packet);
            return;
        }
        WorkstationBroadcastCache cache = WorkstationBroadcastCache.forChunk(chunk);
        long key = pos.asLong();
        // Container interaction can change a client's slots locally between authoritative updates.
        for (ServerPlayer player : recipients) {
            if (player.containerMenu != player.inventoryMenu) {
                cache.forget(key);
                original.call(holder, recipients, packet);
                return;
            }
        }
        cache.observeViewers(recipients);
        long tick = level.getGameTime();
        var state = entity.getBlockState();
        var tag = update.getTag();
        if (cache.duplicate(key, entity, state, tag, tick)) return;
        cache.forget(key);
        original.call(holder, recipients, packet);
        cache.remember(key, entity, state, tag, tick);
    }
}
