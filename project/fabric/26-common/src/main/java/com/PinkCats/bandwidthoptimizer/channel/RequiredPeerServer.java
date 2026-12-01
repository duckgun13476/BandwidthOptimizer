package com.PinkCats.bandwidthoptimizer.channel;

import com.PinkCats.bandwidthoptimizer.Bandwidthoptimizer;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerConfigurationConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerConfigurationNetworking;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.server.network.ConfigurationTask;
import net.minecraft.server.network.ServerConfigurationPacketListenerImpl;

import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

public final class RequiredPeerServer {
    private static final ConfigurationTask.Type TASK = new ConfigurationTask.Type("bandwidthoptimizer:required_peer");
    private RequiredPeerServer() {}

    public static void register() {
        PayloadTypeRegistry.clientboundConfiguration().register(RequiredPeerPayload.TYPE, RequiredPeerPayload.CODEC);
        PayloadTypeRegistry.serverboundConfiguration().register(RequiredPeerPayload.TYPE, RequiredPeerPayload.CODEC);
        ServerConfigurationConnectionEvents.CONFIGURE.register((handler, server) -> {
            if (!ServerConfigurationNetworking.canSend(handler, RequiredPeerPayload.TYPE)) {
                handler.disconnect(Component.literal(RequiredPeerHandshake.FAILURE));
                return;
            }
            handler.addTask(new PeerTask(handler));
        });
    }

    private static final class PeerTask implements ConfigurationTask {
        private static final long TIMEOUT_NANOS = TimeUnit.SECONDS.toNanos(30);
        private final ServerConfigurationPacketListenerImpl handler;
        private final AtomicBoolean waiting = new AtomicBoolean();
        private volatile long deadline;

        private PeerTask(ServerConfigurationPacketListenerImpl handler) {
            this.handler = handler;
        }

        @Override
        public void start(Consumer<Packet<?>> sender) {
            String version = Bandwidthoptimizer.networkProtocolVersion();
            deadline = System.nanoTime() + TIMEOUT_NANOS;
            waiting.set(true);
            ServerConfigurationNetworking.registerReceiver(handler, RequiredPeerPayload.TYPE, (payload, context) -> {
                if (!waiting.compareAndSet(true, false)) {
                    return;
                }
                ServerConfigurationNetworking.unregisterReceiver(handler, RequiredPeerPayload.TYPE.id());
                if (!RequiredPeerHandshake.matches(version, payload.version())) {
                    handler.disconnect(Component.literal(RequiredPeerHandshake.FAILURE));
                    return;
                }
                handler.completeTask(TASK);
            });
            sender.accept(ServerConfigurationNetworking.createClientboundPacket(new RequiredPeerPayload(version)));
        }

        @Override
        public boolean tick() {
            // The vanilla login timeout no longer covers this phase.
            if (waiting.get() && System.nanoTime() - deadline >= 0 && waiting.compareAndSet(true, false)) {
                handler.disconnect(Component.literal(RequiredPeerHandshake.FAILURE));
            }
            return false;
        }

        @Override
        public Type type() {
            return TASK;
        }
    }
}
