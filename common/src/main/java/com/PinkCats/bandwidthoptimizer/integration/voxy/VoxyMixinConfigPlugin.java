package com.PinkCats.bandwidthoptimizer.integration.voxy;

import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.MixinEnvironment;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;
import java.util.List;
import java.util.Set;

public class VoxyMixinConfigPlugin implements IMixinConfigPlugin {
    private static final String VOXY_RENDERER = "me/cortex/voxy/client/core/rendering/ChunkBoundRenderer.class";
    private static final List<String> CLIENT_MIXINS = List.of(
            "voxy.VoxyChunkBuildOutputMixin",
            "voxy.VoxyChunkBoundRendererMixin",
            "voxy.VoxyChunkPacketHandoffMixin",
            "voxy.VoxyRenderSectionMixin"
    );

    @Override
    public List<String> getMixins() {
        if (MixinEnvironment.getCurrentEnvironment().getSide() != MixinEnvironment.Side.CLIENT) {
            return List.of();
        }

        // Read the resource without loading the renderer or asking ModLauncher for its bytecode.
        return VoxyMixinConfigPlugin.class.getClassLoader().getResource(VOXY_RENDERER) != null
                ? clientMixins()
                : List.of();
    }

    protected List<String> clientMixins() {
        return CLIENT_MIXINS;
    }

    // NeoForge 26.2 and 26.3 omit the packet handoff mixin.
    public static final class WithoutPacketHandoff extends VoxyMixinConfigPlugin {
        @Override
        protected List<String> clientMixins() {
            return List.of(
                    "voxy.VoxyChunkBuildOutputMixin",
                    "voxy.VoxyChunkBoundRendererMixin",
                    "voxy.VoxyRenderSectionMixin"
            );
        }
    }

    @Override public void onLoad(String mixinPackage) {}
    @Override public String getRefMapperConfig() { return null; }
    @Override public boolean shouldApplyMixin(String targetClassName, String mixinClassName) { return true; }
    @Override public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {}
    @Override public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {}
    @Override public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {}
}
