package com.PinkCats.bandwidthoptimizer.chat;

import com.PinkCats.bandwidthoptimizer.channel.algorithm.batch.ChannelTransportBatchManager;
import com.PinkCats.bandwidthoptimizer.mixin.minecraft.ConnectionAccessor;
import com.PinkCats.bandwidthoptimizer.channel.access.PacketDecoderFlowAccess;
import com.PinkCats.bandwidthoptimizer.channel.access.PacketEncoderFlowAccess;
import com.PinkCats.bandwidthoptimizer.integration.minecraft.ComponentCompat;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.ByteBufUtil;
import io.netty.buffer.Unpooled;
import io.netty.channel.Channel;
import io.netty.channel.ChannelHandlerContext;
import io.netty.handler.codec.EncoderException;
import io.netty.util.AttributeKey;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ClientboundLoginPacket;

import java.io.IOException;
import java.nio.file.Path;
import java.util.function.BooleanSupplier;
import java.net.InetSocketAddress;
import java.security.GeneralSecurityException;
import java.util.Arrays;
import java.util.List;
import java.security.KeyPair;
import java.security.PrivateKey;
import java.security.PublicKey;

public final class ChatEncryption {
    private static final int HELLO = 1;
    private static final int RESPONSE = 2;
    private static final int READY = 3;
    private static final int CHAT = 4;
    private static final int REJECTED = 5;
    private static final AttributeKey<Session> SESSION = AttributeKey.valueOf("bandwidthoptimizer.encrypted_chat");
    private static final Component REQUIRED = ComponentCompat.translatable("disconnect.bandwidthoptimizer.chat_encryption_required");

    private static Path serverIdentityDirectory;
    private static PrivateKey serverIdentity;
    private static volatile PublicKey clientKey;
    private static BooleanSupplier clientEnabled;

    private ChatEncryption() {}

    public static void initClient(Path directory, BooleanSupplier enabled) {
        try {
            clientEnabled = enabled;
            clientKey = ChatKeys.loadClientKey(directory);
        } catch (IOException | GeneralSecurityException e) {
            throw new IllegalStateException("Could not read the BO client chat key", e);
        }
    }

    public static synchronized void startServer(Path directory, boolean enabled, boolean dedicated) {
        serverIdentity = null;
        serverIdentityDirectory = enabled ? directory : null;
        if (dedicated) serverIdentityForRemotePlayer();
    }

    private static synchronized PrivateKey serverIdentityForRemotePlayer() {
        if (serverIdentityDirectory == null) return null;
        try {
            if (serverIdentity == null) {
                serverIdentity = ChatKeys.loadServerIdentity(serverIdentityDirectory);
            }
            return serverIdentity;
        } catch (IOException | GeneralSecurityException e) {
            throw new IllegalStateException("Could not load the BO server chat keys", e);
        }
    }

    public static synchronized void stopServer() {
        serverIdentityDirectory = null;
        serverIdentity = null;
    }

    // The login packet opens PLAY on every loader. Enqueue HELLO after that packet, never before it.
    private static void beginLogin(Channel channel) {
        if (!(channel.remoteAddress() instanceof InetSocketAddress)) return;
        PrivateKey identity = serverIdentityForRemotePlayer();
        if (identity == null) return;
        Session session = new Session();
        channel.attr(SESSION).set(session);
        Connection connection = channel.pipeline().get(Connection.class);
        channel.eventLoop().execute(() -> {
            if (!channel.isActive() || channel.attr(SESSION).get() != session) return;
            try {
                session.ephemeral = ChatCipher.ephemeral();
                session.serverShare = session.ephemeral.getPublic().getEncoded();
                byte[] signature = ChatCipher.sign(identity, session.serverShare);
                send(channel, true, frame(HELLO, session.serverShare, signature));
                channel.eventLoop().schedule(() -> {
                    if (channel.isActive() && channel.attr(SESSION).get() == session && session.cipher == null) {
                        connection.disconnect(REQUIRED);
                    }
                }, 15, java.util.concurrent.TimeUnit.SECONDS);
            } catch (GeneralSecurityException invalid) {
                connection.disconnect(ComponentCompat.translatable("disconnect.bandwidthoptimizer.chat_failed"));
            }
        });
    }

