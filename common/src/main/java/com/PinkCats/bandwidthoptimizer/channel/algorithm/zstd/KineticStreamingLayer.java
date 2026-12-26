package com.PinkCats.bandwidthoptimizer.channel.algorithm.zstd;

import com.PinkCats.bandwidthoptimizer.channel.algorithm.TransportLayer;

import java.nio.ByteBuffer;
import java.util.Arrays;


/** Synchronously borrows input; framing/workspaces and returned bytes own their storage. */
public final class KineticStreamingLayer implements TransportLayer, AutoCloseable {

    private static final int DIRECT_BUFFER_BYTES = 64 * 1024;

    private final int compressionLevel;
    private final FrameTermination frameTermination;
    private final ZstdRuntimeBridge.Context zstdContext;
    private static final int MAX_RETAINED_BYTES = 256 * 1024;
    private static final byte[] EMPTY = new byte[0];

    private final byte[] header = new byte[11]; // Two VarInts and the single-packet count.
    private byte[] output = EMPTY;
    private int outputSize;
    private ByteBuffer sourceWorkspace;
    private ByteBuffer targetWorkspace;

    public KineticStreamingLayer(int compressionLevel) {
        this(compressionLevel, FrameTermination.END);
    }

    // The default keeps each carrier independently decodable.
    public KineticStreamingLayer(int compressionLevel, FrameTermination frameTermination) {
        this.compressionLevel = compressionLevel;
        this.frameTermination = frameTermination == null ? FrameTermination.END : frameTermination;
        this.zstdContext = ZstdRuntimeBridge.createContext(compressionLevel);
    }

    @Override
    public byte[] encode(byte[] inputBytes) {
        byte[] input = bytesOrEmpty(inputBytes);
        ChannelStreamingPacketCodec.framedPacketLength(input.length);
        int headerLength = ChannelStreamingPacketCodec.writeFramedPacketHeader(header, input.length);
        try {
            compressStreaming(input, headerLength);
            return Arrays.copyOf(output, outputSize);
        } finally {
            releaseOutput();
        }
    }

    @Override
    public byte[] decode(byte[] inputBytes) {
        try {
            decompressStreaming(bytesOrEmpty(inputBytes));
            // One carrier must contain exactly one frame. Never read stale workspace capacity.
            return ChannelStreamingPacketCodec.decodeFramedPacket(output, outputSize);
        } catch (RuntimeException exception) {
            reset();
            throw exception;
        } finally {
            releaseOutput();
        }
    }

    @Override
    public void reset() {
        this.zstdContext.reset(this.compressionLevel);
        releaseOutput();
    }

    @Override
    public void close() {
        output = EMPTY;
        outputSize = 0;
        this.zstdContext.close();
    }

    private void releaseOutput() {
        outputSize = 0;
        if (output.length > MAX_RETAINED_BYTES) {
            output = EMPTY;
        }
    }

    private void compressStreaming(byte[] inputBytes, int headerLength) {
        ByteBuffer sourceBuffer = sourceWorkspace();
        ByteBuffer targetBuffer = targetWorkspace();
        sourceBuffer.clear();
        sourceBuffer.put(header, 0, headerLength);
        int inputOffset = Math.min(sourceBuffer.remaining(), inputBytes.length);
        sourceBuffer.put(inputBytes, 0, inputOffset);
        sourceBuffer.flip();

        while (inputOffset < inputBytes.length || sourceBuffer.hasRemaining()) {
            if (!sourceBuffer.hasRemaining()) {
                inputOffset = refillSourceBuffer(sourceBuffer, inputBytes, inputOffset);
            }
            targetBuffer.clear();
            this.zstdContext.compressDirectByteBufferStream(
                    targetBuffer,
                    sourceBuffer,
                    ZstdRuntimeBridge.StreamDirective.CONTINUE
            );
            appendOutput(targetBuffer);
        }

        clearToEmpty(sourceBuffer);
        while (true) {
            targetBuffer.clear();
            boolean flushed = this.zstdContext.compressDirectByteBufferStream(
                    targetBuffer,
                    sourceBuffer,
                    this.frameTermination == FrameTermination.FLUSH
                            ? ZstdRuntimeBridge.StreamDirective.FLUSH
                            : ZstdRuntimeBridge.StreamDirective.END
            );
            appendOutput(targetBuffer);
            if (flushed) {
                break;
            }
        }
    }

