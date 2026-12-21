package com.PinkCats.bandwidthoptimizer;

import com.PinkCats.bandwidthoptimizer.channel.algorithm.ChannelTransportPayloadLimits;

import java.nio.file.Path;

record PlaySettings(boolean analysis, boolean mapping, boolean recipes, boolean crossFrame,
                    int level, int packetBytes, int entries, int payloadBytes, int diffRuns, int changedBytes) {

    void apply() {
        Config.debugAnalysis = analysis;
        Config.enableBatchTemplateDictionary = mapping;
        Config.enablePersistentRecipeDelta = recipes;
        Config.crossFrameEnabled = crossFrame;
        Config.batchStreamingZstdLevel = level;
        Config.batchTemplateDictionaryMaxPacketBytes = packetBytes;
        Config.batchTemplateDictionaryMaxEntries = entries;
        Config.batchTemplateDictionaryMaxPayloadBytes = payloadBytes;
        Config.batchTemplateDictionaryMaxDiffRuns = diffRuns;
        Config.batchTemplateDictionaryMaxChangedBytes = changedBytes;
    }

    private static final String DEFAULT_FILE = """
            # Restart after editing. Match PLAY mapping and dictionary limits on both ends.
            [proxy]
            # Exact proxy channel IDs that bypass BO wrapping, e.g. ["example:sync"]. Reload with /bo reload.
            additional_control_channels = []

            [play-batch]
            # Use PLAY packet mapping. Match both ends and reconnect after changing it.
            enable_batch_template_dictionary = true
            # Reuse verified recipe data when both ends negotiate it.
            persistent_recipe_delta_enabled = true

            [streaming-zstd]
            # False still compresses individual frames.
            cross_frame_enabled = true
            # Zstd level for new sessions (1-20). Higher levels can cost more CPU.
            batch_streaming_zstd_level = 4

            [template-dictionary]
            # Largest packet eligible for mapping, in bytes (1-67108864).
            batch_template_dictionary_max_packet_bytes = 4096
            # Maximum synchronized mappings (1-8192).
            batch_template_dictionary_max_entries = 8192
            # Budget for stored literals and templates, in bytes (1-68157440).
            batch_template_dictionary_max_payload_bytes = 2097152
            # Maximum separate runs of changed bytes in a reusable template (1-128).
            batch_template_dictionary_max_diff_runs = 8
            # Maximum total changed bytes per template (1-2147483647).
            batch_template_dictionary_max_changed_bytes = 128

            [chat-encryption]
            # Server: require encrypted player chat for all remote players. Restart after changing.
            enabled = false
            # Client: require encrypted chat with the installed server public key.
            clientEnabled = true

            [debug]
            # Enable extra packet rankings and transport telemetry.
            debug_analysis = false
            """;

    static FabricTomlSettings loadFabric(Path file) {
        FabricTomlSettings settings = FabricTomlSettings.load(file, DEFAULT_FILE);
        from(settings).apply();
        return settings;
    }

    static PlaySettings from(FabricTomlSettings settings) {
        String template = "template-dictionary.batch_template_dictionary_max_";
        return new PlaySettings(
                settings.flag("debug.debug_analysis", false),
                settings.flag("play-batch.enable_batch_template_dictionary", true),
                settings.flag("play-batch.persistent_recipe_delta_enabled", true),
                settings.flag("streaming-zstd.cross_frame_enabled", true),
                settings.number("streaming-zstd.batch_streaming_zstd_level", 4, 1, 20),
                settings.number(template + "packet_bytes", 4096, 1, ChannelTransportPayloadLimits.MAX_SINGLE_PACKET_BYTES),
                settings.number(template + "entries", 8192, 1, 8192),
                settings.number(template + "payload_bytes", 2097152, 1, ChannelTransportPayloadLimits.MAX_BATCH_PAYLOAD_BYTES),
                settings.number(template + "diff_runs", 8, 1, 128),
                settings.number(template + "changed_bytes", 128, 1, Integer.MAX_VALUE));
    }
}
