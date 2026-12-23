package com.PinkCats.bandwidthoptimizer.chat;

import com.electronwill.nightconfig.core.Config;
import com.electronwill.nightconfig.toml.TomlParser;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.common.ModConfigSpec;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

public final class ChatEncryptionConfig {
    static ModConfigSpec.BooleanValue clientEnabled;
    private static ModConfigSpec.BooleanValue enabled;

    public static void define(ModConfigSpec.Builder builder) {
        Config legacy = legacySettings();
        boolean serverDefault = legacy.getOrElse("enabled", false);
        boolean clientDefault = legacy.getOrElse("clientEnabled", true);
        builder.push("chat-encryption");
        enabled = builder.comment("Server: require encrypted player chat for all remote players. Restart after changing.",
                        "Distribute only config/bandwidthoptimizer/server-public.key through a trusted channel.")
                .define("enabled", serverDefault);
        clientEnabled = builder.comment("Client: require encrypted chat with the installed server public key. Reconnect after changing.")
                .define("clientEnabled", clientDefault);
        builder.pop();
    }

    // NeoForge fills missing entries from these defaults when loading the common config.
    private static Config legacySettings() {
        Path config = FMLPaths.CONFIGDIR.get();
        Path legacy = config.resolve("bandwidthoptimizer-chat.toml");
        Path common = config.resolve("bandwidthoptimizer-common.toml");
        if (Files.notExists(legacy)) return Config.inMemory();
        try {
            if (Files.exists(common)) {
                Config current = new TomlParser().parse(Files.readString(common));
                if (current.contains("chat-encryption.enabled") && current.contains("chat-encryption.clientEnabled")) {
                    return Config.inMemory();
                }
            }
            return new TomlParser().parse(Files.readString(legacy));
        } catch (IOException e) {
            throw new IllegalStateException("Could not migrate BO chat settings", e);
        }
    }

    private ChatEncryptionConfig() {}

    public static void register(boolean client) {
        if (client) ChatEncryption.initClient(FMLPaths.CONFIGDIR.get(), clientEnabled::get);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(
                (net.neoforged.neoforge.event.server.ServerStartingEvent event) ->
                        ChatEncryption.startServer(FMLPaths.CONFIGDIR.get(), enabled.get(),
                                event.getServer().isDedicatedServer()));
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(
                (net.neoforged.neoforge.event.server.ServerStoppedEvent event) -> ChatEncryption.stopServer());
    }
}
