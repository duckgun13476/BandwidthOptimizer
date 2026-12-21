package com.PinkCats.bandwidthoptimizer.chat;

import net.minecraft.network.chat.ChatType;
import net.minecraft.network.protocol.game.ClientboundChatPacket;
import net.minecraft.network.protocol.game.ServerboundChatPacket;

final class ChatPackets {
    private ChatPackets() {}

    static boolean isChat(Object packet) {
        if (packet instanceof ServerboundChatPacket chat) return !chat.getMessage().startsWith("/");
        return packet instanceof ClientboundChatPacket chat && chat.getType() == ChatType.CHAT;
    }
}
