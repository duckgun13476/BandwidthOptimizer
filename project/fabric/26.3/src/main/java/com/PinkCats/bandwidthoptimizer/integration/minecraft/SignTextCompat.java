package com.PinkCats.bandwidthoptimizer.integration.minecraft;

import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.level.block.entity.SignTextSlot;

public final class SignTextCompat {
    private SignTextCompat() {}

    public static SignText withGlowingLines(SignText text, Component... lines) {
        SignText.Mutable mutable = text.asMutable();
        for (int index = 0; index < lines.length; index++) {
            mutable.setLine(index, lines[index]);
        }
        return mutable.setTextGlowing(true).asImmutable();
    }

    public static SignText get(SignBlockEntity sign, boolean front) {
        return sign.getText(front ? SignTextSlot.FRONT : SignTextSlot.BACK);
    }

    public static void set(SignBlockEntity sign, SignText text, boolean front) {
        sign.setText(text, front ? SignTextSlot.FRONT : SignTextSlot.BACK);
    }
}
