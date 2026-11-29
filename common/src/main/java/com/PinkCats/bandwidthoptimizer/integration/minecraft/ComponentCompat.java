package com.PinkCats.bandwidthoptimizer.integration.minecraft;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerPlayer;

public final class ComponentCompat {
    private ComponentCompat() {}

    public static MutableComponent literal(String text) {
        return Component.literal(text);
    }

    public static MutableComponent translatable(String key, Object... arguments) {
        return Component.translatable(key, arguments);
    }

    public static MutableComponent empty() {
        return Component.empty();
    }

    public static void sendSystemMessage(ServerPlayer player, Component message) {
        player.sendSystemMessage(message);
    }
}
