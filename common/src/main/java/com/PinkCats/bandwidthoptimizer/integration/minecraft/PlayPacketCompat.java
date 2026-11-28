package com.PinkCats.bandwidthoptimizer.integration.minecraft;

import net.minecraft.network.protocol.game.ClientboundLevelChunkPacketData;
import net.minecraft.network.protocol.game.ClientboundLightUpdatePacketData;
import net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket;
import net.minecraft.network.protocol.game.ServerboundSwingPacket;
import it.unimi.dsi.fastutil.ints.IntList;
import com.PinkCats.bandwidthoptimizer.mixin.minecraft.ChunkSnapshotLightAccessor;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.network.protocol.game.ClientboundLightUpdatePacket;

public final class PlayPacketCompat {
    private PlayPacketCompat() {}

    public static int x(ClientboundLevelChunkWithLightPacket packet) {
        return packet.getX();
    }

    public static int z(ClientboundLevelChunkWithLightPacket packet) {
        return packet.getZ();
    }

    public static int x(ClientboundLightUpdatePacket packet) {
        return packet.getX();
    }

    public static int z(ClientboundLightUpdatePacket packet) {
        return packet.getZ();
    }

    public static Class<?> swingPacketClass() {
        return ServerboundSwingPacket.class;
    }

    public static IntList removedEntityIds(ClientboundRemoveEntitiesPacket packet) {
        return packet.getEntityIds();
    }

    public static ClientboundLevelChunkPacketData chunkData(ClientboundLevelChunkWithLightPacket packet) {
        return packet.getChunkData();
    }

    public static ClientboundLightUpdatePacketData lightData(ClientboundLevelChunkWithLightPacket packet) {
        return packet.getLightData();
    }

    public static void forEachBlockEntityTag(ClientboundLevelChunkWithLightPacket packet,
            ClientboundLevelChunkPacketData.BlockEntityTagOutput output) {
        packet.getChunkData().getBlockEntitiesTagsConsumer(packet.getX(), packet.getZ()).accept(output);
    }

    public static ClientboundLevelChunkWithLightPacket withLightData(ClientboundLevelChunkWithLightPacket packet,
            ClientboundLightUpdatePacketData light) {
        ((ChunkSnapshotLightAccessor) packet).bandwidthoptimizer$replaceLight(light);
        return packet;
    }
}
