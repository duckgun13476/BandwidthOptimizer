package com.PinkCats.bandwidthoptimizer.channel.access;

import net.minecraft.network.protocol.PacketFlow;

public interface PacketEncoderFlowAccess {

    PacketFlow bandwidthoptimizer$getPacketFlow();

    default boolean bandwidthoptimizer$canEncodePlayPayload() {
        return true;
    }
}
