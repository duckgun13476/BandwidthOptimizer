package com.PinkCats.bandwidthoptimizer.chat;

import com.PinkCats.bandwidthoptimizer.channel.access.PacketDecoderFlowAccess;
import com.PinkCats.bandwidthoptimizer.channel.access.PacketEncoderFlowAccess;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import com.PinkCats.bandwidthoptimizer.mixin.minecraft.ClientboundCustomPayloadPacketAccessor;
import com.PinkCats.bandwidthoptimizer.mixin.minecraft.ServerboundCustomPayloadPacketAccessor;
import io.netty.buffer.ByteBufUtil;
import io.netty.buffer.Unpooled;
import net.minecraft.network.ConnectionProtocol;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.game.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.game.ServerboundCustomPayloadPacket;
import net.minecraft.resources.ResourceLocation;

final class ChatWire {
    private static final ResourceLocation ID = new ResourceLocation("bandwidthoptimizer", "encrypted_chat_v2");

    private ChatWire() {}

    static boolean isCarrier(Object packet) {
        if (packet instanceof ClientboundCustomPayloadPacket p) return ID.equals(p.getIdentifier());
        if (packet instanceof ServerboundCustomPayloadPacket p) return ID.equals(p.getIdentifier());
        return false;
    }

    static byte[] record(Object packet) {
        FriendlyByteBuf data = packet instanceof ClientboundCustomPayloadPacket
                ? ((ClientboundCustomPayloadPacketAccessor) packet).bandwidthoptimizer$data()
                : ((ServerboundCustomPayloadPacketAccessor) packet).bandwidthoptimizer$data();
        try {
            if (data.readableBytes() > ChatCipher.MAX_RECORD) throw new IllegalArgumentException("Oversized BO chat record");
            return ByteBufUtil.getBytes(data);
        } finally {
            data.release();
        }
    }

    static Packet<?> carrier(boolean server, byte[] record) {
        FriendlyByteBuf payload = new FriendlyByteBuf(Unpooled.wrappedBuffer(record));
        return server ? new ClientboundCustomPayloadPacket(ID, payload) : new ServerboundCustomPayloadPacket(ID, payload);
    }

    static void encode(PacketEncoderFlowAccess encoder, ByteBuf out, boolean server, byte[] bytes) {
        FriendlyByteBuf buffer = new FriendlyByteBuf(out);
        // Legacy custom payloads occupy the remainder of the packet, without a length prefix.
        FriendlyByteBuf empty = new FriendlyByteBuf(Unpooled.EMPTY_BUFFER);
        Packet<?> packet = server ? new ClientboundCustomPayloadPacket(ID, empty) : new ServerboundCustomPayloadPacket(ID, empty);
        buffer.writeVarInt(ConnectionProtocol.PLAY.getPacketId(encoder.bandwidthoptimizer$getPacketFlow(), packet));
        buffer.writeResourceLocation(ID);
        buffer.writeBytes(bytes);
    }

    static Packet<?> decode(PacketDecoderFlowAccess decoder, ByteBuf in) {
        FriendlyByteBuf buffer = new FriendlyByteBuf(in);
        return ConnectionProtocol.PLAY.createPacket(decoder.bandwidthoptimizer$getPacketFlow(), buffer.readVarInt(), buffer);
    }

    static void disconnect(Connection connection, Component reason) {
        connection.disconnect(reason);
    }
}
