package com.oldworld.test;

import com.oldworld.client.view.IsometricViewScreen;
import com.oldworld.core.need.NeedReport;
import com.oldworld.core.need.NeedStatus;
import com.oldworld.core.need.NeedType;
import com.oldworld.core.village.BlockCoord;
import com.oldworld.core.village.Village;
import com.oldworld.network.OpenVillageViewPayload;
import com.oldworld.world.VillageChestScanner;
import com.oldworld.world.VillageChests;
import com.oldworld.world.VillageNeeds;
import com.oldworld.world.VillageSavedData;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;


// TESTE AUTOMÁTICO (H5.1): a refeição do dia.
// 3 de workforce e só 2 pães no baú: no 1º dia ninguém come (o primeiro dia é por conta da casa);
// no 2º dia, na hora da reunião, comem os 2 pães, falta 1 e a vila fica COM FOME; a comida fica "faltando".
public class NeedsClientGameTest implements FabricClientGameTest {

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
            BlockPos chestPos = new BlockPos(-3, y, 0);

            world.getServer().runCommand("time set 1000");
            int villageId = world.getServer().computeOnServer(server -> {
                ServerLevel level = server.overworld();
                VillageSavedData villages = VillageSavedData.get(server);
                Village village = villages.found("Fome", "minecraft:overworld", 0, y, 0);
                villages.setAutoBuild(village, false);
                villages.setBaseWorkforce(village, 3);
                level.setBlockAndUpdate(chestPos, Blocks.CHEST.defaultBlockState());
                villages.addChest(village, new BlockCoord(chestPos.getX(), chestPos.getY(), chestPos.getZ()));
                VillageChests.put((Container) level.getBlockEntity(chestPos), Items.BREAD, 2);
                VillageChestScanner.scan(server, village);
                return village.id();
            });

            // Dia 0, hora da reunião: a vila acabou de nascer, então ainda não come.
            context.waitTicks(30);
            world.getServer().runCommand("time set 11100");
            context.waitTicks(30);
            world.getServer().runOnServer(server -> {
                Village village = VillageSavedData.get(server).findById(villageId).orElseThrow();
                NeedReport food = VillageNeeds.report(village, NeedType.FOOD);
                System.out.println("[oldworld-test] day 0: lastMealDay=" + village.lastMealDay() + " food=" + food);
                check(village.lastMealDay() == 0, "first day should be free, lastMealDay=" + village.lastMealDay());
                check(food.supply() == 2 && food.status() == NeedStatus.LOW, "expected 2 bread (low), got " + food);
            });

            // Dia 1, hora da reunião: come.
            world.getServer().runCommand("time add 24000");
            context.waitTicks(30);
            world.getServer().runOnServer(server -> {
                Village village = VillageSavedData.get(server).findById(villageId).orElseThrow();
                NeedReport food = VillageNeeds.report(village, NeedType.FOOD);
                System.out.println("[oldworld-test] day 1: lastMealDay=" + village.lastMealDay() + " food=" + food
                        + " hungry=" + village.hungry());
                check(village.lastMealDay() == 1, "expected the meal of day 1, lastMealDay=" + village.lastMealDay());
                check(food.supply() == 0 && food.status() == NeedStatus.MISSING, "expected no food left, got " + food);
                check(village.hungry(), "the village should be hungry (3 workforce, 2 bread)");
            });

            // Print do painel Necessidades.
            OpenVillageViewPayload view = new OpenVillageViewPayload(villageId, "Fome", 0, y, 0, 32);
            context.setScreen(() -> new IsometricViewScreen(view));
            context.waitTicks(5);
            context.runOnClient(client -> {
                IsometricViewScreen screen = (IsometricViewScreen) client.gui.screen();
                screen.toggleNeeds();
            });
            context.waitTicks(40);
            context.takeScreenshot("panel_needs");
            context.setScreen(() -> null);
            context.waitTicks(5);
        }
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
