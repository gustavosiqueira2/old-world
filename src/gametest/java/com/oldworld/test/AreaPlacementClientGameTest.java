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
import java.util.List;

// TESTE AUTOMÁTICO: colocar VÁRIAS construções segurando e arrastando o mouse.
//  1) Pelo pacote (como o soltar do arraste): uma área de 3 x 2 lotes da casa modular vira 6 obras coladas.
//  2) Na tela: escolhe a casa modular, segura o esquerdo, arrasta (o servidor responde com várias
//     construções na área, print "area_drag" com o retângulo no chão e os fantasmas), solta: as que cabem
//     viram obras e o modo fecha.
// Roda com: .\gradlew runClientGameTest -Ptests=AreaPlacement
public class AreaPlacementClientGameTest implements FabricClientGameTest {

    // O botão "Casa" (grupo de 6 variações) e uma das variações (para o tamanho do lote; todas são 9x9).
    private static final String HOUSE = "oldworld:e_house";
    private static final String HOUSE_1 = "oldworld:e_house_1";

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
                var plan = ConstructionPlans.get(server, HOUSE_1).orElseThrow();
                return new int[]{plan.size().getX(), plan.size().getZ()};
            });
            int w = size[0];
            int d = size[1];

            // 1) Área de 3 x 2 lotes, começando em (8, 8): o canto final é o da 3ª coluna e 2ª linha.
            context.runOnClient(client -> ClientPlayNetworking.send(
                    new CheckPlacementPayload(villageId, HOUSE, 8, 8, 8 + 2 * w, 8 + d, true, "", 12345L)));
            world.getServer().waitFor(server -> village(server, villageId).sites().size() == 6, 100);
            String sites = world.getServer().computeOnServer(server -> village(server, villageId).sites().stream()
                    .sorted(Comparator.comparingInt((com.oldworld.core.construction.ConstructionSite s) -> s.origin().z())
                            .thenComparingInt(s -> s.origin().x()))
                    .map(s -> s.origin().x() + "," + s.origin().z()).toList().toString());
            System.out.println("[oldworld-test] area 3x2: " + sites);
            String expected = "[8,8, " + (8 + w) + ",8, " + (8 + 2 * w) + ",8, 8," + (8 + d) + ", " + (8 + w) + ","
                    + (8 + d) + ", " + (8 + 2 * w) + "," + (8 + d) + "]";
            check(sites.equals(expected), "expected " + expected + ", got " + sites);
            // VARIAÇÕES: cada lote ganhou uma casa sorteada; em 6 lotes tem que aparecer mais de um modelo.
            List<String> models = world.getServer().computeOnServer(server -> village(server, villageId).sites().stream()
                    .map(s -> s.blueprintId()).distinct().sorted().toList());
            System.out.println("[oldworld-test] area 3x2 models: " + models);
            check(models.size() > 1 && models.stream().allMatch(id -> id.startsWith("oldworld:e_house_")),
                    "the 6 lots should get different house variants, got " + models);
            // SEM REPETIR: na grade 3x2, cada linha tem 3 casas diferentes e cada coluna 2 diferentes.
            List<String> grid = world.getServer().computeOnServer(server -> village(server, villageId).sites().stream()
                    .sorted(Comparator.comparingInt((com.oldworld.core.construction.ConstructionSite s) -> s.origin().z())
                            .thenComparingInt(s -> s.origin().x()))
                    .map(s -> s.blueprintId()).toList());
            System.out.println("[oldworld-test] area 3x2 grid: " + grid);
            check(grid.subList(0, 3).stream().distinct().count() == 3 && grid.subList(3, 6).stream().distinct().count() == 3
                            && !grid.get(0).equals(grid.get(3)) && !grid.get(1).equals(grid.get(4))
                            && !grid.get(2).equals(grid.get(5)),
                    "a house should not repeat in the next 2 lots, got " + grid);

            // 2) Na tela, com o mouse de verdade.
            OpenVillageViewPayload view = new OpenVillageViewPayload(villageId, "Area", 0, y, 0, Village.DEFAULT_RADIUS);
            context.setScreen(() -> new IsometricViewScreen(view));
            context.waitTicks(10);
            context.runOnClient(client -> ((IsometricViewScreen) client.gui.screen()).toggleBuildGroup(BuildMenu.GROUP_BUILD));
            context.waitFor(client -> BlueprintCatalog.received(villageId), 100);
            context.waitTicks(5); // a barra redesenha com os botões das plantas
            int[] window = context.computeOnClient(client ->
                    new int[]{client.getWindow().getWidth(), client.getWindow().getHeight()});
            GameTests.pointBuildButton(context, HOUSE, true);
            check(context.computeOnClient(client -> HOUSE.equals(PlacementMode.blueprintId())),
                    "clicking the house should start placing it");

            // Segura em cima do chão, na parte de baixo da tela (longe das 6 obras), e arrasta.
            // (A câmera da visão mudou: o canto antigo, 0.25 x 0.35, caía no céu e o arraste nem começava.)
            context.getInput().setCursorPos(window[0] * 0.40, window[1] * 0.75);
            context.waitFor(client -> PlacementMode.result() != null, 100); // o fantasma apareceu no chão
            context.getInput().holdMouse(InputConstants.MOUSE_BUTTON_LEFT);
            context.waitTicks(3);
            context.getInput().setCursorPos(window[0] * 0.55, window[1] * 0.85);
            context.waitFor(client -> PlacementMode.dragging() && PlacementMode.result() != null
                    && PlacementMode.result().tiles().size() > 1, 100);
            PlacementResultPayload dragged = context.computeOnClient(client -> PlacementMode.result());
            System.out.println("[oldworld-test] dragging: " + dragged.tiles().size() + " lots, " + dragged.okCount()
                    + " fit, area " + dragged.minX() + "," + dragged.minZ() + " -> " + dragged.maxX() + "," + dragged.maxZ());
            context.takeScreenshot("area_drag");

            // Solta: as que cabem viram obras e o modo fecha.
            // O fantasma de cada lote (que casa, onde) para comparar com as obras criadas.
            List<String> ghosts = dragged.tiles().stream().filter(PlacementResultPayload.Tile::ok)
                    .map(t -> t.shape().blueprintId() + "@" + t.shape().x() + "," + t.shape().z()).sorted().toList();
            context.getInput().releaseMouse(InputConstants.MOUSE_BUTTON_LEFT);
            int expectedTotal = 6 + dragged.okCount();
            world.getServer().waitFor(server -> village(server, villageId).sites().size() == expectedTotal, 100);
            // A obra de cada lote é a MESMA casa que o fantasma mostrava ali (o sorteio não muda no clique).
            List<String> built = world.getServer().computeOnServer(server -> village(server, villageId).sites().stream()
                    .skip(6).map(s -> s.blueprintId() + "@" + s.origin().x() + "," + s.origin().z()).sorted().toList());
            System.out.println("[oldworld-test] ghosts " + ghosts + " -> built " + built);
            check(built.equals(ghosts), "the built houses should match the ghosts: " + ghosts + " vs " + built);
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
