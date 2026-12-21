package com.PinkCats.bandwidthoptimizer.chat;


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

final class ChatKeys {
    private ChatKeys() {}

    static PrivateKey loadServerIdentity(Path config) throws IOException, GeneralSecurityException {
        Path directory = Files.createDirectories(config.resolve("bandwidthoptimizer"));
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
        // Use a non-empty message for consistent identity checks on Java 17 and newer.
        byte[] message = publicKey.getEncoded();
        check.initSign(privateKey);
        check.update(message);
        byte[] signature = check.sign();
        check.initVerify(publicKey);
        check.update(message);
        if (!check.verify(signature)) {
            throw new GeneralSecurityException("BO server-private.key and server-public.key do not match");
        }
        return privateKey;
    }

    static PublicKey loadClientKey(Path config) throws IOException, GeneralSecurityException {
        Path file = config.resolve("bandwidthoptimizer/server-public.key");
        if (Files.notExists(file)) {
            if (Files.exists(config.resolve("bandwidthoptimizer-chat-client.key"))) {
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
