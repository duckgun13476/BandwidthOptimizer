package com.PinkCats.bandwidthoptimizer.test;

import com.PinkCats.bandwidthoptimizer.channel.ChannelTransportStateManager;
import com.PinkCats.bandwidthoptimizer.channel.PlayReconfigurationTransportBoundary;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.network.protocol.configuration.ServerboundFinishConfigurationPacket;
import net.minecraft.network.protocol.game.ClientboundStartConfigurationPacket;
import net.minecraft.network.protocol.game.ServerboundConfigurationAcknowledgedPacket;

import java.util.Arrays;
import java.util.Random;

public final class PlayReconfigurationRegressionMain {
    public static void main(String[] args) {
        if (!PlayReconfigurationTransportBoundary.isAcknowledgement(ServerboundConfigurationAcknowledgedPacket.INSTANCE)
                || PlayReconfigurationTransportBoundary.isAcknowledgement(ServerboundFinishConfigurationPacket.INSTANCE)) {
            throw new AssertionError("Only the PLAY acknowledgement should end the old session");
        }
        if (!PlayReconfigurationTransportBoundary.isProtocolTransition(ClientboundStartConfigurationPacket.INSTANCE)
                || !PlayReconfigurationTransportBoundary.isProtocolTransition(ServerboundConfigurationAcknowledgedPacket.INSTANCE)
                || PlayReconfigurationTransportBoundary.isProtocolTransition(ServerboundFinishConfigurationPacket.INSTANCE)) {
            throw new AssertionError("Both PLAY terminal packets need to reach the vanilla decoder");
        }
        byte[] packet = new byte[3500];
        new Random(1738L).nextBytes(packet);
        EmbeddedChannel client = new EmbeddedChannel();
        EmbeddedChannel backendA = new EmbeddedChannel();
        EmbeddedChannel backendB = new EmbeddedChannel();
        try {
            roundTrip(client, backendA, packet);
            roundTrip(backendA, client, packet);

            // Velocity ends PLAY on the frontend while backend B starts with a fresh session.
            resetAndCheck(client);
            roundTrip(client, backendB, packet);
            roundTrip(backendB, client, packet);

            // Vanilla can also return both endpoints of the same connection to CONFIGURATION.
            resetAndCheck(client);
            resetAndCheck(backendB);
            roundTrip(client, backendB, packet);
            roundTrip(backendB, client, packet);
            System.out.println("PASS PLAY reconfiguration with a fresh backend and with the same backend");
        } finally {
            client.finishAndReleaseAll();
            backendA.finishAndReleaseAll();
            backendB.finishAndReleaseAll();
        }
    }

    private static void resetAndCheck(EmbeddedChannel channel) {
        PlayReconfigurationTransportBoundary.acknowledge(channel);
        if (ChannelTransportStateManager.existingSession(channel) != null) {
            throw new AssertionError("The previous PLAY session survived the acknowledgement");
        }
    }

    private static void roundTrip(EmbeddedChannel sender, EmbeddedChannel receiver, byte[] packet) {
        var outbound = ChannelTransportStateManager.getOrCreateSession(sender);
        var inbound = ChannelTransportStateManager.getOrCreateSession(receiver);
        for (int i = 0; i < 8; i++) {
            byte[] encoded = outbound.encodeSinglePacket(packet);
            if (!Arrays.equals(packet, inbound.decodeSinglePacket(encoded))) {
                throw new AssertionError("The peer decoded different bytes");
            }
            if (i == 7 && encoded.length >= packet.length) {
                throw new AssertionError("The test did not exercise warmed dictionary references");
            }
        }
    }
}
