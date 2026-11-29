package com.PinkCats.bandwidthoptimizer.integration.minecraft;

import com.PinkCats.bandwidthoptimizer.BandwidthOptimizerLifecycle;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.world.ChunkEvent;
import net.minecraftforge.event.world.ChunkWatchEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;

public final class ForgeTransportPlatform {
    private static boolean registered;

    private ForgeTransportPlatform() {}

    public static synchronized void registerLifecycle() {
        if (!registered) {
            MinecraftForge.EVENT_BUS.register(ForgeTransportPlatform.class);
            registered = true;
        }
    }

    public static void registerAcceptedPayload(ResourceLocation id, String protocolVersion) {
        var accept = NetworkRegistry.acceptMissingOr(protocolVersion);
        var channel = NetworkRegistry.newEventChannel(id, () -> protocolVersion, accept, accept);
        channel.addListener(ForgeTransportPlatform::acceptClientPayload);
        channel.addListener(ForgeTransportPlatform::acceptServerPayload);
    }

    private static void acceptClientPayload(NetworkEvent.ClientCustomPayloadEvent event) {
        event.getSource().get().setPacketHandled(true);
    }

    private static void acceptServerPayload(NetworkEvent.ServerCustomPayloadEvent event) {
        event.getSource().get().setPacketHandled(true);
    }

    @SubscribeEvent
    public static void onPlayerLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            BandwidthOptimizerLifecycle.onPlayerLogin(player);
        }
    }

    @SubscribeEvent
    public static void onPlayerRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            BandwidthOptimizerLifecycle.onPlayerRespawn(player);
        }
    }

    @SubscribeEvent
    public static void onPlayerDimensionChange(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            BandwidthOptimizerLifecycle.onPlayerDimensionChange(player);
        }
    }

    @SubscribeEvent
    public static void onPlayerLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            BandwidthOptimizerLifecycle.onPlayerLogout(player);
        }
    }

    @SubscribeEvent
    public static void onChunkWatch(ChunkWatchEvent.Watch event) {
        BandwidthOptimizerLifecycle.onChunkWatch(event.getPlayer(), event.getPos());
    }

    @SubscribeEvent
    public static void onChunkUnwatch(ChunkWatchEvent.UnWatch event) {
        BandwidthOptimizerLifecycle.onChunkUnwatch(event.getPlayer(), event.getWorld(), event.getPos());
    }

    @SubscribeEvent
    public static void onChunkUnload(ChunkEvent.Unload event) {
        if (event.getWorld() instanceof ServerLevel level) {
            BandwidthOptimizerLifecycle.onChunkUnload(level, event.getChunk().getPos());
        }
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase == TickEvent.Phase.END) {
            BandwidthOptimizerLifecycle.onServerTickEnd();
        }
    }
}
