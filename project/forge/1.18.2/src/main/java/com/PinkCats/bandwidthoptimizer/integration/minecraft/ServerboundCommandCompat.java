package com.PinkCats.bandwidthoptimizer.integration.minecraft;

import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ServerboundChatPacket;

public final class ServerboundCommandCompat {
    private ServerboundCommandCompat() {}

    public static String command(Packet<?> packet) {
        if (packet instanceof ServerboundChatPacket chatPacket && chatPacket.getMessage().startsWith("/")) {
            return chatPacket.getMessage().substring(1);
        }
        return null;
    }
}
