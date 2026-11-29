package com.PinkCats.bandwidthoptimizer.integration.minecraft;

import com.PinkCats.bandwidthoptimizer.BandwidthOptimizerLifecycle;
import com.pinkcats.torque.layer.TorqueLayer;
import net.minecraft.resources.ResourceLocation;

public final class ForgeTransportPlatform {
    private ForgeTransportPlatform() {}

    public static void registerLifecycle() {
        BandwidthOptimizerLifecycle.register(TorqueLayer.platform());
    }

    public static void registerAcceptedPayload(ResourceLocation id, String protocolVersion) {
        TorqueLayer.platform().network().registerAcceptedPayloadChannel(
                com.pinkcats.torque.layer.net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(
                        id.getNamespace(), id.getPath()),
                protocolVersion);
    }
}
