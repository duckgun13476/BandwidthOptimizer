package com.PinkCats.bandwidthoptimizer.channel;

import com.PinkCats.bandwidthoptimizer.channel.algorithm.batch.ChannelTransportBatchManager;
import com.PinkCats.bandwidthoptimizer.chunk.integration.transport.ChunkTransportControlFrameSender;
import io.netty.channel.Channel;
import io.netty.channel.ChannelHandlerContext;
import net.minecraft.network.protocol.game.ClientboundStartConfigurationPacket;
import net.minecraft.network.protocol.game.ServerboundConfigurationAcknowledgedPacket;

/** Ends the old PLAY transport when Minecraft acknowledges a return to CONFIGURATION. */
public final class PlayReconfigurationTransportBoundary {
    private static final String REASON = "play_reconfiguration_acknowledged";

    private PlayReconfigurationTransportBoundary() {}

    public static boolean isAcknowledgement(Object packet) {
        return packet instanceof ServerboundConfigurationAcknowledgedPacket;
    }

    public static boolean isProtocolTransition(Object packet) {
        return packet instanceof ClientboundStartConfigurationPacket || isAcknowledgement(packet);
    }

    public static void beforeOutboundTransition(ChannelHandlerContext context) {
        // Pending PLAY packets still belong to the old protocol and precede the terminal packet.
        ChunkTransportControlFrameSender.flushPendingAcks(context.channel());
        ChannelTransportBatchManager.flushOutboundBatchNow(context);
    }

    public static void acknowledge(Channel channel) {
        ChannelTransportBatchManager.clearChannelState(channel, REASON);
        ChannelTransportStateManager.clearSession(channel, REASON);
    }
}
