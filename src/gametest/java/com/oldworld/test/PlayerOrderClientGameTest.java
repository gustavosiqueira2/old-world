package com.oldworld.test;

import com.mojang.blaze3d.platform.InputConstants;
import com.oldworld.client.view.BuildingHighlight;
import com.oldworld.client.view.BuildingInfoPanel;
import com.oldworld.client.view.IsometricViewScreen;
import com.oldworld.core.construction.BlueprintLibrary;
import com.oldworld.core.construction.ConstructionSite;
import com.oldworld.core.village.BlockCoord;
import com.oldworld.core.village.Village;
import com.oldworld.network.CheckPlacementPayload;
import com.oldworld.network.OpenVillageViewPayload;
import com.oldworld.world.SiteFinder;
import com.oldworld.world.VillagePlanner;
import com.oldworld.world.VillageSavedData;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.List;

// TESTE AUTOMÁTICO (H6.4): a obra pedida pelo jogador.
//  1) O pedido vai pelo mesmo pacote da visão (CheckPlacementPayload com confirm) e vira obra "player".
//  2) Ela PASSA NA FRENTE da obra que a vila escolheu: fica antes na fila e paga o material primeiro
//     (a vila só tem material para uma obra: a padaria do jogador começa e a obra da vila espera).
//  3) O planejador leva o pedido em conta: não pede outra padaria.
//  4) Obra do jogador na fila pode ser cancelada pelo botão do painel de informações (print com a marca
//     "Pedida pelo jogador" e o que falta); a que já começou, não.
// Roda com: .\gradlew runClientGameTest -Ptests=PlayerOrder
public class PlayerOrderClientGameTest implements FabricClientGameTest {

    private static final String BAKERY = "oldworld:e_fac_bread";
    private static final String FIELD = "oldworld:e_fac_wheat_main";
    // Uma variação da casa: o pedido abaixo vai pelo botão "Casa" (grupo) com semente 0, que sorteia esta.
    private static final String HOUSE = "oldworld:e_house_1";

