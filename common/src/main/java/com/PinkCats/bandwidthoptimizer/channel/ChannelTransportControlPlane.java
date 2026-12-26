package com.PinkCats.bandwidthoptimizer.channel;

import com.PinkCats.bandwidthoptimizer.debug.DiagnosticLog;

import com.PinkCats.bandwidthoptimizer.Bandwidthoptimizer;
import com.PinkCats.bandwidthoptimizer.Config;
import com.PinkCats.bandwidthoptimizer.integration.bungeecord.BungeeCordPluginMessageCompat;
import com.PinkCats.bandwidthoptimizer.integration.minecraft.CustomPayloadPacketCompat;
import com.PinkCats.bandwidthoptimizer.integration.sable.SableChunkSyncCompat;
import com.PinkCats.bandwidthoptimizer.integration.valkyrienskies.ValkyrienSkiesChunkSyncCompat;
import com.PinkCats.bandwidthoptimizer.debug.DiagnosticToolRegistry;
import io.netty.channel.Channel;
import io.netty.channel.ChannelHandlerContext;
import io.netty.util.AttributeKey;
import net.minecraft.network.protocol.Packet;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public final class ChannelTransportControlPlane {

    private static final AttributeKey<ControlState> CONTROL_STATE_KEY =
            AttributeKey.valueOf("bandwidthoptimizer:channel_transport_control_state");

    private static final int MAX_TRACKED_LISTENER_PACKETS = 256;
    private static final Set<String> DIRECT_CUSTOM_PAYLOAD_CHANNELS = Set.of(
            Bandwidthoptimizer.MODID + ":" + Bandwidthoptimizer.versionedNetworkPath("transport"),
            "minecraft:register",
            "minecraft:unregister",
            "minecraft:brand",
            "forge:handshake",
            "forge:tier_sorting",
            "fml:handshake",
            "neoforge:network",
            "neoforge:modded_network_setup",
            "neoforge:register",
            "neoforge:unregister"
    );

    private ChannelTransportControlPlane() {}

    public static void observeConnectionSend(Channel channel, Packet<?> packet, Object listener) {
        if (channel == null || packet == null || listener == null || !isProxySafeControlEnabled()) {
            return;
        }

        getOrCreateControlState(channel).rememberListenerPacket(packet);
        if (BO_Diag_chunkTransportFrames()) {
            DiagnosticLog.info(DiagnosticToolRegistry.Tool.CHUNK_TRANSPORT_FRAMES, "event=listener_policy_observe action=direct_bypass, packetClass={}, channel={}",
                    packetClassName(packet), ChannelIdentity.shortText(channel));
        }
    }

    public static TransportControlDecision beginOutboundPacket(
            ChannelHandlerContext context,
            String protocolName,
            Packet<?> packet
    ) {
        if (context == null || packet == null || !isProxySafeControlEnabled()) {
            return TransportControlDecision.allow();
        }
        if (!"PLAY".equalsIgnoreCase(protocolName)) {
            return TransportControlDecision.forceDirect("protocol_boundary_non_play");
        }

        // Dynamic structure payloads are timing boundaries.
        SableChunkSyncCompat.PayloadDecision sablePayloadDecision =
                SableChunkSyncCompat.observeOutboundPayload(context, packet);
        if (sablePayloadDecision.forceDirectTransport()) {
            return TransportControlDecision.forceDirect(sablePayloadDecision.reason());
        }
        ValkyrienSkiesChunkSyncCompat.PayloadDecision valkyrienSkiesPayloadDecision =
                ValkyrienSkiesChunkSyncCompat.observeOutboundPayload(context, packet);
        if (valkyrienSkiesPayloadDecision.forceDirectTransport()) {
            return TransportControlDecision.forceDirect(valkyrienSkiesPayloadDecision.reason());
        }

        ImmediateTransportProfile immediateTransportProfile = classifyImmediateTransport(packet);
        if (immediateTransportProfile != ImmediateTransportProfile.NONE) {
            if (BO_Diag_chunkTransportFrames()) {
                DiagnosticLog.info(DiagnosticToolRegistry.Tool.CHUNK_TRANSPORT_FRAMES, "event=immediate_policy_consume reason={}, packetClass={}, channel={}",
                        immediateTransportProfile.reason(),
                        packetClassName(packet),
                        ChannelIdentity.shortText(context.channel())
                );
            }
            return TransportControlDecision.forceImmediateTransport(immediateTransportProfile.reason());
        }

        BoundaryProfile boundaryProfile = classifyBoundary(packet);
        if (boundaryProfile != BoundaryProfile.NONE) {
            return TransportControlDecision.forceDirect(boundaryProfile.reason());
        }
        if (!getOrCreateControlState(context.channel()).consumeListenerPacket(packet)) {
            return TransportControlDecision.allow();
        }
        if (BO_Diag_chunkTransportFrames()) {
            DiagnosticLog.info(DiagnosticToolRegistry.Tool.CHUNK_TRANSPORT_FRAMES, "event=listener_policy_consume action=direct_bypass, packetClass={}, channel={}",
                    packetClassName(packet), ChannelIdentity.shortText(context.channel()));
        }
        return TransportControlDecision.forceDirect("packet_send_listener");
    }

    private static boolean isProxySafeControlEnabled() {
        return Boolean.parseBoolean(
                System.getProperty(
                        Config.RuntimeProperty.Transport.PROXY_SAFE_CONTROL_ENABLED,
                        Boolean.toString(Config.RuntimeProperty.Transport.DEFAULT_PROXY_SAFE_CONTROL_ENABLED)
                )
        );
    }

    private static boolean BO_Diag_chunkTransportFrames() {
        return DiagnosticToolRegistry.isEnabled(DiagnosticToolRegistry.Tool.CHUNK_TRANSPORT_FRAMES);
    }

    private static ImmediateTransportProfile classifyImmediateTransport(Packet<?> packet) {
        String packetClassName = packetClassName(packet);
        if (packetClassName.endsWith("ClientboundUpdateRecipesPacket")
                || packetClassName.endsWith("ClientboundRecipePacket")) {
            return new ImmediateTransportProfile("recipe_sync_immediate_transport:" + packetClassName);
        }
        return ImmediateTransportProfile.NONE;
    }

    private static BoundaryProfile classifyBoundary(Packet<?> packet) {
        String packetClassName = packetClassName(packet);
        if (packetClassName.endsWith("ClientboundUpdateRecipesPacket")
                || packetClassName.endsWith("ClientboundRecipePacket")) {
            return BoundaryProfile.strong(packetClassName);
        }
        if (packetClassName.endsWith("ClientboundLoginPacket")
                || packetClassName.endsWith("ClientboundRespawnPacket")
                || packetClassName.endsWith("ClientboundPlayerPositionPacket")
                || packetClassName.endsWith("ClientboundCommandsPacket")
                || packetClassName.endsWith("ClientboundCommandSuggestionsPacket")) {
            return BoundaryProfile.strong(packetClassName);
        }
        if (packetClassName.endsWith("ClientboundSetChunkCacheCenterPacket")
                || packetClassName.endsWith("ClientboundSetChunkCacheRadiusPacket")
                || packetClassName.endsWith("ClientboundForgetLevelChunkPacket")) {
            return BoundaryProfile.small(packetClassName);
        }
        BoundaryProfile customPayloadBoundary = classifyCustomPayloadBoundary(packet, packetClassName);
        if (customPayloadBoundary != BoundaryProfile.NONE) {
            return customPayloadBoundary;
        }
        if (packetClassName.endsWith("ServerboundAcceptTeleportationPacket")
                || packetClassName.endsWith("ServerboundCommandSuggestionPacket")
                || packetClassName.endsWith("ServerboundPlayerActionPacket")
                || packetClassName.endsWith("ServerboundSwingPacket")
                || packetClassName.endsWith("ServerboundPunchPacket")
                || packetClassName.endsWith("ServerboundUseItemOnPacket")
                || packetClassName.endsWith("ServerboundUseItemPacket")
                || packetClassName.contains("ServerboundMovePlayerPacket$")) {
            return BoundaryProfile.small(packetClassName);
        }
        return BoundaryProfile.NONE;
    }

    private static BoundaryProfile classifyCustomPayloadBoundary(Packet<?> packet, String packetClassName) {
        if (!isCustomPayloadPacketClass(packetClassName)) {
            return BoundaryProfile.NONE;
        }
        String payloadChannel = normalizePayloadChannel(readCustomPayloadChannel(packet));
        if (payloadChannel.isBlank()) {
            return BoundaryProfile.customPayload("unknown_channel", packetClassName, "<unknown>");
        }
        if (payloadChannel.startsWith(Bandwidthoptimizer.MODID + ":")) {
            return BoundaryProfile.customPayload("internal_channel", packetClassName, payloadChannel);
        }
        if (DIRECT_CUSTOM_PAYLOAD_CHANNELS.contains(payloadChannel)) {
            return BoundaryProfile.customPayload("protocol_channel", packetClassName, payloadChannel);
        }
        if (BungeeCordPluginMessageCompat.isProxyControlChannel(payloadChannel)) {
            return BoundaryProfile.customPayload("proxy_control_channel", packetClassName, payloadChannel);
        }
        if (packetClassName.endsWith("ServerboundCustomPayloadPacket")) {
            return BoundaryProfile.customPayload("serverbound_channel", packetClassName, payloadChannel);
        }
        return BoundaryProfile.NONE;
    }

    private static boolean isCustomPayloadPacketClass(String packetClassName) {
        return packetClassName != null
                && (packetClassName.endsWith("ClientboundCustomPayloadPacket")
                || packetClassName.endsWith("ServerboundCustomPayloadPacket"));
    }

    private static String readCustomPayloadChannel(Packet<?> packet) {
        return CustomPayloadPacketCompat.payloadChannel(packet);
    }

    private static String normalizePayloadChannel(String payloadChannel) {
        return payloadChannel == null ? "" : payloadChannel.trim().toLowerCase(Locale.ROOT);
    }

    private static ControlState getOrCreateControlState(Channel channel) {
        ControlState existingState = channel.attr(CONTROL_STATE_KEY).get();
        if (existingState != null) {
            return existingState;
        }

        ControlState newState = new ControlState();
        ControlState racedState = channel.attr(CONTROL_STATE_KEY).setIfAbsent(newState);
        return racedState == null ? newState : racedState;
    }

    public record TransportControlDecision(boolean forceDirectTransport, boolean forceImmediateTransport, String reason) {
        public TransportControlDecision {
            reason = reason == null ? "" : reason;
        }

        private static TransportControlDecision allow() {
            return new TransportControlDecision(false, false, "");
        }

        private static TransportControlDecision forceDirect(String reason) {
            return new TransportControlDecision(true, false, reason);
        }

        private static TransportControlDecision forceImmediateTransport(String reason) {
            return new TransportControlDecision(false, true, reason);
        }
    }

    private record ImmediateTransportProfile(String reason) {
        private static final ImmediateTransportProfile NONE = new ImmediateTransportProfile("");
    }

    private record BoundaryProfile(String reason) {
        private static final BoundaryProfile NONE = new BoundaryProfile("");

        private static BoundaryProfile strong(String packetClassName) {
            return new BoundaryProfile("connection_strong_boundary:" + packetClassName);
        }

        private static BoundaryProfile small(String packetClassName) {
            return new BoundaryProfile("connection_interaction_boundary:" + packetClassName);
        }

        private static BoundaryProfile customPayload(String reason, String packetClassName, String payloadChannel) {
            return new BoundaryProfile("custom_payload_boundary:" + reason + ":" + payloadChannel + ":" + packetClassName);
        }
    }

    private static final class ControlState {
        private final List<Packet<?>> listenerPackets = new ArrayList<>();

        private synchronized void rememberListenerPacket(Packet<?> packet) {
            if (listenerPackets.size() >= MAX_TRACKED_LISTENER_PACKETS) {
                listenerPackets.remove(0);
            }
            listenerPackets.add(packet);
        }

        private synchronized boolean consumeListenerPacket(Packet<?> packet) {
            for (int i = 0; i < listenerPackets.size(); i++) {
                if (listenerPackets.get(i) == packet) {
                    listenerPackets.remove(i);
                    return true;
                }
            }
            return false;
        }
    }

    private static String packetClassName(Packet<?> packet) {
        return packet == null ? "<null>" : packet.getClass().getName();
    }
}
