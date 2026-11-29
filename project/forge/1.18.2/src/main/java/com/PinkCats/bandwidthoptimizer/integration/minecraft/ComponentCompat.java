package com.PinkCats.bandwidthoptimizer.integration.minecraft;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.TextComponent;
import net.minecraft.network.chat.TranslatableComponent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.Util;

public final class ComponentCompat {
    private ComponentCompat() {}

    public static MutableComponent literal(String text) {
        return new TextComponent(text);
    }

    public static MutableComponent translatable(String key, Object... arguments) {
        return new TranslatableComponent(key, arguments);
    }

    public static MutableComponent empty() {
        return new TextComponent("");
    }

    public static void sendSystemMessage(ServerPlayer player, Component message) {
        player.sendMessage(message, Util.NIL_UUID);
    }
}
