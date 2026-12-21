package com.PinkCats.bandwidthoptimizer.chat;

import com.PinkCats.bandwidthoptimizer.channel.ChannelTransportNetworkChannel;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record EncryptedChatPayload(byte[] record) implements CustomPacketPayload {
    public static final Type<EncryptedChatPayload> TYPE = new Type<>(
            ChannelTransportNetworkChannel.CHAT_ID);
    public static final StreamCodec<RegistryFriendlyByteBuf, EncryptedChatPayload> CODEC = StreamCodec.of(
            (buffer, payload) -> buffer.writeByteArray(payload.record),
            buffer -> new EncryptedChatPayload(buffer.readByteArray(ChatCipher.MAX_RECORD))
    );

    @Override
    public Type<EncryptedChatPayload> type() {
        return TYPE;
    }
}
