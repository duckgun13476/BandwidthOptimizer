package com.PinkCats.bandwidthoptimizer;

import com.PinkCats.bandwidthoptimizer.chat.ChatEncryption;
import com.PinkCats.bandwidthoptimizer.chat.ClientChatStatus;
import net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.loader.api.FabricLoader;

final class FabricChat {
    private FabricChat() {}

    static void registerServer() {
        ServerLifecycleEvents.SERVER_STARTING.register(server ->
                ChatEncryption.startServer(FabricLoader.getInstance().getConfigDir(), Config.requireChat,
                        server.isDedicatedServer()));
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> ChatEncryption.stopServer());
    }

    static void registerClient() {
        ChatEncryption.initClient(FabricLoader.getInstance().getConfigDir(), () -> Config.clientChat);
        ClientSendMessageEvents.ALLOW_CHAT.register(message -> ClientChatStatus.allowChat(
                feedback -> net.minecraft.client.Minecraft.getInstance().player.sendSystemMessage(feedback)));
    }
}
