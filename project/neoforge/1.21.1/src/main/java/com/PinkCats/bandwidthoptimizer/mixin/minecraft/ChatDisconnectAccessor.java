package com.PinkCats.bandwidthoptimizer.mixin.minecraft;

import net.minecraft.network.Connection;
import net.minecraft.network.DisconnectionDetails;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(Connection.class)
public interface ChatDisconnectAccessor {
    @Accessor("disconnectionDetails")
    void bandwidthoptimizer$setChatDisconnectReason(DisconnectionDetails details);
}
