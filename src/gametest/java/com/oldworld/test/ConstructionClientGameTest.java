package com.oldworld.test;

import com.oldworld.client.view.IsometricViewScreen;
import com.oldworld.core.construction.BlueprintLibrary;
import com.oldworld.core.construction.ConstructionSite;
import com.oldworld.core.village.Village;
import com.oldworld.network.OpenVillageViewPayload;
import com.oldworld.world.ConstructionPlans;
import com.oldworld.world.VillageSavedData;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.Heightmap;


// TESTE AUTOMÁTICO (H4.2 + logística): a obra NÃO COMEÇA sem 100% do material (o painel mostra o que
// falta); quando o material chega, o construtor pega no baú da vila, constrói e termina.
// Roda junto com os outros: .\gradlew runClientGameTest
public class ConstructionClientGameTest implements FabricClientGameTest {

    // Onde fica a casa (o canto) e o baú, em relação ao marco da vila de teste, que fica em (0, y, 0).
    private static final int HOUSE_X = 6;
    private static final int HOUSE_Z = 6;
    private static final BlockPos CHEST_OFFSET = new BlockPos(-3, 0, 0);

    private static final String HOUSE = "oldworld:e_house_modular_tst";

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
            BlockPos chestPos = CHEST_OFFSET.offset(0, y, 0);

            int cost = world.getServer().computeOnServer(server -> BlueprintLibrary.get(HOUSE).orElseThrow().material());
            System.out.println("[oldworld-test] house costs " + cost + " building material");

            // Vila de teste com 1 de workforce e SEM material de construção (a obra vai esperar).
            int villageId = world.getServer().computeOnServer(server -> {
                ServerLevel level = server.overworld();
                VillageSavedData villages = VillageSavedData.get(server);
                Village village = villages.found("Teste", "minecraft:overworld", 0, y, 0);
                // Sem construção automática (H4.5): o teste controla quais obras existem.
                villages.setAutoBuild(village, false);
                villages.setBaseWorkforce(village, 1);

                return village.id();
            });

            world.getServer().runCommand("time set 1000");
            // y + 1: a planta tem y_offset -1 (o piso desce um bloco), então o canto fica em y.
            world.getServer().runCommand("village construct " + HOUSE + " " + HOUSE_X + " " + (y + 1) + " " + HOUSE_Z);
            world.getServer().runCommand("tp @a " + (HOUSE_X + 3) + " " + (y + 6) + " " + (HOUSE_Z - 9) + " 0 30");
            world.getConnection().waitForChunksRender();

            // Sem material, a obra fica na fila SEM COMEÇAR. Acelera um pouco e confere que nada foi feito.
            world.getServer().waitFor(server -> VillageSavedData.get(server).findById(villageId)
                    .map(v -> !v.sites().isEmpty() && "queued".equals(v.sites().get(0).status())).orElse(false), 100);
            context.waitTicks(600); // 30 segundos de jogo: tempo de sobra para alguém (errado) começar
            world.getServer().runOnServer(server -> {
                var site = VillageSavedData.get(server).findById(villageId).orElseThrow().sites().get(0);
                System.out.println("[oldworld-test] queued, started=" + site.started() + " progress=" + site.progress()
                        + " missing: " + site.missing());
                if (site.started() || site.progress() != 0) {
                    throw new AssertionError("Construction started without all materials: progress " + site.progress());
                }
                if (!Integer.valueOf(cost).equals(site.missing().get(ConstructionSite.MISSING_MATERIAL))) {
                    throw new AssertionError("Expected " + cost + " material missing, got " + site.missing());
                }
            });

            // Print do painel de construções mostrando o rosto do construtor e o que falta.
            OpenVillageViewPayload view = new OpenVillageViewPayload(villageId, "Teste", 0, y, 0, 32);
            context.setScreen(() -> new IsometricViewScreen(view));
            context.waitTicks(5);
            context.runOnClient(client -> {
                IsometricViewScreen screen = (IsometricViewScreen) client.gui.screen();
                screen.toggleInventory();
                screen.toggleTasks();
            });
            context.waitTicks(40);
            context.takeScreenshot("panel_missing_materials");
            context.setScreen(() -> null);
            context.waitTicks(5);

            // O material chega: a obra começa (paga o material) e o construtor termina a casa sem buscar nada.
            world.getServer().runOnServer(server -> VillageSavedData.get(server).addMaterial(
                    VillageSavedData.get(server).findById(villageId).orElseThrow(), cost));
            world.getServer().waitFor(server -> VillageSavedData.get(server).findById(villageId)
                    .map(v -> v.sites().isEmpty()).orElse(false), 6000);

            // Confere: a casa está completa E a vila gastou exatamente o material da casa.
            world.getServer().runOnServer(server -> {
                ServerLevel level = server.overworld();
                ConstructionPlans.Plan plan = ConstructionPlans.get(server, HOUSE).orElseThrow();
                int wrong = GameTests.wrongBlocks(level, plan, new BlockPos(HOUSE_X, y, HOUSE_Z));
                int left = VillageSavedData.get(server).findById(villageId).orElseThrow().material();
                System.out.println("[oldworld-test] construction finished, wrong blocks: " + wrong
                        + ", material left: " + left);
                if (wrong != 0) {
                    throw new AssertionError("House was not built correctly: " + wrong + " wrong blocks");
                }
                if (left != 0) {
                    throw new AssertionError("The site should have paid all the material, but " + left + " is left");
                }
            });
            world.getConnection().waitForChunksRender();
            context.waitTicks(20);
            context.takeScreenshot("construction_finished");
        }
    }
}
