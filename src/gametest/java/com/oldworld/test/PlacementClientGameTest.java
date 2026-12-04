package com.oldworld.test;

import com.mojang.blaze3d.platform.InputConstants;
import com.oldworld.client.view.BlueprintCatalog;
import com.oldworld.client.view.BuildMenu;
import com.oldworld.client.view.GhostRenderer;
import com.oldworld.client.view.IsometricViewScreen;
import com.oldworld.client.view.PlacementMode;
import com.oldworld.core.construction.Blueprint;
import com.oldworld.core.construction.BlueprintLibrary;
import com.oldworld.core.village.BlockCoord;
import com.oldworld.core.village.Village;
import com.oldworld.network.BlueprintCatalogPayload;
import com.oldworld.network.OpenVillageViewPayload;
import com.oldworld.network.PlacementResultPayload;
import com.oldworld.world.ConstructionPlans;
import com.oldworld.world.SiteFinder;
import com.oldworld.world.VillageSavedData;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.LinkedHashMap;
import java.util.Map;

// TESTE AUTOMÁTICO (H6.3): escolher o lugar de uma planta com o mouse.
//  1) As regras (SiteFinder.checkSpot, as mesmas da vila sozinha), lugar por lugar: livre, fora do raio,
//     perto de outra construção, na água e chão desnivelado.
//  2) Na tela: clicar numa planta do painel entra no modo posicionar; o fantasma fica vermelho no baú da
//     vila (em cima do marco) e branco num lugar livre (prints); confirmar no vermelho não aceita;
//     direito cancela e o painel volta; esquerdo num lugar branco é aceito e vira OBRA (H6.4), com o
//     fantasma dos blocos que faltam (prints site_ghost e site_ghost_half_built); ESC cancela.
// Roda com: .\gradlew runClientGameTest -Ptests=Placement
public class PlacementClientGameTest implements FabricClientGameTest {

    // O botão "Casa" (grupo de 6 variações, uma sorteada por lote) e uma variação para as contas de terreno.
    private static final String HOUSE = "oldworld:e_house";
    private static final String HOUSE_1 = "oldworld:e_house_1";
    private static final String BAKERY = "oldworld:e_fac_bread";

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

            // Vila de teste (sem construção automática) com uma padaria pronta em (10, 8).
            int villageId = world.getServer().computeOnServer(server -> {
                VillageSavedData villages = VillageSavedData.get(server);
                Village village = villages.found("Lugar", "minecraft:overworld", 0, y, 0);
                villages.setAutoBuild(village, false);
                // O baú da vila no centro (como o do marco): ninguém constrói em cima dele.
                villages.addChest(village, new BlockCoord(0, y, 0));
                return village.id();
            });
            // y + 1: a planta tem y_offset -1, então o canto fica em y. Dentro da vila, o build registra o prédio.
            world.getServer().runCommand("village build " + BAKERY + " 10 " + (y + 1) + " 8");
            // Uma lagoa (troca a grama por água) e uma coluna de pedra de 4 de altura (chão desnivelado).
            world.getServer().runCommand("fill -20 " + (y - 1) + " 8 -8 " + (y - 1) + " 18 minecraft:water");
            world.getServer().runCommand("fill -10 " + y + " -16 -8 " + (y + 3) + " -14 minecraft:stone");
            // O lugar "fora da vila" fica longe (raio 192): carrega aquele pedaço do mundo para o teste.
            world.getServer().runCommand("forceload add 160 -16 208 16");
            world.getConnection().waitForChunksRender();

