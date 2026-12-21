package com.PinkCats.bandwidthoptimizer;

import com.PinkCats.bandwidthoptimizer.channel.ChannelTransportPacketCodec;
import com.PinkCats.bandwidthoptimizer.channel.ChannelTransportSession;
import com.PinkCats.bandwidthoptimizer.channel.ChannelTransportStateManager;
import com.PinkCats.bandwidthoptimizer.channel.algorithm.ChannelTransportLayerRuntimeConfig;
import com.PinkCats.bandwidthoptimizer.debug.DebugRuntimeConfig;
import com.PinkCats.bandwidthoptimizer.integration.bungeecord.ProxyControlChannelRegistry;
import com.PinkCats.bandwidthoptimizer.recipe.RecipeSyncRuntimeConfig;
import io.netty.channel.embedded.EmbeddedChannel;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

public final class PlaySettingsRegressionMain {
    public static void main(String[] args) throws Exception {
        Path dir = Files.createTempDirectory("bo-settings-");
        Path file = dir.resolve("bandwidthoptimizer-common.toml");
        String property = "bandwidthoptimizer.proxyControlConfigPath";
        String streaming = "bandwidthoptimizer.streamingZstd";
        String previousPath = System.getProperty(property);
        String previousStreaming = System.getProperty(streaming);
        EmbeddedChannel live = new EmbeddedChannel();
        try {
            System.setProperty(property, file.toString());
            System.clearProperty(streaming);
            PlaySettings.loadFabric(file);
            PlaySettings defaults = new PlaySettings(false, true, true, true, 4, 4096, 8192, 2097152, 8, 128);
            require(PlaySettings.from(FabricTomlSettings.read(file)).equals(defaults), "generated defaults");
            require(streams(live), "default streaming");
            verifyFrame(live, true);
            String custom = """
                    [debug]
                    debug_analysis = true
                    [proxy]
                    additional_control_channels = ["example:sync"]
                    [play-batch]
                    enable_batch_template_dictionary = false
                    persistent_recipe_delta_enabled = false # explicit
                    [streaming-zstd]
                    cross_frame_enabled = false
                    batch_streaming_zstd_level = 7
                    [template-dictionary]
                    batch_template_dictionary_max_packet_bytes = 2200
                    batch_template_dictionary_max_entries = 90
                    batch_template_dictionary_max_payload_bytes = 65536
                    batch_template_dictionary_max_diff_runs = 3
                    batch_template_dictionary_max_changed_bytes = 65
                    """;
            Files.writeString(file, custom);
            PlaySettings.loadFabric(file);
            String upgraded = Files.readString(file);
            require(upgraded.contains("# Enable extra packet rankings"), "missing help for existing keys");
            String expected = custom.substring(custom.indexOf("[proxy]"))
                    + "[chat-encryption]\nenabled = false\nclientEnabled = true\n"
                    + custom.substring(0, custom.indexOf("[proxy]"));
            require(upgraded.lines().filter(line -> !line.startsWith("#") && !line.isBlank()).toList()
                    .equals(expected.lines().toList()), "changed settings, section order or inline comments");
            require(DebugRuntimeConfig.isAnalysisEnabled(), "analysis");
            require(!ChannelTransportLayerRuntimeConfig.isMappingEnabled(), "mapping");
            require(!RecipeSyncRuntimeConfig.isEnabled(), "recipes");
            require(Config.batchStreamingZstdLevel == 7 && Config.batchTemplateDictionaryMaxPacketBytes == 2200
                    && Config.batchTemplateDictionaryMaxEntries == 90 && Config.batchTemplateDictionaryMaxPayloadBytes == 65536
                    && Config.batchTemplateDictionaryMaxDiffRuns == 3 && Config.batchTemplateDictionaryMaxChangedBytes == 65,
                    "dictionary and compression settings");
            ProxyControlChannelRegistry.reload();
            require(ProxyControlChannelRegistry.contains("example:sync"), "proxy list");
            require(streams(live) && !newConnectionStreams(), "session boundary");
            EmbeddedChannel fresh = new EmbeddedChannel();
            try {
                verifyFrame(fresh, false);
            } finally {
                fresh.finishAndReleaseAll();
            }
            System.setProperty(streaming, "true");
            require(newConnectionStreams(), "explicit streaming override");
            System.clearProperty(streaming);
            Files.writeString(file, "[play-batch]\nenable_batch_streaming_zstd=false\n[streaming-zstd]\nbatch_streaming_zstd_level=21\n");
            PlaySettings.loadFabric(file);
            require(newConnectionStreams() && Config.batchStreamingZstdLevel == 4, "legacy and invalid values");
            ProxyControlChannelRegistry.reload();
            require(!ProxyControlChannelRegistry.contains("example:sync"), "removed proxy channel");
            verifyFabricUpgrade(file);
            System.out.println("PLAY configuration regression passed.");
        } finally {
            live.finishAndReleaseAll();
            restore(property, previousPath);
            restore(streaming, previousStreaming);
            Files.deleteIfExists(file);
            Files.deleteIfExists(dir);
        }
    }

