package com.PinkCats.bandwidthoptimizer.chat;

import com.PinkCats.bandwidthoptimizer.Bandwidthoptimizer;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import net.minecraftforge.client.event.ClientChatEvent;

@EventBusSubscriber(modid = Bandwidthoptimizer.MODID, value = Dist.CLIENT)
public final class ChatEncryptionFeedback {
    private ChatEncryptionFeedback() {}

    @SubscribeEvent
    public static void sendChat(ClientChatEvent event) {
        Minecraft game = Minecraft.getInstance();
        if (!ClientChatStatus.allowChat(message -> game.gui.getChat().addMessage(message))) event.setCanceled(true);
    }
}
