package com.PinkCats.bandwidthoptimizer.mixin.minecraft;

import com.PinkCats.bandwidthoptimizer.channel.capture.ChannelCaptureHooks;
import com.PinkCats.bandwidthoptimizer.chat.ChatEncryption;
import com.PinkCats.bandwidthoptimizer.channel.ChannelTrafficAccounting;
import com.PinkCats.bandwidthoptimizer.channel.ChannelTransportHooks;
import com.PinkCats.bandwidthoptimizer.channel.PlayReconfigurationTransportBoundary;
import com.PinkCats.bandwidthoptimizer.channel.ChannelTransportStreamingEpochGate;
import com.PinkCats.bandwidthoptimizer.channel.packet.ClientboundCommandTreeDeduplicator;
import com.PinkCats.bandwidthoptimizer.channel.access.PacketEncoderFlowAccess;
import com.PinkCats.bandwidthoptimizer.channel.access.PacketEncoderProtocolInfoAccess;
import com.PinkCats.bandwidthoptimizer.debug.HotpathCostProbe;
import com.PinkCats.bandwidthoptimizer.debug.TransportDiagnosticProbe;
import com.PinkCats.bandwidthoptimizer.integration.trueuuid.TrueUuidLateLoginQueryGuard;
import com.PinkCats.bandwidthoptimizer.gate.integration.minecraft.IdleGateBackgroundPacketGate;
import com.PinkCats.bandwidthoptimizer.gate.integration.minecraft.IdleGateClientPacketGate;
import com.PinkCats.bandwidthoptimizer.server.stat.ChannelBandwidthStats;
import com.PinkCats.bandwidthoptimizer.server.stat.ServerBandwidthStatsRegistry;
import com.PinkCats.bandwidthoptimizer.server.stat.VanillaCompressionEstimator;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.ByteBufUtil;
import io.netty.channel.ChannelHandlerContext;
import net.minecraft.network.ConnectionProtocol;
import net.minecraft.network.PacketEncoder;
import net.minecraft.network.PacketListener;
import net.minecraft.network.ProtocolInfo;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;


@Mixin(PacketEncoder.class)
public abstract class PacketOutPipeMixin<T extends PacketListener> implements PacketEncoderFlowAccess, PacketEncoderProtocolInfoAccess {

    @Shadow
    @Final
    private ProtocolInfo<T> protocolInfo;

    @Unique
    private int bandwidthoptimizer$writerIndexBefore;

    @Unique
    private long bandwidthoptimizer$encodeStartNanos;


    @Override
    public PacketFlow bandwidthoptimizer$getPacketFlow() {
        return this.protocolInfo.flow();
    }

    @Override
    public boolean bandwidthoptimizer$canEncodePlayPayload() {
        return this.protocolInfo.id() == ConnectionProtocol.PLAY;
    }

    @Override
    public ProtocolInfo<? extends PacketListener> bandwidthoptimizer$getProtocolInfo() {
        return this.protocolInfo;
    }

    @Inject(method = "encode*", at = @At("HEAD"), cancellable = true)
    private void bandwidthoptimizer$rememberWriterIndex(ChannelHandlerContext context, Packet<T> packet, ByteBuf out, CallbackInfo ci) {

        if (PlayReconfigurationTransportBoundary.isProtocolTransition(packet)) {
            PlayReconfigurationTransportBoundary.beforeOutboundTransition(context);
        }
        byte[] recipeReplay = com.PinkCats.bandwidthoptimizer.recipe.RecipeSyncNegotiationGate.replayBytes(context, packet);
        if (recipeReplay != null) {
            this.bandwidthoptimizer$writerIndexBefore = out.writerIndex();
            this.bandwidthoptimizer$encodeStartNanos = System.nanoTime();
            out.writeBytes(recipeReplay);
            bandwidthoptimizer$captureAndMaybeWrap(context, packet, out, ci);
            ci.cancel();
            return;
        }

        //Index
        this.bandwidthoptimizer$writerIndexBefore = out.writerIndex();
        this.bandwidthoptimizer$encodeStartNanos = System.nanoTime();
    }


