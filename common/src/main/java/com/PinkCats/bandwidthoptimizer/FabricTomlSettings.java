package com.PinkCats.bandwidthoptimizer;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.LinkOption;
import java.nio.file.StandardCopyOption;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.HashMap;
import java.util.Map;

/** The scalar subset emitted in BO's Fabric configuration files. Proxy lists have a separate registry. */
public final class FabricTomlSettings {
    private static final int MAX_BYTES = 256 * 1024;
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
            String source = readSource(file);
            FabricTomlSettings settings = parse(source);
            try {
                updateFile(file, source, complete(source, defaults));
            } catch (IOException failure) {
                Bandwidthoptimizer.LOGGER.warn("[Config] Could not update {}. Keeping existing settings.", file, failure);
            }
            return settings;
        } catch (IOException failure) {
            Bandwidthoptimizer.LOGGER.warn("[Config] Could not load {}. Using defaults.", file, failure);
            return new FabricTomlSettings(Map.of());
        }
    }

    static FabricTomlSettings read(Path file) throws IOException {
        return parse(readSource(file));
    }

    private static String readSource(Path file) throws IOException {
        if (Files.size(file) > MAX_BYTES) {
            throw new IOException("BO configuration exceeds 256 KiB");
        }
        return Files.readString(file);
    }

    private static FabricTomlSettings parse(String source) {
        Map<String, String> values = new HashMap<>();
        String section = "";
        for (String line : source.lines().toList()) {
            String entry = entryText(line);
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

    private static String entryText(String line) {
        int comment = line.indexOf('#');
        return (comment < 0 ? line : line.substring(0, comment)).trim();
    }

    private static void updateFile(Path file, String source, String updated) throws IOException {
        if (source.equals(updated) || updated.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES
                || !Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS) || !Files.isWritable(file)) {
            return;
        }
        Path temporary = Files.createTempFile(file.toAbsolutePath().getParent(), file.getFileName().toString(), ".tmp");
        try {
            Files.writeString(temporary, updated);
            if (source.equals(readSource(file))) {
                Files.move(temporary, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    // Only insert lines. Never serialize a parsed value back over a user's spelling or inline comment.
    private static String complete(String source, String defaults) {
        String newline = source.contains("\r\n") ? "\r\n" : "\n";
        if (source.isEmpty()) return defaults;
        String withoutNewlines = source.replace(newline, "");
        if (withoutNewlines.indexOf('\r') >= 0 || withoutNewlines.indexOf('\n') >= 0) {
            return source;
        }
        String[] lines = source.split("\r?\n", -1);
        Map<String, Integer> positions = new HashMap<>();
        String section = "";
        boolean inList = false;
        for (int i = 0; i < lines.length; i++) {
            String entry = entryText(lines[i]);
            if (entry.isEmpty()) continue;
            if (inList) {
                if (entry.startsWith("[") || entry.contains("=")) return source;
                inList = !entry.endsWith("]");
                continue;
            }
            if (entry.matches("\\[\\s*[\\w-]+\\s*]")) {
                section = entry.substring(1, entry.length() - 1).trim();
                if (positions.put(section, i) != null) return source;
                continue;
            }
            int equals = entry.indexOf('=');
            if (equals <= 0) return source;
            String key = entry.substring(0, equals).trim();
            String value = entry.substring(equals + 1).trim();
            if (!key.matches("[\\w-]+") || value.isEmpty() || value.contains("\"\"\"") || value.contains("'''")) {
                return source;
            }
            if (positions.put(section + "." + key, i) != null) return source;
            inList = value.startsWith("[") && !value.endsWith("]");
        }
        if (inList) return source;

        StringBuilder missing = new StringBuilder();
        String comment = "";
        section = "";
        for (String line : defaults.lines().toList()) {
            if (line.isBlank()) continue;
            if (line.startsWith("#")) {
                comment = line;
                continue;
            }
            if (line.startsWith("[")) {
                if (!comment.isEmpty() && !source.contains(comment)) {
                    lines[0] = comment + newline + lines[0];
                }
                section = line.substring(1, line.length() - 1);
                if (!positions.containsKey(section)) missing.append(newline).append(line).append(newline);
            } else {
                String key = line.substring(0, line.indexOf('=')).trim();
                Integer index = positions.get(section + "." + key);
                Integer header = positions.get(section);
                String help = comment.isEmpty() ? "" : comment + newline;
                if (index != null) {
                    if (index == 0 || !lines[index - 1].trim().equals(comment)) {
                        lines[index] = help + lines[index];
                    }
                } else if (header != null) {
                    lines[header] += newline + help + line;
                } else {
                    missing.append(help).append(line).append(newline);
                }
            }
            comment = "";
        }
        return String.join(newline, lines) + missing;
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
