package com.PinkCats.bandwidthoptimizer.channel;

import com.PinkCats.bandwidthoptimizer.Bandwidthoptimizer;
import com.PinkCats.bandwidthoptimizer.integration.minecraft.ForgeTransportPlatform;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;

public final class ChannelTransportNetworkChannel {

    public static final ResourceLocation TRANSPORT_PAYLOAD_ID =
            ResourceLocation.fromNamespaceAndPath(Bandwidthoptimizer.MODID, Bandwidthoptimizer.versionedNetworkPath("transport"));
    private static final ResourceLocation VERSION_GATE_CHANNEL_ID =
            ResourceLocation.fromNamespaceAndPath(Bandwidthoptimizer.MODID, Bandwidthoptimizer.versionedNetworkPath("transport_gate"));
    private static final String PROTOCOL_VERSION = Bandwidthoptimizer.networkProtocolVersion();

    private static boolean registered;
    private static SimpleChannel versionGateChannel;

    private ChannelTransportNetworkChannel() {}

    public static synchronized void register() {
        if (registered) {
            return;
        }

        registered = true;
        com.PinkCats.bandwidthoptimizer.networkprobe.NetworkProbePackets.register();
        versionGateChannel = NetworkRegistry.newSimpleChannel(
                VERSION_GATE_CHANNEL_ID,
                () -> PROTOCOL_VERSION,
                PROTOCOL_VERSION::equals,
                PROTOCOL_VERSION::equals
        );
        ForgeTransportPlatform.registerAcceptedPayload(TRANSPORT_PAYLOAD_ID, PROTOCOL_VERSION);
        Bandwidthoptimizer.LOGGER.info(
                "[Transport] Registered Forge network channel {} gate={} version={}",
                TRANSPORT_PAYLOAD_ID,
                VERSION_GATE_CHANNEL_ID,
                PROTOCOL_VERSION
        );
    }
}