            // 1) As regras, lugar por lugar (canto x, z da casa). A casa reserva também o espaço do nível 2
            //    (5 blocos para o x negativo), por isso a área vai de x-5 até x+10.
            Map<String, int[]> spots = new LinkedHashMap<>();
            spots.put("ok", new int[]{8, -20});
            spots.put("outside", new int[]{180, 0});      // raio 192, útil 184 (folga fixa de 8)
            spots.put("occupied", new int[]{12, 8});      // em cima da padaria
            spots.put("water", new int[]{-12, 9});
            spots.put("uneven", new int[]{-12, -18});     // a coluna de pedra fica dentro
            Map<String, String> got = world.getServer().computeOnServer(server -> {
                ServerLevel level = server.overworld();
                Village village = VillageSavedData.get(server).findById(villageId).orElseThrow();
                Blueprint house = BlueprintLibrary.get(HOUSE_1).orElseThrow();
                Map<String, String> results = new LinkedHashMap<>();
                spots.forEach((expected, corner) -> {
                    SiteFinder.Spot spot = SiteFinder.checkSpot(level, village, house, corner[0], corner[1]);
                    results.put(expected, spot.ok() ? "ok" : spot.problem());
                    if (expected.equals("ok") && spot.y() != y - 1) {
                        throw new AssertionError("the house corner should be at y " + (y - 1) + " (floor in the ground), got " + spot.y());
                    }
                });
                return results;
            });
            System.out.println("[oldworld-test] spot checks (expected=got): " + got);
            got.forEach((expected, actual) -> check(expected.equals(actual), "expected " + expected + ", got " + actual));

            // 2) Na tela.
            OpenVillageViewPayload view = new OpenVillageViewPayload(villageId, "Lugar", 0, y, 0, 32);
            context.setScreen(() -> new IsometricViewScreen(view));
            context.waitTicks(10);
            context.runOnClient(client -> ((IsometricViewScreen) client.gui.screen()).toggleBuildGroup(BuildMenu.GROUP_BUILD));
            context.waitFor(client -> BlueprintCatalog.received(villageId), 100);
            context.waitTicks(5);
            int[] window = context.computeOnClient(client ->
                    new int[]{client.getWindow().getWidth(), client.getWindow().getHeight()});

            // Clique no botão da casa na barra de construção: entra no modo posicionar.
            GameTests.pointBuildButton(context, HOUSE, true);
            check(context.computeOnClient(client -> HOUSE.equals(PlacementMode.blueprintId())),
                    "clicking the house should start placing it");

            // Mouse no centro da tela = o baú da vila: não pode construir em cima -> vermelho.
            context.getInput().setCursorPos(window[0] / 2.0, window[1] / 2.0);
            String centre = waitResult(context);
            System.out.println("[oldworld-test] at the marker: " + centre);
            check(centre.equals("occupied"), "the marker area should be red (occupied), got " + centre);
            context.takeScreenshot("placement_red");

            // Confirmar no vermelho: o servidor confere de novo e NÃO aceita (continua posicionando).
            context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
            context.waitTicks(5);
            check(context.computeOnClient(client -> PlacementMode.active()
                    && PlacementMode.result() != null && PlacementMode.result().confirm()
                    && !PlacementMode.result().ok()), "a red spot should not be accepted");

            // Procura um lugar verde andando com o mouse pela tela.
            double[] green = null;
            double[][] tries = {{0.5, 0.2}, {0.3, 0.3}, {0.7, 0.3}, {0.2, 0.5}, {0.8, 0.5}, {0.3, 0.75}, {0.7, 0.75},
                    {0.5, 0.85}, {0.15, 0.3}, {0.85, 0.3}};
            for (double[] t : tries) {
                context.getInput().setCursorPos(window[0] * t[0], window[1] * t[1]);
                String result = waitResult(context);
                System.out.println("[oldworld-test] at " + t[0] + "," + t[1] + ": " + result);
                if (result.equals("ok")) {
                    green = new double[]{window[0] * t[0], window[1] * t[1]};
                    break;
                }
            }
            check(green != null, "no green spot found on the screen");
            context.takeScreenshot("placement_ok");

