package com.PinkCats.bandwidthoptimizer.channel.algorithm.zstd;

import com.PinkCats.bandwidthoptimizer.channel.algorithm.ChannelTransportPayloadLimits;

import java.util.Arrays;

// Streaming handler
final class ChannelStreamingPacketCodec {

    private static final int SINGLE_PACKET_COUNT = 1;
    static final int MAX_DECODED_PACKET_BATCH_BYTES = ChannelTransportPayloadLimits.MAX_STREAMING_FRAME_PAYLOAD_BYTES;

    private ChannelStreamingPacketCodec() {}

    static byte[] encodeFramedPacket(byte[] packetBytes) {
        int packetLength = packetBytes.length;
        int framedLength = framedPacketLength(packetLength);
        byte[] result = new byte[framedLength];
        int offset = writeFramedPacketHeader(result, packetLength);
        System.arraycopy(packetBytes, 0, result, offset, packetLength);
        return result;
    }

    static int writeFramedPacketHeader(byte[] target, int packetLength) {
        int batchLength = 1 + varIntSize(packetLength) + packetLength;
        int offset = writeVarInt(target, 0, batchLength);
        target[offset++] = SINGLE_PACKET_COUNT;
        return writeVarInt(target, offset, packetLength);
    }

    static int framedPacketLength(int packetLength) {
        // Match the former ByteBuf capacity failure without wrapping int arithmetic or
        // trying to materialize an impossible intermediate batch first.
        long batchLength = 1L + varIntSize(packetLength) + packetLength;
        if (packetLength < 0 || batchLength > Integer.MAX_VALUE) {
            throw new IndexOutOfBoundsException("Channel streaming packet batch exceeds array capacity");
        }
        long frameLength = varIntSize((int) batchLength) + batchLength;
        if (frameLength > Integer.MAX_VALUE) {
            throw new IndexOutOfBoundsException("Channel streaming packet frame exceeds array capacity");
        }
        return (int) frameLength;
    }

    static byte[] decodeSinglePacketBatch(byte[] packetBatchBytes) {
        return decodeSinglePacketBatch(packetBatchBytes, 0, packetBatchBytes.length);
    }

    static byte[] decodeFramedPacket(byte[] data, int size) {
        VarIntRead batch = tryReadVarInt(data, 0, size);
        if (batch == null || batch.value() > size - batch.nextIndex()) {
            throw new IllegalStateException("Channel streaming zstd decode produced no complete packet frame");
        }
        if (batch.value() < 0 || batch.value() > MAX_DECODED_PACKET_BATCH_BYTES) {
            throw new IllegalStateException("Channel streaming packet batch length out of range: " + batch.value());
        }
        int trailing = size - batch.nextIndex() - batch.value();
        if (trailing != 0) {
            throw new IllegalStateException("Channel streaming frame left trailing decoded bytes: " + trailing);
        }
        return decodeSinglePacketBatch(data, batch.nextIndex(), size);
    }

    private static byte[] decodeSinglePacketBatch(byte[] data, int start, int end) {
        VarIntRead count = tryReadVarInt(data, start, end);
        if (count == null || count.value() != SINGLE_PACKET_COUNT) {
            throw new IllegalStateException("Expected exactly one packet in channel transport batch");
        }
        VarIntRead length = tryReadVarInt(data, count.nextIndex(), end);
        if (length == null || length.value() < 0 || length.value() > MAX_DECODED_PACKET_BATCH_BYTES
                || length.value() > end - length.nextIndex()) {
            throw new IllegalStateException("Channel transport packet length out of range");
        }
        int trailing = end - length.nextIndex() - length.value();
        if (trailing != 0) {
            throw new IllegalStateException("Channel transport batch left unexpected trailing bytes: " + trailing);
        }
        return Arrays.copyOfRange(data, length.nextIndex(), end);
    }

    static VarIntRead tryReadVarInt(byte[] data) {
        return tryReadVarInt(data, 0, data.length);
    }

    private static VarIntRead tryReadVarInt(byte[] data, int index, int end) {
        int value = 0;
        int bitShift = 0;
        while (index < end) {
            int nextByte = data[index++] & 0xFF;
            value |= (nextByte & 0x7F) << bitShift;
            if ((nextByte & 0x80) == 0) {
                return new VarIntRead(value, index);
            }
            bitShift += 7;
            if (bitShift > 28) {
                throw new IllegalArgumentException("VarInt too large in channel streaming packet frame");
            }
        }
        return null;
    }

    private static int varIntSize(int value) {
        int size = 1;
        while ((value & ~0x7F) != 0) { size++; value >>>= 7; }
        return size;
    }

    private static int writeVarInt(byte[] target, int offset, int value) {
        while ((value & ~0x7F) != 0) {
            target[offset++] = (byte) ((value & 0x7F) | 0x80);
            value >>>= 7;
        }
        target[offset++] = (byte) value;
        return offset;
    }

    record VarIntRead(int value, int nextIndex) {
    }
}
