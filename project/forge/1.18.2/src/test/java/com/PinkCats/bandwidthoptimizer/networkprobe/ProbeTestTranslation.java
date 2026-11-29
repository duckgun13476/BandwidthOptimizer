package com.PinkCats.bandwidthoptimizer.networkprobe;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.TranslatableComponent;

record ProbeTestTranslation(String key, Object[] arguments) {
    static ProbeTestTranslation read(Component component) {
        return component instanceof TranslatableComponent translation
                ? new ProbeTestTranslation(translation.getKey(), translation.getArgs())
                : null;
    }
}