            // Direito: cancela e volta para o painel da casa.
            context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_RIGHT);
            context.waitTicks(3);
            check(context.computeOnClient(client -> !PlacementMode.active()
                            && BuildMenu.GROUP_BUILD.equals(BuildMenu.openGroup())),
                    "right click should cancel and keep the build group open");

            // De novo, e agora confirma no lugar verde: aceito, o modo sai (o grupo continua aberto).
            GameTests.pointBuildButton(context, HOUSE, true);
            context.getInput().setCursorPos(green[0], green[1]);
            check(waitResult(context).equals("ok"), "the green spot should still be green");
            int[] chosen = context.computeOnClient(client -> {
                var shape = PlacementMode.result().shape();
                return new int[]{shape.x(), shape.y(), shape.z()};
            });
            // A casa sorteada que o fantasma mostra (uma das variações).
            String variant = context.computeOnClient(client -> PlacementMode.result().shape().blueprintId());
            check(variant.startsWith("oldworld:e_house_"), "the ghost should show a house variant, got " + variant);
            context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
            context.waitFor(client -> !PlacementMode.active(), 40);
            check(context.computeOnClient(client -> BuildMenu.GROUP_BUILD.equals(BuildMenu.openGroup())),
                    "an accepted place should keep the build group open");

            // H6.4: a obra foi criada no lugar escolhido (sem começar: a vila não tem material).
            String site = world.getServer().computeOnServer(server -> VillageSavedData.get(server).findById(villageId)
                    .orElseThrow().sites().stream()
                    .map(c -> c.blueprintId() + "@" + c.origin().x() + "," + c.origin().y() + "," + c.origin().z())
                    .findFirst().orElse("none"));
            System.out.println("[oldworld-test] site after confirming: " + site);
            check(site.equals(variant + "@" + chosen[0] + "," + chosen[1] + "," + chosen[2]),
                    "the confirmed place should become a construction site, got " + site);
            // O fantasma da obra aparece (o cliente recebe a obra com os blocos).
            context.waitFor(client -> GhostRenderer.ghostBlocks() > 0, 100);
            context.getInput().setCursorPos(2, 2); // mouse fora da construção (sem o contorno do destaque)
            context.waitTicks(5);
            context.takeScreenshot("site_ghost");

            // O construtor "colocou" as 3 camadas de baixo: o fantasma delas some e sobra o de cima.
            int before = context.computeOnClient(client -> GhostRenderer.ghostBlocks());
            world.getServer().runOnServer(server -> {
                ServerLevel level = server.overworld();
                ConstructionPlans.get(server, variant).orElseThrow().target().forEach((pos, state) -> {
                    if (pos.getY() <= 2 && !state.isAir()) {
                        level.setBlock(new BlockPos(chosen[0] + pos.getX(), chosen[1] + pos.getY(), chosen[2] + pos.getZ()),
                                state, Block.UPDATE_CLIENTS);
                    }
                });
            });
            context.waitTicks(10);
            int after = context.computeOnClient(client -> GhostRenderer.ghostBlocks());
            System.out.println("[oldworld-test] ghost blocks: " + before + " before, " + after + " after building 3 layers");
            check(after > 0 && after < before, "built blocks should leave the ghost: " + before + " -> " + after);
            context.takeScreenshot("site_ghost_half_built");

            // ESC também cancela (sem sair da visão).
            GameTests.pointBuildButton(context, HOUSE, true);
            check(context.computeOnClient(client -> PlacementMode.active()), "should be placing again");
            context.getInput().pressKey(InputConstants.KEY_ESCAPE);
            context.waitTicks(3);
            check(context.computeOnClient(client -> !PlacementMode.active()
                    && BuildMenu.GROUP_BUILD.equals(BuildMenu.openGroup())
                    && client.gui.screen() instanceof IsometricViewScreen), "ESC should cancel placing only");
            context.setScreen(() -> null);
        }
    }

    // Espera a resposta do servidor para a posição atual do mouse: "ok" ou o motivo.
    private static String waitResult(ClientGameTestContext context) {
        context.waitTicks(3); // o mouse andou: o cliente pergunta no próximo quadro
        context.waitFor(client -> PlacementMode.result() != null, 40);
        context.waitTicks(3); // pode ter chegado a resposta do lugar anterior; espera a do atual
        PlacementResultPayload result = context.computeOnClient(client -> PlacementMode.result());
        return result.ok() ? "ok" : result.problem();
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
