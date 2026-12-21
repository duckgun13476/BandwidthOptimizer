package com.PinkCats.bandwidthoptimizer.chat;

import com.PinkCats.bandwidthoptimizer.integration.minecraft.ComponentCompat;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

import java.util.function.Consumer;

public final class ClientChatStatus {
    private ClientChatStatus() {}

    public static Component status() {
        var listener = Minecraft.getInstance().getConnection();
        return ChatEncryption.status(listener == null ? null : listener.getConnection());
    }

    public static boolean allowChat(Consumer<Component> feedback) {
        Minecraft game = Minecraft.getInstance();
        var listener = game.getConnection();
        if (listener == null || !ChatEncryption.awaitingAuthentication(listener.getConnection())) return true;
        feedback.accept(ComponentCompat.translatable("chat.bandwidthoptimizer.pending"));
        return false;
    }
}
