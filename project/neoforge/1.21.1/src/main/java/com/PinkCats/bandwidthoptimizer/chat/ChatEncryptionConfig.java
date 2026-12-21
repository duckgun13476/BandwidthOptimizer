package com.PinkCats.bandwidthoptimizer.chat;

import com.electronwill.nightconfig.core.Config;
import com.electronwill.nightconfig.toml.TomlParser;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.common.ModConfigSpec;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;

final class ChatEncryptionConfig {
    static ModConfigSpec.BooleanValue clientEnabled;
    private static ModConfigSpec.BooleanValue enabled;

    static void define(ModConfigSpec.Builder builder) {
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

    private static Path directory() {
        return FMLPaths.CONFIGDIR.get().resolve("bandwidthoptimizer");
    }

    static PrivateKey loadServerIdentity() throws IOException, GeneralSecurityException {
        if (!enabled.get()) return null;
        Path directory = Files.createDirectories(directory());
        Path secret = directory.resolve("server-private.key");
        Path published = directory.resolve("server-public.key");
        if (Files.notExists(secret) && Files.notExists(published)) {
            KeyPair identity = KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
            Files.write(secret, identity.getPrivate().getEncoded(), StandardOpenOption.CREATE_NEW);
            Files.write(published, identity.getPublic().getEncoded(), StandardOpenOption.CREATE_NEW);
        }
        // Never silently replace an incomplete or mismatched identity.
        PrivateKey privateKey = KeyFactory.getInstance("Ed25519")
                .generatePrivate(new PKCS8EncodedKeySpec(readBounded(secret)));
        PublicKey publicKey = readPublicKey(published);
        Signature check = Signature.getInstance("Ed25519");
        check.initSign(privateKey);
        byte[] signature = check.sign();
        check.initVerify(publicKey);
        if (!check.verify(signature)) {
            throw new GeneralSecurityException("BO server-private.key and server-public.key do not match");
        }
        return privateKey;
    }

    static PublicKey loadClientKey() throws IOException, GeneralSecurityException {
        Path file = directory().resolve("server-public.key");
        if (Files.notExists(file)) {
            if (Files.exists(FMLPaths.CONFIGDIR.get().resolve("bandwidthoptimizer-chat-client.key"))) {
                throw new IOException("Replace the old BO personal chat key with config/bandwidthoptimizer/server-public.key");
            }
            return null;
        }
        return readPublicKey(file);
    }

    private static PublicKey readPublicKey(Path file) throws IOException, GeneralSecurityException {
        return KeyFactory.getInstance("Ed25519").generatePublic(new X509EncodedKeySpec(readBounded(file)));
    }

    private static byte[] readBounded(Path file) throws IOException {
        if (Files.size(file) > 256) throw new IOException("BO identity file too large: " + file);
        return Files.readAllBytes(file);
    }
}
