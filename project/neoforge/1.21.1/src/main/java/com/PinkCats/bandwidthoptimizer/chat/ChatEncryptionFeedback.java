package com.PinkCats.bandwidthoptimizer.chat;

import com.PinkCats.bandwidthoptimizer.Bandwidthoptimizer;
import com.PinkCats.bandwidthoptimizer.mixin.minecraft.ChatDisconnectAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.Connection;
import net.minecraft.network.DisconnectionDetails;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientChatEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;

@EventBusSubscriber(modid = Bandwidthoptimizer.MODID, value = Dist.CLIENT)
public final class ChatEncryptionFeedback {
    private static ClientPacketListener notified;

    private ChatEncryptionFeedback() {}

    static void disconnect(Connection connection, Component reason) {
        // Vanilla stores the reason only after closing, and skips it if the peer closed first.
        DisconnectionDetails details = new DisconnectionDetails(reason);
        ((ChatDisconnectAccessor) connection).bandwidthoptimizer$setChatDisconnectReason(details);
        connection.disconnect(details);
    }

    @SubscribeEvent
    public static void sendChat(ClientChatEvent event) {
        Minecraft game = Minecraft.getInstance();
        ClientPacketListener listener = game.getConnection();
        if (listener != null && ChatEncryption.awaitingAuthentication(listener.getConnection())) {
            event.setCanceled(true);
            game.gui.getChat().addMessage(Component.translatable("chat.bandwidthoptimizer.pending"));
        }
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        Minecraft game = Minecraft.getInstance();
        ClientPacketListener listener = game.getConnection();
        if (listener == null) {
            notified = null;
        } else if (listener != notified && game.player != null && ChatEncryption.authenticated(listener.getConnection())) {
            game.gui.getChat().addMessage(Component.translatable("chat.bandwidthoptimizer.encrypted"));
            notified = listener;
        }
    }
}
