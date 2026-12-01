package com.PinkCats.bandwidthoptimizer.mixin.minecraft;

import com.PinkCats.bandwidthoptimizer.channel.RequiredPeerHandshake;
import com.PinkCats.bandwidthoptimizer.channel.RequiredPeerReceipt;
import net.fabricmc.fabric.api.client.networking.v1.ClientConfigurationNetworking;
import net.minecraft.client.multiplayer.ClientConfigurationPacketListenerImpl;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.configuration.ClientboundFinishConfigurationPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientConfigurationPacketListenerImpl.class)
public abstract class RequiredPeerConfigurationMixin implements RequiredPeerReceipt {
    @Unique
    private volatile boolean bandwidthoptimizer$peerAccepted;

    @Override
    public void bandwidthoptimizer$acceptPeer() {
        bandwidthoptimizer$peerAccepted = true;
    }

    @Inject(method = "handleConfigurationFinished", at = @At("HEAD"), cancellable = true)
    private void bandwidthoptimizer$requirePeer(ClientboundFinishConfigurationPacket packet, CallbackInfo ci) {
        if (!bandwidthoptimizer$peerAccepted) {
            ClientConfigurationNetworking.getSender().disconnect(Component.literal(RequiredPeerHandshake.FAILURE));
            ci.cancel();
        }
    }
}
