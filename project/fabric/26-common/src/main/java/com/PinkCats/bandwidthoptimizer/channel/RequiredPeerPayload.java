package com.PinkCats.bandwidthoptimizer.channel;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

record RequiredPeerPayload(String version) implements CustomPacketPayload {
    static final Type<RequiredPeerPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath("bandwidthoptimizer", "required_peer"));
    static final StreamCodec<ByteBuf, RequiredPeerPayload> CODEC =
            StreamCodec.composite(ByteBufCodecs.stringUtf8(128), RequiredPeerPayload::version, RequiredPeerPayload::new);

    @Override
    public Type<RequiredPeerPayload> type() {
        return TYPE;
    }
}
