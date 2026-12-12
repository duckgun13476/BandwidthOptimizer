package com.PinkCats.bandwidthoptimizer;

import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.HashMap;
import java.util.Map;

/** The scalar subset emitted in BO's Fabric configuration files. Proxy lists have a separate registry. */
public final class FabricTomlSettings {
    private final Map<String, String> values;

    private FabricTomlSettings(Map<String, String> values) {
        this.values = values;
    }

    public static FabricTomlSettings load(Path file, String defaults) {
        try {
            if (Files.notExists(file)) {
                Files.createDirectories(file.getParent());
                try {
                    Files.writeString(file, defaults, StandardOpenOption.CREATE_NEW);
                } catch (FileAlreadyExistsException concurrentCreation) {
                    // Read the other writer's configuration.
                }
            }
            return read(file);
        } catch (IOException failure) {
            Bandwidthoptimizer.LOGGER.warn("[Config] Could not load {}. Using defaults.", file, failure);
            return new FabricTomlSettings(Map.of());
        }
    }

    static FabricTomlSettings read(Path file) throws IOException {
        if (Files.size(file) > 256 * 1024) {
            throw new IOException("BO configuration exceeds 256 KiB");
        }
        Map<String, String> values = new HashMap<>();
        String section = "";
        for (String line : Files.readAllLines(file)) {
            int comment = line.indexOf('#');
            String entry = (comment < 0 ? line : line.substring(0, comment)).trim();
            if (entry.startsWith("[") && entry.endsWith("]")) {
                section = entry.substring(1, entry.length() - 1).trim();
                continue;
            }
            int equals = entry.indexOf('=');
            if (equals > 0) {
                String key = section + "." + entry.substring(0, equals).trim();
                values.put(key, entry.substring(equals + 1).trim());
            }
        }
        return new FabricTomlSettings(values);
    }

    public boolean flag(String key, boolean fallback) {
        String value = values.get(key);
        if (value == null) return fallback;
        if ("true".equals(value)) return true;
        if ("false".equals(value)) return false;
        Bandwidthoptimizer.LOGGER.warn("[Config] Invalid boolean for {}. Using {}.", key, fallback);
        return fallback;
    }

    public int number(String key, int fallback, int min, int max) {
        String value = values.get(key);
        if (value == null) return fallback;
        try {
            int parsed = Integer.parseInt(value);
            if (parsed >= min && parsed <= max) return parsed;
        } catch (NumberFormatException invalid) {
            // Same fallback as an out-of-range value.
        }
        Bandwidthoptimizer.LOGGER.warn("[Config] Expected {}..{} for {}. Using {}.", min, max, key, fallback);
        return fallback;
    }
}
