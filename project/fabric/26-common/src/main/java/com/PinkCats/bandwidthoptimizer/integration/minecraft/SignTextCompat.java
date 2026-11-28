package com.PinkCats.bandwidthoptimizer.integration.minecraft;

import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;

public final class SignTextCompat {
    private SignTextCompat() {}

    public static SignText withGlowingLines(SignText text, Component... lines) {
        for (int index = 0; index < lines.length; index++) {
            text = text.setMessage(index, lines[index]);
        }
        return text.setHasGlowingText(true);
    }

    public static SignText get(SignBlockEntity sign, boolean front) {
        return front ? sign.getFrontText() : sign.getBackText();
    }

    public static void set(SignBlockEntity sign, SignText text, boolean front) {
        sign.setText(text, front);
    }
}
