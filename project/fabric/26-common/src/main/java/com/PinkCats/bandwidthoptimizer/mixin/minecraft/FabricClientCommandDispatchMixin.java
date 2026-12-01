package com.PinkCats.bandwidthoptimizer.mixin.minecraft;

import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Group;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(targets = "net.fabricmc.fabric.impl.command.client.ClientCommandInternals", remap = false)
public abstract class FabricClientCommandDispatchMixin {
    @Group(name = "bo$clientCommandDispatch", min = 1)
    @Inject(method = "executeCommand(Ljava/lang/String;)Z", at = @At("HEAD"), cancellable = true, require = 0)
    private static void bo$deferServerCommand(String command, CallbackInfoReturnable<Boolean> cir) {
        bo$deferUnownedBranch(command, cir);
    }

    @Group(name = "bo$clientCommandDispatch", min = 1)
    @Inject(
            method = "executeCommand(Ljava/lang/String;Lnet/fabricmc/fabric/api/client/command/v2/FabricClientCommandSource;"
                    + "Lnet/fabricmc/fabric/api/client/command/v2/FabricClientCommandSource;)Z",
            at = @At("HEAD"), cancellable = true, require = 0
    )
    private static void bo$deferServerCommandWithConfirmation(
            String command, FabricClientCommandSource source, FabricClientCommandSource restrictedSource,
            CallbackInfoReturnable<Boolean> cir
    ) {
        bo$deferUnownedBranch(command, cir);
    }

    @Unique
    private static void bo$deferUnownedBranch(String command, CallbackInfoReturnable<Boolean> cir) {
        String root = "bandwidthoptimizer";
        int branchStart = root.length() + 1;
        if (!command.startsWith(root + " ") || command.length() <= branchStart) {
            return;
        }

        var dispatcher = ClientCommands.getActiveDispatcher();
        var clientRoot = dispatcher == null ? null : dispatcher.getRoot().getChild(root);
        if (clientRoot == null) {
            return;
        }
        int branchEnd = command.indexOf(' ', branchStart);
        String branch = branchEnd < 0 ? command.substring(branchStart) : command.substring(branchStart, branchEnd);
        if (clientRoot.getChild(branch) == null) {
            cir.setReturnValue(false);
        }
    }
}
