package com.PinkCats.bandwidthoptimizer.integration.minecraft;

import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ServerboundChatCommandPacket;

public final class ServerboundCommandCompat {
    private ServerboundCommandCompat() {}

    public static String command(Packet<?> packet) {
        return packet instanceof ServerboundChatCommandPacket commandPacket ? commandPacket.command() : null;
    }
}
