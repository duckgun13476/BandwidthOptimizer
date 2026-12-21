package com.PinkCats.bandwidthoptimizer.chat;

import com.PinkCats.bandwidthoptimizer.channel.algorithm.batch.ChannelTransportBatchManager;
import com.PinkCats.bandwidthoptimizer.mixin.minecraft.ConnectionAccessor;
import com.PinkCats.bandwidthoptimizer.mixin.minecraft.ServerGamePacketListenerImplAccessor;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.ByteBufUtil;
import io.netty.buffer.Unpooled;
import io.netty.channel.Channel;
import io.netty.channel.ChannelHandlerContext;
import io.netty.handler.codec.EncoderException;
import io.netty.util.AttributeKey;
import net.minecraft.network.Connection;
import net.minecraft.network.ConnectionProtocol;
import net.minecraft.network.PacketListener;
import net.minecraft.network.ProtocolInfo;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.network.protocol.game.ClientboundLoginPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerChatPacket;
import net.minecraft.network.protocol.game.ServerboundChatPacket;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStartingEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

import java.io.IOException;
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
    private static final Component REQUIRED = Component.translatable("disconnect.bandwidthoptimizer.chat_encryption_required");

    private static volatile PrivateKey serverIdentity;
    private static PublicKey clientKey;

    private ChatEncryption() {}

    public static void register(IEventBus modBus, ModContainer container) {
        container.registerConfig(ModConfig.Type.COMMON, ChatEncryptionConfig.SPEC, "bandwidthoptimizer-chat.toml");
        modBus.addListener((RegisterPayloadHandlersEvent event) -> event.registrar("1").optional()
                .playBidirectional(EncryptedChatPayload.TYPE, EncryptedChatPayload.CODEC, (payload, context) -> {}));
        NeoForge.EVENT_BUS.addListener(ChatEncryption::serverStarting);
        NeoForge.EVENT_BUS.addListener(ChatEncryption::serverStopped);
        NeoForge.EVENT_BUS.addListener(ChatEncryption::playerLoggedIn);
        if (FMLEnvironment.dist == Dist.CLIENT) {
            try {
                clientKey = ChatEncryptionConfig.loadClientKey();
            } catch (IOException | GeneralSecurityException e) {
                throw new IllegalStateException("Could not read the BO client chat key", e);
            }
        }
    }

    private static void serverStarting(ServerStartingEvent event) {
        try {
            serverIdentity = ChatEncryptionConfig.loadServerIdentity();
        } catch (IOException | GeneralSecurityException e) {
            throw new IllegalStateException("Could not load the BO server chat keys", e);
        }
    }

    private static void serverStopped(ServerStoppedEvent event) {
        serverIdentity = null;
    }

    /** Set the server policy before the player's first PLAY packet is queued. */
    public static void requireForPlayer(Connection connection) {
        if (serverIdentity == null) return;
        Channel channel = ((ConnectionAccessor) connection).bandwidthoptimizer$getChannel();
        if (channel.remoteAddress() instanceof InetSocketAddress) {
            channel.attr(SESSION).set(new Session());
        }
    }

    private static void playerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || serverIdentity == null) return;
        Connection connection = ((ServerGamePacketListenerImplAccessor) player.connection).bandwidthoptimizer$getConnection();
        Channel channel = ((ConnectionAccessor) connection).bandwidthoptimizer$getChannel();
        Session session = channel.attr(SESSION).get();
        if (session == null) return;
        if (!NetworkRegistry.hasChannel(player.connection, EncryptedChatPayload.TYPE.id())) {
            player.connection.disconnect(REQUIRED);
            return;
        }
        channel.eventLoop().execute(() -> {
            if (!channel.isActive()) return;
            try {
                session.ephemeral = ChatCipher.ephemeral();
                session.serverShare = session.ephemeral.getPublic().getEncoded();
                byte[] signature = ChatCipher.sign(serverIdentity, session.serverShare);
                send(channel, true, frame(HELLO, session.serverShare, signature));
                channel.eventLoop().schedule(() -> {
                    if (channel.isActive() && channel.attr(SESSION).get() == session && session.cipher == null) {
                        connection.disconnect(REQUIRED);
                    }
                }, 15, java.util.concurrent.TimeUnit.SECONDS);
            } catch (GeneralSecurityException invalid) {
                connection.disconnect(Component.translatable("disconnect.bandwidthoptimizer.chat_failed"));
            }
        });
    }

    public static boolean protectOutbound(ChannelHandlerContext context, ProtocolInfo<?> protocol, Packet<?> packet,
                                            ByteBuf out, int start) {
        if (protocol.id() != ConnectionProtocol.PLAY) return false;
        if (payload(packet) != null) {
            ChannelTransportBatchManager.flushOutboundBatchNow(context);
            return true;
        }
        if (!isChat(packet)) return false;
        boolean server = protocol.flow() == PacketFlow.CLIENTBOUND;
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
            encode(protocol, out, carrier(server, frame(CHAT, encrypted)));
            return true;
        } catch (GeneralSecurityException e) {
            out.writerIndex(start);
            throw new EncoderException("BO could not encrypt the chat packet");
        }
    }

    /** Authenticate a record before restoring the original packet to the vanilla listener. */
    public static boolean restoreInbound(ChannelHandlerContext context, ProtocolInfo<?> protocol,
                                         List<Object> output, int start) {
        if (protocol.id() != ConnectionProtocol.PLAY) return false;
        boolean server = protocol.flow() == PacketFlow.SERVERBOUND;
        Channel channel = context.channel();
        boolean handled = false;
        for (int index = start; index < output.size();) {
            Object packet = output.get(index);
            if (!server && packet instanceof ClientboundLoginPacket && clientKey != null) {
                // A new backend may reuse the client socket. A protected client still requires a fresh proof.
                Session next = ChatEncryptionConfig.CLIENT_ENABLED.get() ? new Session() : null;
                channel.attr(SESSION).set(next);
                if (next != null) {
                    channel.eventLoop().schedule(() -> {
                        if (channel.isActive() && channel.attr(SESSION).get() == next && next.cipher == null) {
                            ChatEncryptionFeedback.disconnect(channel.pipeline().get(Connection.class),
                                    Component.translatable("disconnect.bandwidthoptimizer.chat_timeout"));
                        }
                    }, 15, java.util.concurrent.TimeUnit.SECONDS);
                }
            }
            EncryptedChatPayload payload = payload(packet);
            if (payload == null && !isChat(packet)) {
                index++;
                continue;
            }
            Session session = channel.attr(SESSION).get();
            try {
                if (payload == null) {
                    if (session != null) throw new GeneralSecurityException("Unexpected plaintext");
                    index++;
                    continue;
                }
                if (session == null) throw new GeneralSecurityException("Missing chat key");
                Packet<?> restored = receive(channel, protocol, server, session, payload.record());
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
                Component reason = session == null ? REQUIRED : Component.translatable("disconnect.bandwidthoptimizer.chat_failed");
                if (server && connection.getPacketListener() instanceof net.minecraft.server.network.ServerGamePacketListenerImpl listener) {
                    if (session != null) send(channel, true, new byte[]{REJECTED});
                    listener.disconnect(reason);
                } else if (!server) {
                    ChatEncryptionFeedback.disconnect(connection, reason);
                } else {
                    connection.disconnect(reason);
                }
                return true;
            }
        }
        return handled;
    }

    private static Packet<?> receive(Channel channel, ProtocolInfo<?> protocol, boolean server, Session session,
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
                    Packet<?> packet = protocol.codec().decode(decoded);
                    if (!isChat(packet) || decoded.isReadable()) {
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

    static boolean awaitingAuthentication(Connection connection) {
        Channel channel = ((ConnectionAccessor) connection).bandwidthoptimizer$getChannel();
        Session session = channel.attr(SESSION).get();
        return session != null && session.cipher == null;
    }

    static boolean authenticated(Connection connection) {
        Channel channel = ((ConnectionAccessor) connection).bandwidthoptimizer$getChannel();
        Session session = channel.attr(SESSION).get();
        return session != null && session.cipher != null;
    }

    private static boolean isChat(Object packet) {
        return packet instanceof ServerboundChatPacket || packet instanceof ClientboundPlayerChatPacket;
    }

    private static EncryptedChatPayload payload(Object packet) {
        if (packet instanceof ClientboundCustomPayloadPacket p && p.payload() instanceof EncryptedChatPayload encrypted) {
            return encrypted;
        }
        if (packet instanceof ServerboundCustomPayloadPacket p && p.payload() instanceof EncryptedChatPayload encrypted) {
            return encrypted;
        }
        return null;
    }

    private static void send(Channel channel, boolean server, byte[] bytes) {
        channel.writeAndFlush(carrier(server, bytes)).addListener(future -> {
            if (!future.isSuccess()) channel.close();
        });
    }

    private static Packet<?> carrier(boolean server, byte[] record) {
        EncryptedChatPayload payload = new EncryptedChatPayload(record);
        return server ? new ClientboundCustomPayloadPacket(payload) : new ServerboundCustomPayloadPacket(payload);
    }

    @SuppressWarnings("unchecked")
    private static <T extends PacketListener> void encode(ProtocolInfo<T> protocol, ByteBuf out, Packet<?> packet) {
        protocol.codec().encode(out, (Packet<? super T>) packet);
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