    // This function inflates one transport body into newly produced clear-text bytes.
    private void decompressStreaming(byte[] inputBytes) {
        ByteBuffer sourceBuffer = sourceWorkspace();
        ByteBuffer targetBuffer = targetWorkspace();
        int inputOffset = 0;
        clearToEmpty(sourceBuffer);

        while (inputOffset < inputBytes.length || sourceBuffer.hasRemaining()) {
            if (!sourceBuffer.hasRemaining()) {
                inputOffset = refillSourceBuffer(sourceBuffer, inputBytes, inputOffset);
            }
            targetBuffer.clear();
            this.zstdContext.decompressDirectByteBufferStream(targetBuffer, sourceBuffer);
            int writtenBytes = targetBuffer.position();
            appendOutput(targetBuffer);
            ensureDecodedSizeWithinLimit();
            // A full direct output buffer can leave decoded bytes pending after input is consumed.
            while (inputOffset >= inputBytes.length
                    && !sourceBuffer.hasRemaining()
                    && writtenBytes == DIRECT_BUFFER_BYTES) {
                targetBuffer.clear();
                this.zstdContext.decompressDirectByteBufferStream(targetBuffer, sourceBuffer);
                writtenBytes = targetBuffer.position();
                if (writtenBytes == 0) {
                    break;
                }
                appendOutput(targetBuffer);
                ensureDecodedSizeWithinLimit();
            }
        }
    }

    private ByteBuffer sourceWorkspace() {
        if (this.sourceWorkspace == null) {
            this.sourceWorkspace = ByteBuffer.allocateDirect(DIRECT_BUFFER_BYTES);
        }
        return this.sourceWorkspace;
    }

    private ByteBuffer targetWorkspace() {
        if (this.targetWorkspace == null) {
            this.targetWorkspace = ByteBuffer.allocateDirect(DIRECT_BUFFER_BYTES);
        }
        return this.targetWorkspace;
    }

    private static int refillSourceBuffer(ByteBuffer sourceBuffer, byte[] inputBytes, int inputOffset) {
        sourceBuffer.clear();
        int copiedBytes = Math.min(sourceBuffer.remaining(), inputBytes.length - inputOffset);
        sourceBuffer.put(inputBytes, inputOffset, copiedBytes);
        sourceBuffer.flip();
        return inputOffset + copiedBytes;
    }

    private static void clearToEmpty(ByteBuffer buffer) {
        buffer.clear();
        buffer.limit(0);
    }

    int directWorkspaceBufferCountForTesting() {
        int count = 0;
        if (this.sourceWorkspace != null) {
            count++;
        }
        if (this.targetWorkspace != null) {
            count++;
        }
        return count;
    }

    int retainedOutputBytesForTesting() {
        return output.length;
    }

    private void ensureDecodedSizeWithinLimit() {
        if (outputSize > ChannelStreamingPacketCodec.MAX_DECODED_PACKET_BATCH_BYTES) {
            throw new IllegalStateException("Channel streaming decoded bytes out of range: " + outputSize);
        }
    }

    private void appendOutput(ByteBuffer buffer) {
        int bytes = buffer.position();
        if (bytes == 0) {
            return;
        }
        int required = Math.addExact(outputSize, bytes);
        if (required > output.length) {
            output = Arrays.copyOf(output, Math.max(required, output.length * 2));
        }
        buffer.flip();
        buffer.get(output, outputSize, bytes);
        outputSize = required;
    }

    // Framing/workspaces consume borrowed input synchronously and own their output.
    private static byte[] bytesOrEmpty(byte[] sourceBytes) {
        return sourceBytes == null ? EMPTY : sourceBytes;
    }

    public enum FrameTermination {
        END,
        FLUSH
    }
}
