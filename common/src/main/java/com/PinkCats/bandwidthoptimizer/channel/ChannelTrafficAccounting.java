package com.PinkCats.bandwidthoptimizer.channel;

import com.PinkCats.bandwidthoptimizer.channel.capture.ChannelTransportTelemetry;
import com.PinkCats.bandwidthoptimizer.server.stat.ChannelBandwidthStats;
import com.PinkCats.bandwidthoptimizer.server.stat.ServerBandwidthStatsRegistry;
import io.netty.channel.ChannelHandlerContext;

public final class ChannelTrafficAccounting {

    private ChannelTrafficAccounting() {}

    public static void recordBypass(
            ChannelHandlerContext context,
            String protocolName,
            int byteLength,
            int packetCount
    ) {
        ChannelTransportTelemetry.recordOutboundBypass(protocolName, byteLength);
        ChannelBandwidthStats stats = ServerBandwidthStatsRegistry.getOrCreate(context);
        if (stats != null) {
            stats.recordOutboundBypass(byteLength, packetCount);
        }
    }

    public static void recordOutbound(
            ChannelHandlerContext context,
            String protocolName,
            ChannelTransportPacketCodec.WrappedTransportFrame wrappedFrame
    ) {
        recordOutboundMetadata(context, protocolName, wrappedFrame == null ? null : wrappedFrame.metadata());
    }

    public static void recordInbound(
            ChannelHandlerContext context,
            String protocolName,
            ChannelTransportPacketCodec.UnwrappedTransportFrame unwrappedFrame
    ) {
        ChannelTransportTelemetry.recordInboundUnwrap(protocolName, unwrappedFrame);
        ChannelBandwidthStats stats = ServerBandwidthStatsRegistry.getOrCreate(context);
        if (stats != null && unwrappedFrame != null) {
            stats.recordInboundTransportFrame(unwrappedFrame.inboundFrameBytes(), 1);
        }
    }

    public static void recordOutboundMetadata(
            ChannelHandlerContext context,
            String protocolName,
            ChannelTransportPacketCodec.WrappedTransportFrameMetadata wrappedFrame
    ) {
        ChannelTransportTelemetry.recordOutboundWrapMetadata(protocolName, wrappedFrame);
        ChannelBandwidthStats stats = ServerBandwidthStatsRegistry.getOrCreate(context);
        if (stats != null && wrappedFrame != null) {
            stats.recordOutboundTransportFrame(wrappedFrame.transportFrameLength(), 1);
        }
    }
}
