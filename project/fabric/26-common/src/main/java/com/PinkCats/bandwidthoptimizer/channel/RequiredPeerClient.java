package com.PinkCats.bandwidthoptimizer.channel;

import com.PinkCats.bandwidthoptimizer.Bandwidthoptimizer;
import net.fabricmc.fabric.api.client.networking.v1.ClientConfigurationConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientConfigurationNetworking;
import net.minecraft.network.chat.Component;

public final class RequiredPeerClient {
    private RequiredPeerClient() {}

    public static void register() {
        ClientConfigurationNetworking.registerGlobalReceiver(RequiredPeerPayload.TYPE, (payload, context) -> {
            String version = Bandwidthoptimizer.networkProtocolVersion();
            if (!RequiredPeerHandshake.matches(version, payload.version())) {
                context.responseSender().disconnect(Component.literal(RequiredPeerHandshake.FAILURE));
                return;
            }
            ((RequiredPeerReceipt) context.packetListener()).bandwidthoptimizer$acceptPeer();
            context.responseSender().sendPacket(new RequiredPeerPayload(version));
        });
    }
}