    public static boolean protectOutbound(ChannelHandlerContext context, PacketEncoderFlowAccess encoder, Packet<?> packet,
                                            ByteBuf out, int start) {
        if (packet instanceof ClientboundLoginPacket) {
            beginLogin(context.channel());
            return false;
        }
        if (ChatWire.isCarrier(packet)) {
            ChannelTransportBatchManager.flushOutboundBatchNow(context);
            return true;
        }
        if (!ChatPackets.isChat(packet)) return false;
        boolean server = encoder.bandwidthoptimizer$getPacketFlow() == PacketFlow.CLIENTBOUND;
        Session session = context.channel().attr(SESSION).get();
        if (session == null) return false;

        int length = out.writerIndex() - start;
        if (session.cipher == null || length <= 0 || length > ChatCipher.MAX_RECORD - ChatCipher.TAG_BYTES - 1) {
            out.writerIndex(start);
            throw new EncoderException("BO encrypted chat is unavailable for this packet");
        }
        try {
            byte[] encrypted = session.cipher.seal(ByteBufUtil.getBytes(out, start, length, false));
            ChannelTransportBatchManager.flushOutboundBatchNow(context);
            out.writerIndex(start);
            ChatWire.encode(encoder, out, server, frame(CHAT, encrypted));
            return true;
        } catch (GeneralSecurityException e) {
            out.writerIndex(start);
            throw new EncoderException("BO could not encrypt the chat packet");
        }
    }

    /** Authenticate a record before restoring the original packet to the vanilla listener. */
    public static boolean restoreInbound(ChannelHandlerContext context, PacketDecoderFlowAccess decoder,
                                         List<Object> output, int start) {
        boolean server = decoder.bandwidthoptimizer$getPacketFlow() == PacketFlow.SERVERBOUND;
        Channel channel = context.channel();
        boolean handled = false;
        for (int index = start; index < output.size();) {
            Object packet = output.get(index);
            if (!server && packet instanceof ClientboundLoginPacket && clientKey != null
                    && channel.remoteAddress() instanceof InetSocketAddress) {
                // A new backend may reuse the client socket. A protected client still requires a fresh proof.
                Session next = clientEnabled.getAsBoolean() ? new Session() : null;
                channel.attr(SESSION).set(next);
                if (next != null) {
                    channel.eventLoop().schedule(() -> {
                        if (channel.isActive() && channel.attr(SESSION).get() == next && next.cipher == null) {
                            ChatWire.disconnect(channel.pipeline().get(Connection.class),
                                    ComponentCompat.translatable("disconnect.bandwidthoptimizer.chat_timeout"));
                        }
                    }, 15, java.util.concurrent.TimeUnit.SECONDS);
                }
            }
            boolean carrier = ChatWire.isCarrier(packet);
            if (!carrier && !ChatPackets.isChat(packet)) {
                index++;
                continue;
            }
            Session session = channel.attr(SESSION).get();
            try {
                if (!carrier) {
                    if (session != null) throw new GeneralSecurityException("Unexpected plaintext");
                    index++;
                    continue;
                }
                // Consume the legacy carrier buffer even when the client has no key.
                byte[] record = ChatWire.record(packet);
                if (session == null) throw new GeneralSecurityException("Missing chat key");
                Packet<?> restored = receive(channel, decoder, server, session, record);
                handled = true;
                if (restored == null) {
                    output.remove(index);
                } else {
                    output.set(index++, restored);
                }
            } catch (GeneralSecurityException | RuntimeException invalid) {
                // MessageToMessageDecoder may forward its output even when decode throws.
                output.subList(start, output.size()).clear();
                Connection connection = channel.pipeline().get(Connection.class);
                Component reason = session == null ? REQUIRED : ComponentCompat.translatable("disconnect.bandwidthoptimizer.chat_failed");
                if (server && connection.getPacketListener() instanceof net.minecraft.server.network.ServerGamePacketListenerImpl listener) {
                    if (session != null) send(channel, true, new byte[]{REJECTED});
                    listener.disconnect(reason);
                } else if (!server) {
                    ChatWire.disconnect(connection, reason);
                } else {
                    connection.disconnect(reason);
                }
                return true;
            }
        }
        return handled;
    }

