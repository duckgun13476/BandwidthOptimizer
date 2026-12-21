package com.PinkCats.bandwidthoptimizer.channel;

import com.PinkCats.bandwidthoptimizer.Bandwidthoptimizer;
import com.PinkCats.bandwidthoptimizer.chat.EncryptedChatPayload;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.resources.ResourceLocation;

public final class ChannelTransportNetworkChannel {

    public static final ResourceLocation CHAT_ID = ResourceLocation.fromNamespaceAndPath(Bandwidthoptimizer.MODID, "encrypted_chat_v2");
    public static final ResourceLocation TRANSPORT_PAYLOAD_ID =
            ResourceLocation.fromNamespaceAndPath(Bandwidthoptimizer.MODID, Bandwidthoptimizer.versionedNetworkPath("transport"));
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
        PayloadTypeRegistry.playS2C().register(EncryptedChatPayload.TYPE, EncryptedChatPayload.CODEC);
        PayloadTypeRegistry.playS2C().register(ChannelTransportBytePayload.TYPE, ChannelTransportBytePayload.STREAM_CODEC);
        PayloadTypeRegistry.playC2S().register(EncryptedChatPayload.TYPE, EncryptedChatPayload.CODEC);
        PayloadTypeRegistry.playC2S().register(ChannelTransportBytePayload.TYPE, ChannelTransportBytePayload.STREAM_CODEC);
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
