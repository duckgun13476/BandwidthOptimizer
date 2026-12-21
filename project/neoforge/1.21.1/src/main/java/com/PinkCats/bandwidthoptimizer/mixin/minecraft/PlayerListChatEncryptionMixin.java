package com.PinkCats.bandwidthoptimizer.mixin.minecraft;

import com.PinkCats.bandwidthoptimizer.chat.ChatEncryption;
import net.minecraft.network.Connection;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.players.PlayerList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PlayerList.class)
abstract class PlayerListChatEncryptionMixin {
    @Inject(method = "placeNewPlayer", at = @At("HEAD"))
    private void bandwidthoptimizer$requireChatEncryption(Connection connection, ServerPlayer player,
                                                         CommonListenerCookie cookie, CallbackInfo ci) {
        ChatEncryption.requireForPlayer(connection);
    }
}