    private static Packet<?> receive(Channel channel, PacketDecoderFlowAccess decoder, boolean server, Session session,
                                     byte[] record) throws GeneralSecurityException {
        if (record.length == 0) throw new GeneralSecurityException("Empty chat record");
        switch (record[0]) {
            case REJECTED -> throw new GeneralSecurityException("Chat authentication rejected");
            case HELLO -> {
                if (server || session.serverShare != null
                        || record.length != 1 + ChatCipher.SHARE_BYTES + ChatCipher.SIGNATURE_BYTES) {
                    throw new GeneralSecurityException("Unexpected chat hello");
                }
                session.serverShare = Arrays.copyOfRange(record, 1, 1 + ChatCipher.SHARE_BYTES);
                ChatCipher.verifyIdentity(clientKey, session.serverShare,
                        Arrays.copyOfRange(record, 1 + ChatCipher.SHARE_BYTES, record.length));
                KeyPair local = ChatCipher.ephemeral();
                session.clientShare = local.getPublic().getEncoded();
                session.key = ChatCipher.agree(local, session.serverShare);
                byte[] proof = ChatCipher.authenticate(session.key, "client-proof", session.serverShare, session.clientShare);
                send(channel, false, frame(RESPONSE, session.clientShare, proof));
            }
            case RESPONSE -> {
                if (!server || session.ephemeral == null || session.cipher != null
                        || record.length != 1 + ChatCipher.SHARE_BYTES + ChatCipher.PROOF_BYTES) {
                    throw new GeneralSecurityException("Unexpected chat response");
                }
                session.clientShare = Arrays.copyOfRange(record, 1, 1 + ChatCipher.SHARE_BYTES);
                session.key = ChatCipher.agree(session.ephemeral, session.clientShare);
                session.ephemeral = null;
                session.authenticate("client-proof", Arrays.copyOfRange(record, 1 + ChatCipher.SHARE_BYTES, record.length));
                byte[] proof = ChatCipher.authenticate(session.key, "server-proof", session.serverShare, session.clientShare);
                session.activate(true);
                send(channel, true, frame(READY, proof));
            }
            case READY -> {
                if (server || session.clientShare == null || session.cipher != null
                        || record.length != 1 + ChatCipher.PROOF_BYTES) {
                    throw new GeneralSecurityException("Unexpected chat confirmation");
                }
                session.authenticate("server-proof", Arrays.copyOfRange(record, 1, record.length));
                session.activate(false);
            }
            case CHAT -> {
                if (session.cipher == null) throw new GeneralSecurityException("Chat is awaiting authentication");
                ByteBuf decoded = Unpooled.wrappedBuffer(session.cipher.open(record));
                try {
                    Packet<?> packet = ChatWire.decode(decoder, decoded);
                    if (!ChatPackets.isChat(packet) || decoded.isReadable()) {
                        throw new GeneralSecurityException("Invalid original chat packet");
                    }
                    return packet;
                } finally {
                    decoded.release();
                }
            }
            default -> throw new GeneralSecurityException("Unknown chat record");
        }
        return null;
    }

    public static boolean awaitingServerProof(Channel channel) {
        Session session = channel.attr(SESSION).get();
        return session != null && session.clientShare != null && session.cipher == null;
    }

    public static boolean awaitingAuthentication(Connection connection) {
        Channel channel = ((ConnectionAccessor) connection).bandwidthoptimizer$getChannel();
        Session session = channel.attr(SESSION).get();
        return session != null && session.cipher == null;
    }

    static boolean authenticated(Connection connection) {
        Channel channel = ((ConnectionAccessor) connection).bandwidthoptimizer$getChannel();
        Session session = channel.attr(SESSION).get();
        return session != null && session.cipher != null;
    }

    public static Component status(Connection connection) {
        String state = "unencrypted";
        if (connection != null) {
            if (authenticated(connection)) state = "encrypted";
            else if (awaitingAuthentication(connection)) state = "authenticating";
        }
        return ComponentCompat.translatable("chat.bandwidthoptimizer." + state);
    }

    private static void send(Channel channel, boolean server, byte[] bytes) {
        channel.writeAndFlush(ChatWire.carrier(server, bytes)).addListener(future -> {
            if (!future.isSuccess()) channel.close();
        });
    }

    private static byte[] frame(int kind, byte[] body) {
        byte[] record = new byte[1 + body.length];
        record[0] = (byte) kind;
        System.arraycopy(body, 0, record, 1, body.length);
        return record;
    }

    private static byte[] frame(int kind, byte[] share, byte[] proof) {
        byte[] record = Arrays.copyOf(frame(kind, share), 1 + share.length + proof.length);
        System.arraycopy(proof, 0, record, 1 + share.length, proof.length);
        return record;
    }

    private static final class Session {
        private KeyPair ephemeral;
        private byte[] key;
        private byte[] serverShare;
        private volatile byte[] clientShare;
        private volatile ChatCipher cipher;

        private void authenticate(String label, byte[] proof) throws GeneralSecurityException {
            ChatCipher.verify(key, label, serverShare, clientShare, proof);
        }

        private void activate(boolean server) throws GeneralSecurityException {
            cipher = new ChatCipher(key, serverShare, clientShare, server);
            key = null;
        }
    }
}