    @Override
    public void runTest(ClientGameTestContext context) {
        if (!GameTests.shouldRun(getClass())) {
            return;
        }
        try (TestSingleplayerContext world = context.worldBuilder().create()) {
            world.getConnection().waitForChunksRender();
            world.getServer().runCommand(GameTests.SPEED); // regra do projeto: testes sempre acelerados (500 ticks/s)
            world.getServer().runCommand("time set 1000");
            int y = world.getServer().computeOnServer(server ->
                    server.overworld().getHeight(Heightmap.Types.MOTION_BLOCKING, 0, 0));

            // Vila com 2 de workforce, material de construção para UMA obra só e uma obra da vila (o campo)
            // esperando material.
            int villageId = world.getServer().computeOnServer(server -> {
                ServerLevel level = server.overworld();
                VillageSavedData villages = VillageSavedData.get(server);
                Village village = villages.found("Pedido", "minecraft:overworld", 0, y, 0);
                villages.setAutoBuild(village, false);
                villages.setBaseWorkforce(village, 2);
                villages.addMaterial(village, BlueprintLibrary.get(BAKERY).orElseThrow().material());
                BlockCoord fieldSpot = SiteFinder.findSpot(level, village, BlueprintLibrary.get(FIELD).orElseThrow()).orElseThrow();
                villages.startConstruction(village, FIELD, fieldSpot, "work");
                return village.id();
            });

            // 1) O jogador pede a padaria pelo pacote da visão (o mesmo do clique de confirmar).
            int[] bakerySpot = world.getServer().computeOnServer(server -> {
                Village village = VillageSavedData.get(server).findById(villageId).orElseThrow();
                BlockCoord spot = SiteFinder.findSpot(server.overworld(), village, BlueprintLibrary.get(BAKERY).orElseThrow())
                        .orElseThrow();
                return new int[]{spot.x(), spot.z()};
            });
            context.runOnClient(client -> ClientPlayNetworking.send(
                    new CheckPlacementPayload(villageId, BAKERY, bakerySpot[0], bakerySpot[1], true)));
            world.getServer().waitFor(server -> village(server, villageId).sites().size() == 2, 100);

            // 2) A padaria do jogador ficou na FRENTE da fila e começou; o campo da vila espera.
            String queue = world.getServer().computeOnServer(server -> describe(village(server, villageId).sites()));
            System.out.println("[oldworld-test] queue after the player order: " + queue);
            check(queue.equals("[" + BAKERY + "(player,started), " + FIELD + "(work,queued)]"),
                    "the player's bakery should be first and started, got " + queue);

            // 3) O planejador: enquanto o campo espera material, não planeja nada (BUSY). Sem o campo,
            //    ele vê a padaria pedida como se já existisse e NÃO pede outra.
            String plans = world.getServer().computeOnServer(server -> {
                Village village = village(server, villageId);
                VillageSavedData villages = VillageSavedData.get(server);
                villages.setAutoBuild(village, true);
                VillagePlanner.Result busy = VillagePlanner.plan(server, village);
                village.removeSite(village.sites().get(1)); // tira o campo da vila
                VillagePlanner.Result after = VillagePlanner.plan(server, village);
                villages.setAutoBuild(village, false);
                return busy + " / " + after + " / " + describe(village.sites());
            });
            System.out.println("[oldworld-test] planner: " + plans);
            check(plans.startsWith("BUSY / "), "the planner should wait while a site lacks materials: " + plans);
            check(plans.indexOf(BAKERY) == plans.lastIndexOf(BAKERY), "the planner should not add another bakery: " + plans);
            // Tira o que o planejador criou (fica só a padaria do jogador).
            world.getServer().runOnServer(server -> {
                Village village = village(server, villageId);
                List.copyOf(village.sites()).stream().filter(s -> !s.isPlayerRequested()).forEach(village::removeSite);
            });

            // 4) Uma casa pedida pelo jogador, sem material: fica na fila e pode ser cancelada.
            int[] houseSpot = world.getServer().computeOnServer(server -> {
                Village village = village(server, villageId);
                BlockCoord spot = SiteFinder.findSpot(server.overworld(), village, BlueprintLibrary.get(HOUSE).orElseThrow())
                        .orElseThrow();
                return new int[]{spot.x(), spot.z()};
            });
            context.runOnClient(client -> ClientPlayNetworking.send(
                    new CheckPlacementPayload(villageId, "oldworld:e_house", houseSpot[0], houseSpot[1], true)));
            world.getServer().waitFor(server -> village(server, villageId).sites().size() == 2, 100);
            int[] house = world.getServer().computeOnServer(server -> {
                ConstructionSite site = village(server, villageId).sites().get(1);
                check(site.blueprintId().equals(HOUSE) && !site.started(), "the house should wait in line: " + describe(
                        village(server, villageId).sites()));
                // A padaria (já começou) NÃO pode ser cancelada.
                check(!VillageSavedData.get(server).cancelConstruction(village(server, villageId),
                        village(server, villageId).sites().get(0)), "a started site should not be cancelled");
                return new int[]{site.origin().x(), site.origin().y(), site.origin().z()};
            });

            OpenVillageViewPayload view = new OpenVillageViewPayload(villageId, "Pedido", 0, y, 0, 32);
            context.setScreen(() -> new IsometricViewScreen(view));
            context.waitFor(client -> BuildingHighlight.select(HOUSE, house[0], house[1], house[2]), 100);
            context.waitFor(client -> BuildingInfoPanel.info() != null && BuildingInfoPanel.canCancel(BuildingInfoPanel.info()), 100);
            context.runOnClient(client -> ((IsometricViewScreen) client.gui.screen()).toggleTasks());
            context.getInput().setCursorPos(2, 2);
            context.waitTicks(30); // as tarefas chegam do servidor
            context.takeScreenshot("player_order_panels");

            // Clique no botão "Cancelar obra".
            int[] button = context.computeOnClient(client -> BuildingInfoPanel.cancelButton());
            check(button != null, "the cancel button should be on the screen");
            double scale = context.computeOnClient(client -> client.getWindow().getGuiScale());
            context.getInput().setCursorPos((button[0] + button[2] / 2.0) * scale, (button[1] + button[3] / 2.0) * scale);
            context.waitTicks(3);
            context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
            world.getServer().waitFor(server -> village(server, villageId).sites().size() == 1, 100);
            String left = world.getServer().computeOnServer(server -> describe(village(server, villageId).sites()));
            System.out.println("[oldworld-test] after cancelling the house: " + left);
            check(left.equals("[" + BAKERY + "(player,started)]"), "only the bakery should be left, got " + left);
            context.setScreen(() -> null);
        }
    }

    private static Village village(net.minecraft.server.MinecraftServer server, int id) {
        return VillageSavedData.get(server).findById(id).orElseThrow();
    }

    // "[oldworld:e_fac_bread(player,started), ...]"
    private static String describe(List<ConstructionSite> sites) {
        return sites.stream()
                .map(s -> s.blueprintId() + "(" + s.reason() + "," + (s.started() ? "started" : "queued") + ")")
                .toList().toString();
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
