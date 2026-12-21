package com.PinkCats.bandwidthoptimizer.chat;

import com.PinkCats.bandwidthoptimizer.Bandwidthoptimizer;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

record EncryptedChatPayload(byte[] record) implements CustomPacketPayload {
    static final Type<EncryptedChatPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(Bandwidthoptimizer.MODID, "encrypted_chat_v2"));
    static final StreamCodec<RegistryFriendlyByteBuf, EncryptedChatPayload> CODEC = StreamCodec.of(
            (buffer, payload) -> buffer.writeByteArray(payload.record),
            buffer -> new EncryptedChatPayload(buffer.readByteArray(ChatCipher.MAX_RECORD))
    );

    @Override
    public Type<EncryptedChatPayload> type() {
        return TYPE;
    }
}
