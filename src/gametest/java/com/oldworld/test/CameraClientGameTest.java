package com.oldworld.test;

import com.mojang.blaze3d.platform.InputConstants;
import com.oldworld.core.village.Village;
import com.oldworld.network.OpenVillageViewPayload;
import com.oldworld.world.VillageSavedData;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.levelgen.Heightmap;
import com.oldworld.client.view.IsometricViewScreen;

// TESTE AUTOMÁTICO: a câmera da visão da vila.
//  1) Segurar W anda com a câmera (para "cima" da tela) sem mudar o ângulo.
//  2) Segurar D anda para o lado.
//  3) Segurar E gira (o yaw muda), o pitch continua 45°.
// Roda com: .\gradlew runClientGameTest -Ptests=Camera
public class CameraClientGameTest implements FabricClientGameTest {

    @Override
    public void runTest(ClientGameTestContext context) {
        if (!GameTests.shouldRun(getClass())) {
            return;
        }
        try (TestSingleplayerContext world = context.worldBuilder().create()) {
            world.getConnection().waitForChunksRender();
            world.getServer().runCommand(GameTests.SPEED); // regra do projeto: testes sempre acelerados
            int y = world.getServer().computeOnServer(server ->
                    server.overworld().getHeight(Heightmap.Types.MOTION_BLOCKING, 0, 0));
            int villageId = world.getServer().computeOnServer(server -> {
                VillageSavedData villages = VillageSavedData.get(server);
                Village village = villages.found("Camera", "minecraft:overworld", 0, y, 0);
                villages.setAutoBuild(village, false);
                return village.id();
            });
            OpenVillageViewPayload view = new OpenVillageViewPayload(villageId, "Camera", 0, y, 0, 32);
            context.setScreen(() -> new IsometricViewScreen(view));
            context.waitTicks(5);
            double[] start = camera(context);

            hold(context, InputConstants.KEY_W);
            double[] afterW = camera(context);
            System.out.println("[oldworld-test] camera start " + text(start) + " after W " + text(afterW));
            // yaw 45: a frente é (-sen45, cos45) = -X e +Z.
            check(afterW[0] < start[0] - 1 && afterW[2] > start[2] + 1, "W should move forward");
            check(afterW[1] == start[1] && afterW[3] == start[3] && afterW[4] == start[4], "W should keep height and angle");

            hold(context, InputConstants.KEY_D);
            double[] afterD = camera(context);
            System.out.println("[oldworld-test] after D " + text(afterD));
            // direita com yaw 45: (-cos45, -sen45) = -X e -Z.
            check(afterD[0] < afterW[0] - 1 && afterD[2] < afterW[2] - 1, "D should move right");

            hold(context, InputConstants.KEY_E);
            double[] afterE = camera(context);
            System.out.println("[oldworld-test] after E " + text(afterE));
            check(afterE[3] > afterD[3] && afterE[4] == 45.0, "E should rotate and keep the pitch");
            context.takeScreenshot("camera_moved");
        }
    }

    private static void hold(ClientGameTestContext context, int key) {
        context.getInput().holdKey(key);
        context.waitTicks(10);
        context.getInput().releaseKey(key);
        context.waitTicks(2);
    }

    // {x, y, z, yaw, pitch} da câmera.
    private static double[] camera(ClientGameTestContext context) {
        return context.computeOnClient(client -> {
            Entity camera = client.getCameraEntity();
            return new double[]{camera.getX(), camera.getY(), camera.getZ(), camera.getYRot(), camera.getXRot()};
        });
    }

    private static String text(double[] values) {
        return String.format("%.1f %.1f %.1f yaw %.1f pitch %.1f", values[0], values[1], values[2], values[3], values[4]);
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
