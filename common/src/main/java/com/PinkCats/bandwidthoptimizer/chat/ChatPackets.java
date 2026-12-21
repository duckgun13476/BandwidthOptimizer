package com.PinkCats.bandwidthoptimizer.chat;

import net.minecraft.network.protocol.game.ClientboundPlayerChatPacket;
import net.minecraft.network.protocol.game.ServerboundChatPacket;

final class ChatPackets {
    private ChatPackets() {}

    static boolean isChat(Object packet) {
        return packet instanceof ServerboundChatPacket || packet instanceof ClientboundPlayerChatPacket;
    }
}
