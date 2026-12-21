package com.PinkCats.bandwidthoptimizer.chat;

import javax.crypto.Cipher;
import javax.crypto.KeyAgreement;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.X509EncodedKeySpec;

/** Directional keys and record counters are confined to a single PLAY handshake. */
final class ChatCipher {
    static final int PROOF_BYTES = 32;
    static final int SIGNATURE_BYTES = 64;
    // JDK X25519 SubjectPublicKeyInfo: 12 bytes of DER headers and 32 bytes of key material.
    static final int SHARE_BYTES = 44;
    static final int TAG_BYTES = 16;
    static final int MAX_RECORD = 30 * 1024;
    private static final byte[] DOMAIN = "bandwidthoptimizer:chat/v2/".getBytes(StandardCharsets.US_ASCII);

    private final byte[] outboundKey;
    private final byte[] inboundKey;
    private long outboundSequence;
    private long inboundSequence;

    ChatCipher(byte[] key, byte[] serverShare, byte[] clientShare, boolean server) throws GeneralSecurityException {
        byte[] toClient = authenticate(key, "clientbound", serverShare, clientShare);
        byte[] toServer = authenticate(key, "serverbound", serverShare, clientShare);
        outboundKey = server ? toClient : toServer;
        inboundKey = server ? toServer : toClient;
    }

    static KeyPair ephemeral() throws GeneralSecurityException {
        return KeyPairGenerator.getInstance("X25519").generateKeyPair();
    }

    static byte[] sign(PrivateKey identity, byte[] share) throws GeneralSecurityException {
        Signature signature = Signature.getInstance("Ed25519");
        signature.initSign(identity);
        signature.update(DOMAIN);
        signature.update(share);
        return signature.sign();
    }

    static void verifyIdentity(PublicKey identity, byte[] share, byte[] proof) throws GeneralSecurityException {
        Signature signature = Signature.getInstance("Ed25519");
        signature.initVerify(identity);
        signature.update(DOMAIN);
        signature.update(share);
        if (!signature.verify(proof)) throw new GeneralSecurityException("BO server identity mismatch");
    }

    static byte[] agree(KeyPair local, byte[] peer) throws GeneralSecurityException {
        PublicKey remote = KeyFactory.getInstance("X25519").generatePublic(new X509EncodedKeySpec(peer));
        KeyAgreement agreement = KeyAgreement.getInstance("X25519");
        agreement.init(local.getPrivate());
        agreement.doPhase(remote, true);
        Mac extract = Mac.getInstance("HmacSHA256");
        extract.init(new SecretKeySpec(DOMAIN, "HmacSHA256"));
        return extract.doFinal(agreement.generateSecret());
    }

    static byte[] authenticate(byte[] key, String label, byte[] serverShare, byte[] clientShare)
            throws GeneralSecurityException {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(key, "HmacSHA256"));
        mac.update(DOMAIN);
        mac.update(label.getBytes(StandardCharsets.US_ASCII));
        mac.update((byte) 0);
        mac.update(serverShare);
        mac.update(clientShare);
        return mac.doFinal(new byte[]{1});
    }

    static void verify(byte[] key, String label, byte[] serverShare, byte[] clientShare, byte[] proof)
            throws GeneralSecurityException {
        if (!MessageDigest.isEqual(authenticate(key, label, serverShare, clientShare), proof)) {
            throw new GeneralSecurityException("Chat key verification failed");
        }
    }

    byte[] seal(byte[] packet) throws GeneralSecurityException {
        if (packet.length == 0 || packet.length > MAX_RECORD - TAG_BYTES - 1) {
            throw new GeneralSecurityException("Chat packet size outside the supported range");
        }
        byte[] result = transform(Cipher.ENCRYPT_MODE, outboundKey, outboundSequence, packet, 0);
        outboundSequence++;
        return result;
    }

    byte[] open(byte[] record) throws GeneralSecurityException {
        if (record.length <= TAG_BYTES + 1 || record.length > MAX_RECORD) {
            throw new GeneralSecurityException("Chat record size outside the supported range");
        }
        byte[] result = transform(Cipher.DECRYPT_MODE, inboundKey, inboundSequence, record, 1);
        inboundSequence++;
        return result;
    }

    private static byte[] transform(int mode, byte[] key, long sequence, byte[] input, int offset)
            throws GeneralSecurityException {
        if (sequence < 0) throw new GeneralSecurityException("Chat sequence exhausted");
        byte[] nonce = ByteBuffer.allocate(12).putInt(0).putLong(sequence).array();
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(mode, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, nonce));
        return cipher.doFinal(input, offset, input.length - offset);
    }
}
