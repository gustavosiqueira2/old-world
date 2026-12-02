package com.oldworld.test;

import com.mojang.blaze3d.platform.InputConstants;
import com.oldworld.client.view.BlueprintCatalog;
import com.oldworld.client.view.BuildMenu;
import com.oldworld.client.view.IsometricViewScreen;
import com.oldworld.client.view.PlacementMode;
import com.oldworld.core.village.Village;
import com.oldworld.network.BlueprintCatalogPayload;
import com.oldworld.network.CheckPlacementPayload;
import com.oldworld.network.OpenVillageViewPayload;
import com.oldworld.network.PlacementResultPayload;
import com.oldworld.world.ConstructionPlans;
import com.oldworld.world.VillageSavedData;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.Comparator;

// TESTE AUTOMÁTICO: colocar VÁRIAS construções segurando e arrastando o mouse.
//  1) Pelo pacote (como o soltar do arraste): uma área de 3 x 2 lotes da casa modular vira 6 obras coladas.
//  2) Na tela: escolhe a casa modular, segura o esquerdo, arrasta (o servidor responde com várias
//     construções na área, print "area_drag" com o retângulo no chão e os fantasmas), solta: as que cabem
//     viram obras e o modo fecha.
// Roda com: .\gradlew runClientGameTest -Ptests=AreaPlacement
public class AreaPlacementClientGameTest implements FabricClientGameTest {

    private static final String MODULAR = "oldworld:e_house_modular_tst";

    @Override
    public void runTest(ClientGameTestContext context) {
        if (!GameTests.shouldRun(getClass())) {
            return;
        }
        try (TestSingleplayerContext world = context.worldBuilder().create()) {
            world.getConnection().waitForChunksRender();
            world.getServer().runCommand(GameTests.SPEED); // regra do projeto: testes sempre acelerados (500 ticks/s)
            int y = world.getServer().computeOnServer(server ->
                    server.overworld().getHeight(Heightmap.Types.MOTION_BLOCKING, 0, 0));
            int villageId = world.getServer().computeOnServer(server -> {
                VillageSavedData villages = VillageSavedData.get(server);
                Village village = villages.found("Area", "minecraft:overworld", 0, y, 0);
                villages.setAutoBuild(village, false);
                return village.id();
            });
            int[] size = world.getServer().computeOnServer(server -> {
                var plan = ConstructionPlans.get(server, MODULAR).orElseThrow();
                return new int[]{plan.size().getX(), plan.size().getZ()};
            });
            int w = size[0];
            int d = size[1];

            // 1) Área de 3 x 2 lotes, começando em (8, 8): o canto final é o da 3ª coluna e 2ª linha.
            context.runOnClient(client -> ClientPlayNetworking.send(
                    new CheckPlacementPayload(villageId, MODULAR, 8, 8, 8 + 2 * w, 8 + d, true)));
            world.getServer().waitFor(server -> village(server, villageId).sites().size() == 6, 100);
            String sites = world.getServer().computeOnServer(server -> village(server, villageId).sites().stream()
                    .sorted(Comparator.comparingInt((com.oldworld.core.construction.ConstructionSite s) -> s.origin().z())
                            .thenComparingInt(s -> s.origin().x()))
                    .map(s -> s.origin().x() + "," + s.origin().z()).toList().toString());
            System.out.println("[oldworld-test] area 3x2: " + sites);
            String expected = "[8,8, " + (8 + w) + ",8, " + (8 + 2 * w) + ",8, 8," + (8 + d) + ", " + (8 + w) + ","
                    + (8 + d) + ", " + (8 + 2 * w) + "," + (8 + d) + "]";
            check(sites.equals(expected), "expected " + expected + ", got " + sites);

            // 2) Na tela, com o mouse de verdade.
            OpenVillageViewPayload view = new OpenVillageViewPayload(villageId, "Area", 0, y, 0, Village.DEFAULT_RADIUS);
            context.setScreen(() -> new IsometricViewScreen(view));
            context.waitTicks(10);
            context.runOnClient(client -> ((IsometricViewScreen) client.gui.screen()).toggleBuildGroup(BuildMenu.GROUP_BUILD));
            context.waitFor(client -> BlueprintCatalog.received(villageId), 100);
            context.waitTicks(5); // a barra redesenha com os botões das plantas
            int[] window = context.computeOnClient(client ->
                    new int[]{client.getWindow().getWidth(), client.getWindow().getHeight()});
            GameTests.pointBuildButton(context, MODULAR, true);
            check(context.computeOnClient(client -> MODULAR.equals(PlacementMode.blueprintId())),
                    "clicking the modular house should start placing it");

            // Segura num canto da tela (lado oposto às 6 obras) e arrasta.
            context.getInput().setCursorPos(window[0] * 0.25, window[1] * 0.35);
            context.waitTicks(5);
            context.getInput().holdMouse(InputConstants.MOUSE_BUTTON_LEFT);
            context.waitTicks(3);
            context.getInput().setCursorPos(window[0] * 0.42, window[1] * 0.55);
            context.waitFor(client -> PlacementMode.dragging() && PlacementMode.result() != null
                    && PlacementMode.result().tiles().size() > 1, 100);
            PlacementResultPayload dragged = context.computeOnClient(client -> PlacementMode.result());
            System.out.println("[oldworld-test] dragging: " + dragged.tiles().size() + " lots, " + dragged.okCount()
                    + " fit, area " + dragged.minX() + "," + dragged.minZ() + " -> " + dragged.maxX() + "," + dragged.maxZ());
            context.takeScreenshot("area_drag");

            // Solta: as que cabem viram obras e o modo fecha.
            context.getInput().releaseMouse(InputConstants.MOUSE_BUTTON_LEFT);
            int expectedTotal = 6 + dragged.okCount();
            world.getServer().waitFor(server -> village(server, villageId).sites().size() == expectedTotal, 100);
            context.waitFor(client -> !PlacementMode.active(), 40);
            System.out.println("[oldworld-test] after release: " + expectedTotal + " sites");
            context.waitTicks(20);
            context.takeScreenshot("area_placed");
            context.setScreen(() -> null);
        }
    }

    private static Village village(MinecraftServer server, int id) {
        return VillageSavedData.get(server).findById(id).orElseThrow();
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
