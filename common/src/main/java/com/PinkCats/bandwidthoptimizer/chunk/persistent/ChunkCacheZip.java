package com.PinkCats.bandwidthoptimizer.chunk.persistent;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.Locale;
import java.util.Properties;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

final class ChunkCacheZip {

    private ChunkCacheZip() {}

    static final String BLOBS_ENTRY_DIRECTORY = "blobs/";

    static String hashFromBlobEntry(String blobEntry) {
        if (blobEntry == null
                || !blobEntry.startsWith(BLOBS_ENTRY_DIRECTORY)
                || !blobEntry.endsWith(".bin")) {
            return "";
        }
        return blobEntry.substring(BLOBS_ENTRY_DIRECTORY.length(), blobEntry.length() - ".bin".length());
    }

    static void writeEntry(ZipOutputStream zipOutputStream, String entryName, byte[] entryBytes) throws IOException {
        ZipEntry zipEntry = new ZipEntry(entryName);
        zipOutputStream.putNextEntry(zipEntry);
        zipOutputStream.write(entryBytes);
        zipOutputStream.closeEntry();
    }

    static byte[] encodeIndex(Properties properties) throws IOException {
        try (ByteArrayOutputStream outputStream = new ByteArrayOutputStream()) {
            properties.store(outputStream, "BandwidthOptimizer persistent client chunk cache");
            return outputStream.toByteArray();
        }
    }

    static Set<String> readBlobEntryNames(Path sourcePath) throws IOException {
        if (sourcePath == null || !Files.isRegularFile(sourcePath)) {
            return Set.of();
        }
        Set<String> blobEntries = new HashSet<>();
        try (ZipFile zipFile = new ZipFile(sourcePath.toFile())) {
            Enumeration<? extends ZipEntry> zipEntries = zipFile.entries();
            while (zipEntries.hasMoreElements()) {
                ZipEntry zipEntry = zipEntries.nextElement();
                String entryName = zipEntry.getName();
                if (!zipEntry.isDirectory()
                        && entryName.startsWith(BLOBS_ENTRY_DIRECTORY)
                        && entryName.endsWith(".bin")) {
                    blobEntries.add(entryName);
                }
            }
        }
        return blobEntries;
    }

    static byte[] readBlobEntryBytes(Path sourcePath, String blobEntryName) throws IOException {
        if (sourcePath == null
                || blobEntryName == null
                || blobEntryName.isBlank()
                || !Files.isRegularFile(sourcePath)) {
            return null;
        }
        try (ZipFile zipFile = new ZipFile(sourcePath.toFile())) {
            ZipEntry zipEntry = zipFile.getEntry(blobEntryName);
            if (zipEntry == null || zipEntry.isDirectory()) {
                return null;
            }
            try (InputStream inputStream = zipFile.getInputStream(zipEntry)) {
                return inputStream.readAllBytes();
            }
        }
    }

    static byte[] readEntryBytes(ZipInputStream zipInputStream) throws IOException {
        try (ByteArrayOutputStream outputStream = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            int readBytes;
            while ((readBytes = zipInputStream.read(buffer)) >= 0) {
                outputStream.write(buffer, 0, readBytes);
            }
            return outputStream.toByteArray();
        }
    }

    static String blobEntryName(String hash) {
        return BLOBS_ENTRY_DIRECTORY + hash.toLowerCase(Locale.ROOT) + ".bin";
    }
}