    private static void verifyFabricUpgrade(Path file) throws Exception {
        String list = "additional_control_channels = [\r\n    \"example:sync\", # keep\r\n]";
        String legacy = "# local notes\r\n[debug]\r\ndebug_analysis = false\r\n[proxy]\r\n" + list
                + "\r\n[streaming-zstd]\r\n# custom\r\ncross_frame_enabled=false # keep\r\n"
                + "[other]\r\ncustom = 5";
        Files.writeString(file, legacy);
        PlaySettings.loadFabric(file);
        String upgraded = Files.readString(file);
        require(upgraded.contains("[chat-encryption]") && upgraded.contains("clientEnabled = true")
                && upgraded.indexOf("[proxy]") < upgraded.indexOf("[play-batch]")
                && upgraded.indexOf("[chat-encryption]") < upgraded.indexOf("[debug]")
                && upgraded.indexOf("[other]") < upgraded.indexOf("[debug]"), "chat defaults and debug last");
        require(upgraded.contains("# local notes") && upgraded.contains("# custom")
                && upgraded.contains("cross_frame_enabled=false # keep") && upgraded.contains(list)
                && upgraded.contains("[other]\r\ncustom = 5"), "preserve custom settings");
        require(upgraded.contains("batch_streaming_zstd_level = 4")
                && upgraded.contains("persistent_recipe_delta_enabled = true")
                && upgraded.contains("# False still compresses individual frames.")
                && !upgraded.replace("\r\n", "").contains("\n"), "fill missing keys and comments");
        ProxyControlChannelRegistry.reload();
        require(!Config.crossFrameEnabled && ProxyControlChannelRegistry.contains("example:sync"), "upgrade values");
        Files.setLastModifiedTime(file, java.nio.file.attribute.FileTime.fromMillis(1234567890000L));
        var timestamp = Files.getLastModifiedTime(file);
        PlaySettings.loadFabric(file);
        require(Files.readString(file).equals(upgraded) && Files.getLastModifiedTime(file).equals(timestamp),
                "second load must not rewrite the file");
        String incomplete = "[proxy]\nadditional_control_channels = [\n";
        Files.writeString(file, incomplete);
        PlaySettings.loadFabric(file);
        require(Files.readString(file).equals(incomplete), "leave incomplete arrays untouched");
    }

    private static void verifyFrame(EmbeddedChannel channel, boolean streaming) {
        byte[] payload = new byte[2048];
        Arrays.fill(payload, (byte) 42);
        var sender = ChannelTransportStateManager.getOrCreateSession(channel);
        var frame = ChannelTransportPacketCodec.wrapPacket(sender, payload);
        require(ChannelTransportPacketCodec.isStreamingFrame(frame.transportFrameBytes()) == streaming, "frame mode");
        require(frame.telemetry().zstdEnabled() && frame.zstdBodyBytes() < payload.length, "compression");
        try (var receiver = new ChannelTransportSession()) {
            var decoded = ChannelTransportPacketCodec.tryUnwrapPacket(receiver, frame.transportFrameBytes());
            require(Arrays.equals(payload, decoded.restoredPacketBytesList().get(0)), "round trip");
        }
    }

    private static boolean newConnectionStreams() {
        EmbeddedChannel channel = new EmbeddedChannel();
        try {
            return streams(channel);
        } finally {
            channel.finishAndReleaseAll();
        }
    }

    private static boolean streams(EmbeddedChannel channel) {
        return ChannelTransportStateManager.getOrCreateSession(channel).isCrossFrameZstdEnabled();
    }

    private static void restore(String key, String previous) {
        if (previous == null) System.clearProperty(key);
        else System.setProperty(key, previous);
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
