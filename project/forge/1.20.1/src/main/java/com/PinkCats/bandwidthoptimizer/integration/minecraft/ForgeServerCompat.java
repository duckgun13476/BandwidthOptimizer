package com.PinkCats.bandwidthoptimizer.integration.minecraft;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.MinecraftServer;
import net.minecraftforge.event.TickEvent;

public final class ForgeServerCompat {
    private ForgeServerCompat() {}

    public static MinecraftServer tickServer(TickEvent.ServerTickEvent event) {
        return event.getServer();
    }

    public static int performCommand(CommandSourceStack source, String command) {
        return source.getServer().getCommands().performPrefixedCommand(source, command);
    }
}
