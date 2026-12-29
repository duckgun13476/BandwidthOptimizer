package com.PinkCats.bandwidthoptimizer.channel;

import com.PinkCats.bandwidthoptimizer.connection.ConnectionDisconnectClassifier;
import com.PinkCats.bandwidthoptimizer.integration.minecraft.ComponentCompat;
import io.netty.channel.Channel;
import io.netty.channel.ChannelDuplexHandler;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelPromise;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.login.ClientboundLoginDisconnectPacket;
import net.minecraft.network.protocol.login.ServerboundHelloPacket;

import java.net.InetSocketAddress;

public final class TransportLoginGuard extends ChannelDuplexHandler {
    private final Connection connection;

    private TransportLoginGuard(Connection connection) {
        this.connection = connection;
    }

    public static void install(Channel channel, Connection connection) {
        if (!(channel.remoteAddress() instanceof InetSocketAddress) || !ChannelTransportRuntimeGuard.hasFailed()) {
            return;
        }
        // Only a failed runtime needs an interceptor. Status queries never send a login hello.
        channel.pipeline().addBefore(channel.pipeline().context(connection).name(),
                "bandwidthoptimizer_login_guard", new TransportLoginGuard(connection));
    }

    @Override
    public void write(ChannelHandlerContext context, Object message, ChannelPromise promise) {
        if (!(message instanceof ServerboundHelloPacket)) {
            context.write(message, promise);
            return;
        }
        markFailure(context.channel());
        connection.disconnect(ComponentCompat.translatable("disconnect.bandwidthoptimizer.transport_client_failed"));
        promise.trySuccess();
    }

    @Override
    public void channelRead(ChannelHandlerContext context, Object message) {
        if (!(message instanceof ServerboundHelloPacket)) {
            context.fireChannelRead(message);
            return;
        }
        markFailure(context.channel());
        Component reason = ComponentCompat.translatable("disconnect.bandwidthoptimizer.transport_server_failed");
        context.channel().config().setAutoRead(false);
        context.writeAndFlush(new ClientboundLoginDisconnectPacket(reason))
                .addListener(future -> connection.disconnect(reason));
    }

    private static void markFailure(Channel channel) {
        ConnectionDisconnectClassifier.markBoInitiatedClose(channel, "transport_login",
                new IllegalStateException(ChannelTransportRuntimeGuard.unavailableReason()));
    }
}
