package com.PinkCats.bandwidthoptimizer.integration.sable;

import com.PinkCats.bandwidthoptimizer.integration.minecraft.ServerPlayerLevelCompat;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.lang.reflect.Method;

/** Plot storage coordinates cannot be compared with a world-space view direction. */
public final class SablePlotBounds {
    private static final Access ACCESS = lookup();

    private SablePlotBounds() {}

    public static boolean mustSend(ServerPlayer player, int chunkX, int chunkZ) {
        if (ACCESS == null) {
            return false;
        }
        if (ACCESS.container() == null) {
            return true;
        }
        try {
            ServerLevel level = ServerPlayerLevelCompat.serverLevel(player);
            Object container = ACCESS.container().invoke(null, level);
            // Only reads the grid bounds. Never fetch a chunk or a mutable plot on Netty.
            return container == null || (boolean) ACCESS.inBounds().invoke(container, chunkX, chunkZ);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
            return true;
        }
    }

    private static Access lookup() {
        try {
            Class<?> type = Class.forName("dev.ryanhcode.sable.api.sublevel.SubLevelContainer",
                    false, SablePlotBounds.class.getClassLoader());
            return new Access(type.getMethod("getContainer", ServerLevel.class),
                    type.getMethod("inBounds", int.class, int.class));
        } catch (ClassNotFoundException absent) {
            return null;
        } catch (NoSuchMethodException | RuntimeException | LinkageError incompatible) {
            return new Access(null, null);
        }
    }

    private record Access(Method container, Method inBounds) {}
}