    @Inject(method = "encode*", at = @At("RETURN"))
    private void bandwidthoptimizer$captureAndMaybeWrap(ChannelHandlerContext context, Packet<T> packet, ByteBuf out, CallbackInfo ci) {
        if (PlayReconfigurationTransportBoundary.isProtocolTransition(packet)) {
            // Vanilla's decoder must see the terminal packet itself to switch protocols.
            if (PlayReconfigurationTransportBoundary.isAcknowledgement(packet)) {
                PlayReconfigurationTransportBoundary.acknowledge(context.channel());
            }
            ChannelCaptureHooks.captureOutboundEncodedPacket(context, packet, out, this.bandwidthoptimizer$writerIndexBefore);
            int encodedBytes = out.writerIndex() - this.bandwidthoptimizer$writerIndexBefore;
            ChannelTransportHooks.recordCommittedOutboundPacketStream(context, packet,
                    ByteBufUtil.getBytes(out, this.bandwidthoptimizer$writerIndexBefore, encodedBytes, false));
            ChannelTrafficAccounting.recordBypass(context, this.protocolInfo.id().id(), encodedBytes, 1);
            ChannelBandwidthStats stats = ServerBandwidthStatsRegistry.getOrCreate(context);
            if (stats != null) {
                stats.recordOutboundRawEncoded(encodedBytes);
            }
            return;
        }
        if (ChatEncryption.protectOutbound(context, this, packet, out, this.bandwidthoptimizer$writerIndexBefore)) return;
        if (com.PinkCats.bandwidthoptimizer.networkprobe.NetworkProbePackets.isProbe(packet)) return;
        if (ChannelTransportHooks.isInternalTransportCarrierPacket(packet)) {
            com.PinkCats.bandwidthoptimizer.channel.ChannelOutboundBurstWarning.recordWireFrame(context, this.protocolInfo.flow(), out.writerIndex() - this.bandwidthoptimizer$writerIndexBefore, true);
            return;
        }
        if (com.PinkCats.bandwidthoptimizer.recipe.RecipeSyncNegotiationGate.tryQueue(
                context, packet, out, this.bandwidthoptimizer$writerIndexBefore)) {
            return;
        }
        if (TrueUuidLateLoginQueryGuard.tryDropOutboundLateCustomQueryAck(context, packet, this.protocolInfo.flow(), out, this.bandwidthoptimizer$writerIndexBefore)) {
            return;
        }

        int encodedByteLength = out.writerIndex() - this.bandwidthoptimizer$writerIndexBefore;
        if (IdleGateClientPacketGate.shouldDrop(packet, this.protocolInfo.flow())) {
            IdleGateClientPacketGate.recordDroppedPacket(packet, encodedByteLength);
            out.writerIndex(this.bandwidthoptimizer$writerIndexBefore);
            return;
        }
        String backgroundDropKey = IdleGateBackgroundPacketGate.dropKey(context == null ? null : context.channel(), packet, this.protocolInfo.flow());
        if (backgroundDropKey != null) {
            IdleGateBackgroundPacketGate.recordDroppedPacket(packet, encodedByteLength, backgroundDropKey);
            out.writerIndex(this.bandwidthoptimizer$writerIndexBefore);
            return;
        }
        com.PinkCats.bandwidthoptimizer.channel.packet.ClientboundTabListDeduplicator.Candidate tabListCandidate =
                com.PinkCats.bandwidthoptimizer.channel.packet.ClientboundTabListDeduplicator.inspect(context, packet, this.protocolInfo.flow(), out, this.bandwidthoptimizer$writerIndexBefore);
        if (tabListCandidate.dropped()) {
            return;
        }
        ClientboundCommandTreeDeduplicator.Candidate commandTreeCandidate =
                ClientboundCommandTreeDeduplicator.inspect(context, packet, this.protocolInfo.flow(), out, this.bandwidthoptimizer$writerIndexBefore);
        if (commandTreeCandidate.dropped()) {
            return;
        }
        com.PinkCats.bandwidthoptimizer.channel.packet.ClientboundBlockEntityDataDeduplicator.Candidate blockEntityCandidate =
                com.PinkCats.bandwidthoptimizer.channel.packet.ClientboundBlockEntityDataDeduplicator.inspect(context, packet, this.protocolInfo.flow(), out, this.bandwidthoptimizer$writerIndexBefore);
        if (blockEntityCandidate.dropped()) {
            return;
        }
        IdleGateBackgroundPacketGate.recordPassedPacket(context == null ? null : context.channel(), packet, this.protocolInfo.flow(), encodedByteLength);
        com.PinkCats.bandwidthoptimizer.channel.ChannelOutboundBurstWarning.recordLogicalPacket(context, this.protocolInfo.flow(), packet.getClass().getName() + " payloadChannel=" + com.PinkCats.bandwidthoptimizer.integration.minecraft.CustomPayloadPacketCompat.payloadChannel(packet), encodedByteLength);
        if (ChannelTransportStreamingEpochGate.deferIfClosed(
                context,
                ChannelTransportHooks.isInternalTransportCarrierPacket(packet),
                out,
                this.bandwidthoptimizer$writerIndexBefore,
                bytes -> ChannelTransportHooks.recordCommittedOutboundPacketStream(context, packet, bytes)
        )) {
            ClientboundCommandTreeDeduplicator.commit(commandTreeCandidate);
            com.PinkCats.bandwidthoptimizer.channel.packet.ClientboundTabListDeduplicator.commit(tabListCandidate);
            com.PinkCats.bandwidthoptimizer.channel.packet.ClientboundBlockEntityDataDeduplicator.commit(blockEntityCandidate);
            return;
        }
        long returnHookStartNanos = System.nanoTime();
        long vanillaEncodeNanos = this.bandwidthoptimizer$encodeStartNanos <= 0L
                ? 0L
                : Math.max(returnHookStartNanos - this.bandwidthoptimizer$encodeStartNanos, 0L);
        HotpathCostProbe.Trace trace = HotpathCostProbe.begin("transportHook");
        if (trace.isActive()) {
            trace.detail("flow=" + this.protocolInfo.flow()
                    + ", packetClass=" + packet.getClass().getName()
                    + ", bytes=" + encodedByteLength);
        }
        try (trace) {
            long stageStartNanos = HotpathCostProbe.start();
            ChannelBandwidthStats stats = ServerBandwidthStatsRegistry.getOrCreate(context);
            if (stats != null) {
                stats.recordOutboundRawEncoded(encodedByteLength);
                if (VanillaCompressionEstimator.isEnabled()) {
                    stats.recordOutboundVanillaCompressedEstimate(
                            ByteBufUtil.getBytes(out, this.bandwidthoptimizer$writerIndexBefore, encodedByteLength, false),
                            encodedByteLength
                    );
                }
            }
            HotpathCostProbe.end("stats", stageStartNanos);

            //Patch
            stageStartNanos = HotpathCostProbe.start();
            ChannelCaptureHooks.captureOutboundEncodedPacket(context, packet, out, this.bandwidthoptimizer$writerIndexBefore);
            HotpathCostProbe.end("capture", stageStartNanos);

            //handle
            stageStartNanos = HotpathCostProbe.start();
            ChannelTransportHooks.tryToWrapOutboundPacket(context, packet, out, this.bandwidthoptimizer$writerIndexBefore, this);
            com.PinkCats.bandwidthoptimizer.channel.ChannelOutboundBurstWarning.recordWireFrame(context, this.protocolInfo.flow(), out.writerIndex() - this.bandwidthoptimizer$writerIndexBefore, false);
            ClientboundCommandTreeDeduplicator.commit(commandTreeCandidate);
            com.PinkCats.bandwidthoptimizer.channel.packet.ClientboundTabListDeduplicator.commit(tabListCandidate);
            com.PinkCats.bandwidthoptimizer.channel.packet.ClientboundBlockEntityDataDeduplicator.commit(blockEntityCandidate);
            HotpathCostProbe.end("transportWrap", stageStartNanos);
            long hookNanos = System.nanoTime() - returnHookStartNanos;

            stageStartNanos = HotpathCostProbe.start();
            TransportDiagnosticProbe.BO_Diag_transportEncodeCost(
                    context,
                    this.protocolInfo.flow(),
                    packet,
                    encodedByteLength,
                    vanillaEncodeNanos,
                    hookNanos
            );
            HotpathCostProbe.end("transportDiagnostic", stageStartNanos);
        }
    }
}
