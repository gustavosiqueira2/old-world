package com.villagemod.test;

import com.villagemod.client.view.IsometricViewScreen;
import com.villagemod.core.need.NeedReport;
import com.villagemod.core.need.NeedStatus;
import com.villagemod.core.need.NeedType;
import com.villagemod.core.village.BlockCoord;
import com.villagemod.core.village.Village;
import com.villagemod.network.OpenVillageViewPayload;
import com.villagemod.world.VillageChestScanner;
import com.villagemod.world.VillageChests;
import com.villagemod.world.VillageNeeds;
import com.villagemod.world.VillageSavedData;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.UUID;

// TESTE AUTOMÁTICO (H5.1): a refeição do dia.
// 3 moradores e só 2 pães no baú: no 1º dia ninguém come (o primeiro dia é por conta da casa);
// no 2º dia, na hora da reunião, 2 comem e 1 fica com fome, e a comida fica "faltando".
// Os moradores aqui são só UUIDs na lista da vila (não precisam existir no mundo para comer).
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
                for (int i = 0; i < 3; i++) {
                    villages.addResident(village, UUID.randomUUID(), "man");
                }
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
                System.out.println("[villagemod-test] day 0: lastMealDay=" + village.lastMealDay() + " food=" + food);
                check(village.lastMealDay() == 0, "first day should be free, lastMealDay=" + village.lastMealDay());
                check(food.supply() == 2 && food.status() == NeedStatus.LOW, "expected 2 bread (low), got " + food);
            });

            // Dia 1, hora da reunião: come.
            world.getServer().runCommand("time add 24000");
            context.waitTicks(30);
            world.getServer().runOnServer(server -> {
                Village village = VillageSavedData.get(server).findById(villageId).orElseThrow();
                NeedReport food = VillageNeeds.report(village, NeedType.FOOD);
                long hungry = village.residents().stream().filter(village::isHungry).count();
                System.out.println("[villagemod-test] day 1: lastMealDay=" + village.lastMealDay() + " food=" + food
                        + " hungry=" + hungry);
                check(village.lastMealDay() == 1, "expected the meal of day 1, lastMealDay=" + village.lastMealDay());
                check(food.supply() == 0 && food.status() == NeedStatus.MISSING, "expected no food left, got " + food);
                check(hungry == 1, "expected 1 hungry resident, got " + hungry);
            });

            // Print dos painéis Necessidades e Moradores.
            OpenVillageViewPayload view = new OpenVillageViewPayload(villageId, "Fome", 0, y, 0, 32);
            context.setScreen(() -> new IsometricViewScreen(view));
            context.waitTicks(5);
            context.runOnClient(client -> {
                IsometricViewScreen screen = (IsometricViewScreen) client.gui.screen();
                screen.toggleNeeds();
                screen.toggleResidents();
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
