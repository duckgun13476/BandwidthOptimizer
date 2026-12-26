package com.PinkCats.bandwidthoptimizer.gate.integration.create;

import com.PinkCats.bandwidthoptimizer.integration.sable.SableDynamicStructureCompat;
import com.PinkCats.bandwidthoptimizer.integration.valkyrienskies.ValkyrienSkiesDynamicStructureCompat;
import net.minecraft.world.phys.Vec3;

import java.lang.reflect.Method;

public final class OptionalDynamicCompatAbsentRegressionMain {

    private OptionalDynamicCompatAbsentRegressionMain() {}

    public static void main(String[] args) throws Exception {
        require(!isClassPresent("dev.ryanhcode.sable.Sable"), "Sable is unexpectedly present in the bare test classpath");
        require(!isClassPresent("org.valkyrienskies.mod.common.IShipObjectWorldServerProvider"), "Valkyrien Skies is unexpectedly present in the bare test classpath");

        require(invokePrivateStatic("com.PinkCats.bandwidthoptimizer.integration.sable.SableDynamicStructureCompat", "projectOutMethod") == null,
                "Sable lazy lookup should stay empty when Sable is absent");
        require(invokePrivateStatic("com.PinkCats.bandwidthoptimizer.integration.valkyrienskies.ValkyrienSkiesDynamicStructureCompat", "serverBridge") == null,
                "Valkyrien Skies lazy lookup should stay empty when Valkyrien Skies is absent");

        Vec3 fallback = new Vec3(1.0D, 2.0D, 3.0D);
        SableDynamicStructureCompat.DynamicTarget sableTarget = SableDynamicStructureCompat.resolveTarget(null, null, fallback);
        require(sableTarget.target() == fallback && !sableTarget.transformed() && !sableTarget.forceImmediate(),
                "Sable absent target should be vanilla");

        ValkyrienSkiesDynamicStructureCompat.DynamicTarget valkyrienTarget =
                ValkyrienSkiesDynamicStructureCompat.resolveTarget(null, null, fallback);
        require(valkyrienTarget.target() == fallback && !valkyrienTarget.transformed() && !valkyrienTarget.forceImmediate(),
                "Valkyrien Skies absent target should be vanilla");

        for (String path : new String[] {
                "mechanical_piston",
                "windmill_bearing",
                "mechanical_bearing",
                "clockwork_bearing",
                "rope_pulley",
                "hose_pulley",
                "elevator_pulley",
                "gantry_shaft",
                "gantry_pinion",
                "cart_assembler",
                "contraption_controls",
                "belt",
                "display_link"
        }) {
            String type = "create:" + path;
            require(CreateGateTypePolicy.shouldGate(type), "Expected a gated Create block entity: " + type);
            require(CreateGateTypePolicy.allowLookDirectionForGatedUpdate(type, false),
                    "Normal updates should consider the player's view: " + type);
            require(CreateGateTypePolicy.allowLookDirectionForGatedUpdate(type, true) == path.equals("mechanical_piston"),
                    "Only visible pistons allow a look-based release during bootstrap: " + type);
        }

        var view = new CreateGateViewPolicy.ViewState(Vec3.ZERO, new Vec3(0.0D, 0.0D, 1.0D), 0.0D, 0.99D);
        Vec3 visible = new Vec3(0.0D, 0.0D, 20.0D);
        Vec3 offAxis = new Vec3(-20.0D, 0.0D, 20.0D);
        require(CreateGateViewPolicy.shouldSendImmediately(view, new Vec3[] {offAxis, visible}, true),
                "Create visibility gate should release when any block-entity corner enters view");
        require(!CreateGateViewPolicy.shouldSendImmediately(view, new Vec3[] {visible}, false),
                "Create bootstrap gate should not release from look direction alone");

        System.out.println("Optional dynamic compat absent regression matched");
    }

    private static Object invokePrivateStatic(String className, String methodName) throws Exception {
        Class<?> targetClass = Class.forName(className);
        Method method = targetClass.getDeclaredMethod(methodName);
        method.setAccessible(true);
        return method.invoke(null);
    }

    private static boolean isClassPresent(String className) {
        try {
            Class.forName(className);
            return true;
        } catch (ClassNotFoundException | LinkageError ignored) {
            return false;
        }
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new IllegalStateException(message);
        }
    }
}
