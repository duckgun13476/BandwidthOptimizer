package com.PinkCats.bandwidthoptimizer.client.config;

import com.PinkCats.bandwidthoptimizer.Bandwidthoptimizer;
import com.PinkCats.bandwidthoptimizer.Config;
import com.PinkCats.bandwidthoptimizer.FabricTomlSettings;
import net.fabricmc.loader.api.FabricLoader;
import com.PinkCats.bandwidthoptimizer.chunk.persistent.ChunkPersistentClientCache;

public final class ClientChunkCacheConfig {

    private static final long BYTES_PER_MB = 1024L * 1024L;
    private static final String MAX_MEMORY_OVERRIDE_PROPERTY =
            Config.RuntimeProperty.Client.CHUNK_CACHE_MAX_MEMORY_MB;
    private static final String RECYCLE_TRIGGER_OVERRIDE_PROPERTY =
            Config.RuntimeProperty.Client.CHUNK_CACHE_RECYCLE_TRIGGER_FREE_MB;

    private static final String DEFAULT_FILE = """
            # Restart the client after editing. All sizes are in MiB.
            [client-chunk-cache]
            # Estimated RAM budget for BO chunk caches (50-500).
            chunk_cache_max_memory_mb = 110
            # Evict below this much free cache space (1-128, at most the RAM budget minus 1).
            chunk_cache_recycle_trigger_free_mb = 10
            # Persistent chunk budget (128-4096). Compaction reclaims evicted space later.
            persistent_cache_max_disk_mb = 256
            """;

    private static volatile int chunkCacheMaxMemoryMb = Config.RuntimeProperty.Client.DEFAULT_CHUNK_CACHE_MAX_MEMORY_MB;
    private static volatile int chunkCacheRecycleTriggerFreeMb =
            Config.RuntimeProperty.Client.DEFAULT_CHUNK_CACHE_RECYCLE_TRIGGER_FREE_MB;

    private ClientChunkCacheConfig() {}

    public static RuntimeConfig currentRuntimeConfig() {
        var settings = FabricTomlSettings.load(
                FabricLoader.getInstance().getConfigDir().resolve("bandwidthoptimizer-client.toml"), DEFAULT_FILE);
        String section = "client-chunk-cache.";
        return new RuntimeConfig(
                readIntOverride(MAX_MEMORY_OVERRIDE_PROPERTY, settings.number(section + "chunk_cache_max_memory_mb", 110, 50, 500)),
                readIntOverride(RECYCLE_TRIGGER_OVERRIDE_PROPERTY, settings.number(section + "chunk_cache_recycle_trigger_free_mb", 10, 1, 128)),
                settings.number(section + "persistent_cache_max_disk_mb", 256, 128, 4096)
        );
    }

    // clear when cache over limit
    public static void applyRuntimeConfig(RuntimeConfig runtimeConfig) {
        boolean hasMaxMemoryOverride = hasIntOverride(MAX_MEMORY_OVERRIDE_PROPERTY);
        boolean hasRecycleTriggerOverride = hasIntOverride(RECYCLE_TRIGGER_OVERRIDE_PROPERTY);

        int safeMaxMemoryMb = runtimeConfig == null ? 110 : runtimeConfig.chunkCacheMaxMemoryMb();
        safeMaxMemoryMb = Math.max(hasMaxMemoryOverride ? 2 : 50, Math.min(500, safeMaxMemoryMb));

        int safeRecycleTriggerFreeMb = runtimeConfig == null ? 10 : runtimeConfig.chunkCacheRecycleTriggerFreeMb();
        safeRecycleTriggerFreeMb = Math.max(1, Math.min(safeMaxMemoryMb - 1, safeRecycleTriggerFreeMb));

        int safePersistentCacheMaxDiskMb = runtimeConfig == null ? 256 : runtimeConfig.persistentCacheMaxDiskMb();
        safePersistentCacheMaxDiskMb = Math.max(128, Math.min(4096, safePersistentCacheMaxDiskMb));

        chunkCacheMaxMemoryMb = safeMaxMemoryMb;
        chunkCacheRecycleTriggerFreeMb = safeRecycleTriggerFreeMb;
        ChunkPersistentClientCache.configurePersistentCacheMaxDiskBytes((long) safePersistentCacheMaxDiskMb * BYTES_PER_MB);

        Bandwidthoptimizer.LOGGER.info(
                "[ChunkCache][Config] maxMemoryMb={}, recycleTriggerFreeMb={}, configuredDiskMb={}, maxOverride={}, recycleOverride={}",
                chunkCacheMaxMemoryMb,
                chunkCacheRecycleTriggerFreeMb,
                safePersistentCacheMaxDiskMb,
                hasMaxMemoryOverride,
                hasRecycleTriggerOverride
        );
    }


    public static long chunkCacheMaxMemoryBytes() {
        return Math.max(chunkCacheMaxMemoryMb, 1) * BYTES_PER_MB;
    }


    public static long chunkCacheRecycleTriggerFreeBytes() {
        return Math.max(chunkCacheRecycleTriggerFreeMb, 1) * BYTES_PER_MB;
    }


    public static long chunkCacheRecycleTargetFreeBytes() {
        long maxBytes = chunkCacheMaxMemoryBytes();
        long triggerFreeBytes = chunkCacheRecycleTriggerFreeBytes();
        long targetFreeBytes = Math.min(maxBytes - BYTES_PER_MB, triggerFreeBytes + 10L * BYTES_PER_MB);
        return Math.max(targetFreeBytes, triggerFreeBytes);
    }

    public record RuntimeConfig(
            int chunkCacheMaxMemoryMb,
            int chunkCacheRecycleTriggerFreeMb,
            int persistentCacheMaxDiskMb
    ) {
    }

    private static int readIntOverride(String propertyName, int fallbackValue) {
        if (propertyName == null || propertyName.isBlank()) {
            return fallbackValue;
        }

        String rawValue = System.getProperty(propertyName);
        if (rawValue == null || rawValue.isBlank()) {
            return fallbackValue;
        }

        try {
            return Integer.parseInt(rawValue.trim());
        } catch (NumberFormatException ignored) {
            return fallbackValue;
        }
    }

    private static boolean hasIntOverride(String propertyName) {
        if (propertyName == null || propertyName.isBlank()) {
            return false;
        }

        String rawValue = System.getProperty(propertyName);
        if (rawValue == null || rawValue.isBlank()) {
            return false;
        }

        try {
            Integer.parseInt(rawValue.trim());
            return true;
        } catch (NumberFormatException ignored) {
            return false;
        }
    }
}
