package com.PinkCats.bandwidthoptimizer.chat;

import com.PinkCats.bandwidthoptimizer.Bandwidthoptimizer;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientChatEvent;

@EventBusSubscriber(modid = Bandwidthoptimizer.MODID, value = Dist.CLIENT)
public final class ChatEncryptionFeedback {
    private ChatEncryptionFeedback() {}

    @SubscribeEvent
    public static void sendChat(ClientChatEvent event) {
        Minecraft game = Minecraft.getInstance();
        if (!ClientChatStatus.allowChat(message -> game.player.sendSystemMessage(message))) event.setCanceled(true);
    }
}
