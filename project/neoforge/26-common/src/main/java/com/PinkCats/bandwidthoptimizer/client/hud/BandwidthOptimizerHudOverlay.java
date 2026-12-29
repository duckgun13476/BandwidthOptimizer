package com.PinkCats.bandwidthoptimizer.client.hud;

import com.PinkCats.bandwidthoptimizer.Bandwidthoptimizer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;

@EventBusSubscriber(modid = Bandwidthoptimizer.MODID, value = Dist.CLIENT)
public final class BandwidthOptimizerHudOverlay {

    private static final int IDLE_INDICATOR_COLOR = 0xFFD166;

    private BandwidthOptimizerHudOverlay() {}

    @SubscribeEvent
    public static void onLoggingIn(ClientPlayerNetworkEvent.LoggingIn event) {
        BandwidthOptimizerHudOverlayCore.onLoggingIn();
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        BandwidthOptimizerHudOverlayCore.onLoggingOut("neoforge_client_logging_out");
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void render(RenderGuiEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (!BandwidthOptimizerHudOverlayCore.shouldRender(minecraft)) {
            String idleIndicator = BandwidthOptimizerHudOverlayCore.idleIndicator(minecraft);
            if (idleIndicator != null) {
                event.getGuiGraphics().textRenderer().accept(6, 6, coloredText(idleIndicator, IDLE_INDICATOR_COLOR));
            }
            return;
        }

        BandwidthOptimizerHudOverlayCore.CachedHud hud = BandwidthOptimizerHudOverlayCore.currentHud(minecraft);
        if (hud.lines().isEmpty()) {
            return;
        }

        GuiGraphicsExtractor guiGraphics = event.getGuiGraphics();
        guiGraphics.nextStratum();
        guiGraphics.fill(0, 0, hud.boxWidth(), hud.boxHeight(), BandwidthOptimizerHudOverlayCore.PANEL_BACKGROUND);
        guiGraphics.fill(0, 0, hud.boxWidth(), 1, 0xFF66D9EF);
        for (int index = 0; index < hud.lines().size(); index++) {
            String line = hud.lines().get(index);
            guiGraphics.textRenderer().accept(
                    5,
                    4 + index * hud.lineHeight(),
                    coloredText(line, BandwidthOptimizerHudOverlayCore.hudLineColor(line))
            );
        }
    }

    private static Component coloredText(String text, int color) {
        return Component.literal(text).withStyle(style -> style.withColor(color));
    }

    public static boolean isEnabled() {
        return BandwidthOptimizerHudOverlayCore.isEnabled();
    }

    public static void setEnabled(boolean enabled) {
        BandwidthOptimizerHudOverlayCore.setEnabled(enabled);
    }
}
