package com.PinkCats.bandwidthoptimizer.channel.algorithm.zstd;

import java.io.File;
import java.io.IOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Path;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class AndroidZstd {
    private static final Pattern APP_DIRECTORY = Pattern.compile(
            "^(/data/(?:data|user(?:_de)?/[0-9]+)/[a-zA-Z0-9_]+(?:\\.[a-zA-Z0-9_]+)*)(?:/|$)");
    private static final String ARCHIVE = "zstd-jni-1.5.7-7.aar";
    private static final String RESOURCE = "META-INF/bandwidthoptimizer/libs/" + ARCHIVE;
    private static final String LIBRARY = "libzstd-jni-1.5.7-7.so";

    private AndroidZstd() {}

    // FCL runs HotSpot and reports Linux. The game directory can be on non-executable shared storage.
    static Path driverDirectory() {
        if (!"Linux".equalsIgnoreCase(System.getProperty("os.name"))) return null;
        for (String key : new String[]{"java.home", "java.io.tmpdir", "java.library.path"}) {
            for (String path : System.getProperty(key, "").split(File.pathSeparator)) {
                Path directory = privateDirectory(path);
                if (directory != null) return directory;
            }
        }
        return null;
    }

    static Path privateDirectory(String path) {
        Matcher match = APP_DIRECTORY.matcher(path);
        return match.find() ? Path.of(match.group(1), "cache", "bandwidthoptimizer-native", "drive") : null;
    }

    private static String abi(String architecture) throws IOException {
        return switch (architecture.toLowerCase(Locale.ROOT)) {
            case "arm64", "aarch64", "arm64-v8a" -> "arm64-v8a";
            case "arm", "armv7", "armv7l", "armeabi-v7a" -> "armeabi-v7a";
            case "amd64", "x86_64" -> "x86_64";
            case "x86", "i386", "i486", "i586", "i686" -> "x86";
            default -> throw new IOException("Unsupported Android architecture: " + architecture);
        };
    }

    static URLClassLoader loader(Path jar, String architecture) throws IOException {
        String nativeResource = "jni/" + abi(architecture) + "/" + LIBRARY;
        Path archive = EmbeddedZstdJarStore.install(
                RESOURCE, jar.resolveSibling(ARCHIVE), false,
                1_143_501L, "6269FD03F9819D356D067A7F43FA6091058948E855676A2CFEF173585187FF59");
        // Native.load(File) asks for a Linux .so. Supply the matching Bionic binary to BO's loader only.
        return new URLClassLoader(new URL[]{jar.toUri().toURL(), archive.toUri().toURL()},
                ClassLoader.getPlatformClassLoader()) {
            @Override
            public URL findResource(String name) {
                return super.findResource(name.endsWith("/" + LIBRARY) ? nativeResource : name);
            }
        };
    }
}
