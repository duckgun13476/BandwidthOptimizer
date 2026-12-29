package com.PinkCats.bandwidthoptimizer.client.hud;

import com.PinkCats.bandwidthoptimizer.Bandwidthoptimizer;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiComponent;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderGameOverlayEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = Bandwidthoptimizer.MODID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class BandwidthOptimizerHudOverlay {

    private BandwidthOptimizerHudOverlay() {}

    @SubscribeEvent
    public static void onLoggingIn(ClientPlayerNetworkEvent.LoggedInEvent event) {
        BandwidthOptimizerHudOverlayCore.onLoggingIn();
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggedOutEvent event) {
        BandwidthOptimizerHudOverlayCore.onLoggingOut("forge_1182_client_logging_out");
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void render(RenderGameOverlayEvent.Post event) {
        if (event.getType() != RenderGameOverlayEvent.ElementType.ALL) {
            return;
        }

        Minecraft minecraft = Minecraft.getInstance();
        if (!BandwidthOptimizerHudOverlayCore.shouldRender(minecraft)) {
            return;
        }

        BandwidthOptimizerHudOverlayCore.CachedHud hud = BandwidthOptimizerHudOverlayCore.currentHud(minecraft);
        if (hud.lines().isEmpty()) {
            return;
        }

        PoseStack poseStack = event.getMatrixStack();

        RenderSystem.enableBlend();
        poseStack.pushPose();
        try {
            poseStack.translate(0, 0, BandwidthOptimizerHudOverlayCore.PANEL_Z);
            GuiComponent.fill(poseStack, 0, 0, hud.boxWidth(), hud.boxHeight(), BandwidthOptimizerHudOverlayCore.PANEL_BACKGROUND);
            GuiComponent.fill(poseStack, 0, 0, hud.boxWidth(), 1, 0xFF66D9EF);
            for (int index = 0; index < hud.lines().size(); index++) {
                String line = hud.lines().get(index);
                minecraft.font.draw(poseStack, line, 5, 4 + index * hud.lineHeight(), BandwidthOptimizerHudOverlayCore.hudLineColor(line));
            }
        } finally {
            poseStack.popPose();
        }
    }

    public static boolean isEnabled() {
        return BandwidthOptimizerHudOverlayCore.isEnabled();
    }

    public static void setEnabled(boolean enabled) {
        BandwidthOptimizerHudOverlayCore.setEnabled(enabled);
    }
}
