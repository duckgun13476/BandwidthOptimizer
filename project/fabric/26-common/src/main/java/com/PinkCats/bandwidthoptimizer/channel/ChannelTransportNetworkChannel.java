package com.PinkCats.bandwidthoptimizer.channel;

import com.PinkCats.bandwidthoptimizer.Bandwidthoptimizer;
import com.PinkCats.bandwidthoptimizer.chat.EncryptedChatPayload;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.resources.Identifier;

public final class ChannelTransportNetworkChannel {

    public static final Identifier CHAT_ID = Identifier.fromNamespaceAndPath(Bandwidthoptimizer.MODID, "encrypted_chat_v2");
    public static final Identifier TRANSPORT_PAYLOAD_ID =
            Identifier.fromNamespaceAndPath(Bandwidthoptimizer.MODID, Bandwidthoptimizer.versionedNetworkPath("transport"));
    private static final String PROTOCOL_VERSION = Bandwidthoptimizer.networkProtocolVersion();

    private static boolean registered;

    private ChannelTransportNetworkChannel() {}

    public static synchronized void register() {
        if (registered) {
            return;
        }

        registered = true;
        com.PinkCats.bandwidthoptimizer.networkprobe.NetworkProbePackets.register();
        RequiredPeerServer.register();
        PayloadTypeRegistry.clientboundPlay().register(EncryptedChatPayload.TYPE, EncryptedChatPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(ChannelTransportBytePayload.TYPE, ChannelTransportBytePayload.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(EncryptedChatPayload.TYPE, EncryptedChatPayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(ChannelTransportBytePayload.TYPE, ChannelTransportBytePayload.STREAM_CODEC);
        Bandwidthoptimizer.LOGGER.info(
                "[Transport] Registered Fabric network channel {} version={}",
                TRANSPORT_PAYLOAD_ID,
                PROTOCOL_VERSION
        );
    }

    public static void registerServerReceiver() {
        ServerPlayNetworking.registerGlobalReceiver(com.PinkCats.bandwidthoptimizer.networkprobe.NetworkProbeBytePayload.TYPE, (payload, context) -> {});
        ServerPlayNetworking.registerGlobalReceiver(ChannelTransportBytePayload.TYPE, (payload, context) -> {
            // Transport carriers are consumed by the Netty decode hook before play dispatch.
        });
    }
}
