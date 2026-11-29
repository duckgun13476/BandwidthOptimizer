package com.PinkCats.bandwidthoptimizer.networkprobe;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;

record ProbeTestTranslation(String key, Object[] arguments) {
    static ProbeTestTranslation read(Component component) {
        return component.getContents() instanceof TranslatableContents translation
                ? new ProbeTestTranslation(translation.getKey(), translation.getArgs())
                : null;
    }
}
