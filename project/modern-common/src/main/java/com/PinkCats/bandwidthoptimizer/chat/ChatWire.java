package com.PinkCats.bandwidthoptimizer.chat;

import com.PinkCats.bandwidthoptimizer.channel.access.PacketDecoderFlowAccess;
import com.PinkCats.bandwidthoptimizer.channel.access.PacketEncoderFlowAccess;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import com.PinkCats.bandwidthoptimizer.channel.access.PacketDecoderProtocolInfoAccess;
import com.PinkCats.bandwidthoptimizer.channel.access.PacketEncoderProtocolInfoAccess;
import com.PinkCats.bandwidthoptimizer.mixin.minecraft.ChatDisconnectAccessor;
import net.minecraft.network.DisconnectionDetails;
import net.minecraft.network.PacketListener;
import net.minecraft.network.ProtocolInfo;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;

final class ChatWire {
    private ChatWire() {}

    private static EncryptedChatPayload payload(Object packet) {
        if (packet instanceof ClientboundCustomPayloadPacket p && p.payload() instanceof EncryptedChatPayload chat) return chat;
        if (packet instanceof ServerboundCustomPayloadPacket p && p.payload() instanceof EncryptedChatPayload chat) return chat;
        return null;
    }

    static boolean isCarrier(Object packet) {
        return payload(packet) != null;
    }

    static byte[] record(Object packet) {
        return payload(packet).record();
    }

    static Packet<?> carrier(boolean server, byte[] record) {
        EncryptedChatPayload payload = new EncryptedChatPayload(record);
        return server ? new ClientboundCustomPayloadPacket(payload) : new ServerboundCustomPayloadPacket(payload);
    }

    static void encode(PacketEncoderFlowAccess encoder, ByteBuf out, boolean server, byte[] bytes) {
        encode(((PacketEncoderProtocolInfoAccess) encoder).bandwidthoptimizer$getProtocolInfo(), out, carrier(server, bytes));
    }

    @SuppressWarnings("unchecked")
    private static <T extends PacketListener> void encode(ProtocolInfo<T> protocol, ByteBuf out, Packet<?> packet) {
        protocol.codec().encode(out, (Packet<? super T>) packet);
    }

    static Packet<?> decode(PacketDecoderFlowAccess decoder, ByteBuf in) {
        return ((PacketDecoderProtocolInfoAccess) decoder).bandwidthoptimizer$getProtocolInfo().codec().decode(in);
    }

    static void disconnect(Connection connection, Component reason) {
        DisconnectionDetails details = new DisconnectionDetails(reason);
        ((ChatDisconnectAccessor) connection).bandwidthoptimizer$setChatDisconnectReason(details);
        connection.disconnect(details);
    }
}
