package com.PinkCats.bandwidthoptimizer.integration.minecraft;

import net.minecraft.network.protocol.game.ClientboundLevelChunkPacketData;
import net.minecraft.network.protocol.game.ClientboundLightUpdatePacketData;
import net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket;
import net.minecraft.network.protocol.game.ServerboundPunchPacket;
import it.unimi.dsi.fastutil.ints.IntList;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.network.protocol.game.ClientboundLightUpdatePacket;

public final class PlayPacketCompat {
    private PlayPacketCompat() {}

    public static int x(ClientboundLevelChunkWithLightPacket packet) {
        return packet.x();
    }

    public static int z(ClientboundLevelChunkWithLightPacket packet) {
        return packet.z();
    }

    public static int x(ClientboundLightUpdatePacket packet) {
        return packet.x();
    }

    public static int z(ClientboundLightUpdatePacket packet) {
        return packet.z();
    }

    public static Class<?> swingPacketClass() {
        return ServerboundPunchPacket.class;
    }

    public static IntList removedEntityIds(ClientboundRemoveEntitiesPacket packet) {
        return packet.entityIds();
    }

    public static ClientboundLevelChunkPacketData chunkData(ClientboundLevelChunkWithLightPacket packet) {
        return packet.chunkData();
    }

    public static ClientboundLightUpdatePacketData lightData(ClientboundLevelChunkWithLightPacket packet) {
        return packet.lightData();
    }

    public static void forEachBlockEntityTag(ClientboundLevelChunkWithLightPacket packet,
            ClientboundLevelChunkPacketData.BlockEntityTagOutput output) {
        packet.chunkData().forEachBlockEntityTag(packet.x(), packet.z(), output);
    }

    public static ClientboundLevelChunkWithLightPacket withLightData(ClientboundLevelChunkWithLightPacket packet,
            ClientboundLightUpdatePacketData light) {
        return new ClientboundLevelChunkWithLightPacket(packet.x(), packet.z(), packet.chunkData(), light);
    }
}
