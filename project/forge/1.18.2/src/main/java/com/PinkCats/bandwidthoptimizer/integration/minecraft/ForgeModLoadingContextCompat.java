package com.PinkCats.bandwidthoptimizer.integration.minecraft;

import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.config.ModConfig;

public final class ForgeModLoadingContextCompat {
    private ForgeModLoadingContextCompat() {}

    public static ModLoadingContext getCurrentModLoadingContext() {
        return ModLoadingContext.get();
    }

    public static void registerConfig(ModLoadingContext context, ModConfig.Type type, ForgeConfigSpec spec) {
        context.registerConfig(type, spec);
    }
}
