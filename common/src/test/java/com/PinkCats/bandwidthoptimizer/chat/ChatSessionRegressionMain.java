package com.PinkCats.bandwidthoptimizer.chat;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.GeneralSecurityException;
import java.security.KeyPairGenerator;
import java.util.Arrays;

/** Exercise the same session primitives on every loader without starting a game. */
public final class ChatSessionRegressionMain {
    private ChatSessionRegressionMain() {}

    public static void main(String[] args) throws Exception {
        verifyStoredIdentity();
        var identities = KeyPairGenerator.getInstance("Ed25519");
        var identity = identities.generateKeyPair();
        var server = ChatCipher.ephemeral();
        var client = ChatCipher.ephemeral();
        byte[] hello = server.getPublic().getEncoded();
        byte[] response = client.getPublic().getEncoded();
        byte[] signature = ChatCipher.sign(identity.getPrivate(), hello);
        ChatCipher.verifyIdentity(identity.getPublic(), hello, signature);
        try {
            ChatCipher.verifyIdentity(identities.generateKeyPair().getPublic(), hello, signature);
            throw new AssertionError("Untrusted server accepted");
        } catch (GeneralSecurityException expected) {
            // The client requires the configured identity.
        }
        var fromServer = new ChatCipher(ChatCipher.agree(server, response), hello, response, true);
        var fromClient = new ChatCipher(ChatCipher.agree(client, hello), hello, response, false);
        for (int i = 0; i < 3; i++) {
            checkMessage(fromClient, fromServer, "client " + i);
            checkMessage(fromServer, fromClient, "server " + i);
        }
        System.out.println("PASS chat server identity and bidirectional records");
    }

    private static void verifyStoredIdentity() throws Exception {
        var config = Files.createTempDirectory("bo-chat-identity-");
        var directory = config.resolve("bandwidthoptimizer");
        var published = directory.resolve("server-public.key");
        var secret = directory.resolve("server-private.key");
        try {
            var key = ChatKeys.loadServerIdentity(config);
            var encoded = key.getEncoded();
            if (!Arrays.equals(encoded, ChatKeys.loadServerIdentity(config).getEncoded())) {
                throw new AssertionError("Server identity changed on reload");
            }
            var other = KeyPairGenerator.getInstance("Ed25519").generateKeyPair().getPublic().getEncoded();
            Files.write(published, other);
            try {
                ChatKeys.loadServerIdentity(config);
                throw new AssertionError("Mismatched public key accepted");
            } catch (GeneralSecurityException expected) {
                if (!Arrays.equals(encoded, Files.readAllBytes(secret)) || !Arrays.equals(other, Files.readAllBytes(published))) {
                    throw new AssertionError("Mismatched key files were replaced");
                }
            }
        } finally {
            Files.deleteIfExists(published);
            Files.deleteIfExists(secret);
            Files.deleteIfExists(directory);
            Files.deleteIfExists(config);
        }
    }

    private static void checkMessage(ChatCipher sender, ChatCipher receiver, String text) throws GeneralSecurityException {
        byte[] original = text.getBytes(StandardCharsets.UTF_8);
        byte[] encrypted = sender.seal(original);
        byte[] record = new byte[encrypted.length + 1];
        record[0] = 4;
        System.arraycopy(encrypted, 0, record, 1, encrypted.length);
        if (!Arrays.equals(original, receiver.open(record))) throw new AssertionError("Chat round trip failed");
    }
}
