package com.PinkCats.bandwidthoptimizer.test;

import io.netty.channel.embedded.EmbeddedChannel;

import java.util.concurrent.TimeUnit;

public final class EmbeddedChannelTestClock {
    private EmbeddedChannelTestClock() {}

    public static void advance(EmbeddedChannel channel, long time, TimeUnit unit) {
        try {
            EmbeddedChannel.class.getMethod("advanceTimeBy", long.class, TimeUnit.class)
                    .invoke(channel, time, unit);
        } catch (NoSuchMethodException legacyNetty) {
            try {
                unit.sleep(time);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw new AssertionError("Interrupted while waiting for the legacy Netty clock", interrupted);
            }
        } catch (ReflectiveOperationException failure) {
            throw new AssertionError("Unable to advance the Netty test clock", failure);
        }
    }
}
