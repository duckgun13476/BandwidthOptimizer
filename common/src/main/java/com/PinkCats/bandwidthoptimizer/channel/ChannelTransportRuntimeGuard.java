package com.PinkCats.bandwidthoptimizer.channel;

import com.PinkCats.bandwidthoptimizer.Bandwidthoptimizer;
import com.PinkCats.bandwidthoptimizer.Config;
import com.PinkCats.bandwidthoptimizer.connection.ConnectionDisconnectClassifier;
import com.PinkCats.bandwidthoptimizer.channel.algorithm.ChannelTransportLayerRuntimeConfig;
import com.PinkCats.bandwidthoptimizer.channel.algorithm.zstd.EmbeddedZstdResourceCorruptionException;
import io.netty.channel.Channel;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;

import static com.PinkCats.bandwidthoptimizer.channel.math.format.ratioText;


public final class ChannelTransportRuntimeGuard {

    private enum State { UNINITIALIZED, DISABLED, AVAILABLE, FAILED }
    private static volatile State state = State.UNINITIALIZED;
    private static volatile String unavailableReason = "not initialized";


    private ChannelTransportRuntimeGuard() {}

    // Guard for Channel
    public static synchronized void initialize() {
        if (state != State.UNINITIALIZED) {
            return;
        }

        if (!isTransportEnabled()) {
            unavailableReason = "disabled by runtime property";
            state = State.DISABLED;
            Bandwidthoptimizer.LOGGER.info("[Transport] Runtime disabled by property.");
            return;
        }
        try {
            byte[] probeBytes = "bandwidthoptimizer-zstd-probe".getBytes(StandardCharsets.US_ASCII);
            try (ChannelTransportSession probeSession = new ChannelTransportSession()) {
                byte[] encodedBytes = probeSession.encodeSinglePacket(probeBytes);
                byte[] restoredBytes = probeSession.decodeSinglePacket(encodedBytes);
                if (!Arrays.equals(probeBytes, restoredBytes)) {
                    throw new IllegalStateException("Probe round trip mismatch");
                }

                Bandwidthoptimizer.LOGGER.info(
                        "[Transport] Runtime ready. algorithmId={}, mapEnabled={}, zstdEnabled={}, probeRawBytes={}, probeTransportBodyBytes={}, ratio={}",
                        probeSession.algorithmId(),
                        ChannelTransportLayerRuntimeConfig.isMappingEnabled(),
                        ChannelTransportLayerRuntimeConfig.isZstdEnabled(),
                        probeBytes.length,
                        encodedBytes.length,
                        ratioText(encodedBytes.length, probeBytes.length)
                );
            }
            unavailableReason = "";
            state = State.AVAILABLE;
        } catch (Throwable throwable) {
            EmbeddedZstdResourceCorruptionException corruption =
                    EmbeddedZstdResourceCorruptionException.findCause(throwable);
            if (corruption != null) {
                unavailableReason = corruption.getMessage();
                throw corruption;
            }
            unavailableReason = TransportRuntimeFailureReason.describe(throwable);
            state = State.FAILED;
            Bandwidthoptimizer.LOGGER.warn(
                    "[Transport] Runtime unavailable, transparent transport disabled. algorithmId={}, reason={}",
                    ChannelTransportLayerRuntimeConfig.algorithmId(),
                    unavailableReason,
                    throwable
            );
        }
    }


    public static boolean isTransportAvailable() {
        if (state == State.UNINITIALIZED) {
            initialize();
        }
        return state == State.AVAILABLE;
    }

    public static boolean hasFailed() {
        if (state == State.UNINITIALIZED) initialize();
        return state == State.FAILED;
    }


    public static synchronized void disableTransport(String stageName, Throwable throwable) {
        if (state != State.AVAILABLE) {
            return;
        }

        unavailableReason = throwable.getClass().getSimpleName() + ": " + throwable.getMessage();
        state = State.FAILED;
        Bandwidthoptimizer.LOGGER.error(
                "[Transport] Disabled after runtime failure. stage={}, reason={}",
                stageName,
                unavailableReason,
                throwable
        );
    }

    public static void reportRuntimeFailure(String stageName, Throwable throwable) {
        Throwable failure = throwable == null
                ? new IllegalStateException("Unknown transport runtime failure")
                : throwable;
        Bandwidthoptimizer.LOGGER.error(
                "[Transport] Runtime failure on connection. stage={}, reason={}",
                stageName,
                failure.getClass().getSimpleName() + ": " + failure.getMessage(),
                failure
        );
    }

    public static void reportStreamingRecoveryFailure(
            String stageName,
            Channel channel,
            String flow,
            int epoch,
            int expectedSequence,
            int fallbackBatchCount,
            Throwable throwable
    ) {
        String detail = "flow=" + (flow == null ? "unknown" : flow)
                + ", channel=" + ChannelIdentity.shortText(channel)
                + ", epoch=" + epoch
                + ", expectedSequence=" + expectedSequence
                + ", fallbackBatches=" + fallbackBatchCount;
        IllegalStateException failure = new IllegalStateException(detail, throwable);
        ConnectionDisconnectClassifier.markBoInitiatedClose(channel, stageName, failure);
        reportRuntimeFailure(stageName, failure);
    }


    public static String unavailableReason() {
        if (state == State.UNINITIALIZED) {
            initialize();
        }
        return unavailableReason;
    }

    private static boolean isTransportEnabled() {
        return Boolean.parseBoolean(System.getProperty(
                Config.RuntimeProperty.Transport.ENABLED,
                Boolean.toString(Config.RuntimeProperty.Transport.DEFAULT_ENABLED)
        ));
    }

}
