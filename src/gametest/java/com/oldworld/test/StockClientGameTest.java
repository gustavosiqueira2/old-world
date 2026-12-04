package com.oldworld.test;

import com.oldworld.client.view.BuildingHighlight;
import com.oldworld.client.view.IsometricViewScreen;
import com.oldworld.core.construction.Building;
import com.oldworld.core.economy.VillageStock;
import com.oldworld.core.village.BlockCoord;
import com.oldworld.core.village.Village;
import com.oldworld.network.OpenVillageViewPayload;
import com.oldworld.world.VillageChests;
import com.oldworld.world.VillageSavedData;
import com.oldworld.world.Workplaces;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.levelgen.Heightmap;

// TESTE AUTOMÁTICO: o ESTOQUE da vila (VillageStock).
//  1) Sem armazém cabem 10 (material + o que a vila produz). Com 9 de material, o campo de trigo faz 1 trigo
//     e PAUSA ("stock_full"); o workforce continua no campo (não é liberado). Print "stock_full" com o painel.
//  2) Um armazém pronto: o estoque vai para 210 e o campo volta a produzir.
// Roda com: .\gradlew runClientGameTest -Ptests=Stock
public class StockClientGameTest implements FabricClientGameTest {

    private static final String FARM = "oldworld:e_fac_wheat_main";
    private static final String STORAGE = "oldworld:e_storage_main";

    @Override
    public void runTest(ClientGameTestContext context) {
        if (!GameTests.shouldRun(getClass())) {
            return;
        }
        try (TestSingleplayerContext world = context.worldBuilder().create()) {
            world.getConnection().waitForChunksRender();
            world.getServer().runCommand(GameTests.SPEED); // regra do projeto: testes sempre acelerados
            world.getServer().runCommand("time set 1000");
            int y = world.getServer().computeOnServer(server ->
                    server.overworld().getHeight(Heightmap.Types.MOTION_BLOCKING, 0, 0));
            world.getServer().runCommand("tp @a 0 " + y + " 0");
            // Um baú da vila (o trigo vai para ele).
            world.getServer().runCommand("setblock 0 " + y + " -6 minecraft:chest");
            int villageId = world.getServer().computeOnServer(server -> {
                VillageSavedData villages = VillageSavedData.get(server);
                Village village = villages.found("Estoque", "minecraft:overworld", 0, y, 0);
                villages.setAutoBuild(village, false);
                villages.setBaseWorkforce(village, 2);
                villages.addChest(village, new BlockCoord(0, y, -6));
                return village.id();
            });
            // y + 1: as plantas têm y_offset -1. Dentro da vila, o build registra o prédio pronto.
            world.getServer().runCommand("village build " + FARM + " 8 " + (y + 1) + " 6");
            world.getServer().waitFor(server -> village(server, villageId).buildings().size() == 1, 100);
            world.getServer().runOnServer(server ->
                    VillageSavedData.get(server).addMaterial(village(server, villageId), 9));

            // 1) Estoque base: 9 de material + 1 trigo = 10, cheio. O campo pausa e segura o workforce.
            check(world.getServer().computeOnServer(server -> Workplaces.stockCapacity(village(server, villageId)))
                    == VillageStock.BASE, "without a warehouse the stock should be " + VillageStock.BASE);
            world.getServer().waitFor(server -> "stock_full".equals(farmState(server, villageId)), 3000);
            context.waitTicks(40); // um tempo a mais: continua pausado
            String full = world.getServer().computeOnServer(server -> {
                Village village = village(server, villageId);
                Building farm = farm(village);
                return "status " + village.workplace(farm).status() + ", stock " + Workplaces.stockUsed(server.overworld(), village)
                        + "/" + Workplaces.stockCapacity(village) + ", wheat " + wheat(server, village)
                        + ", workforce on the farm " + village.workforceOf(farm.workKey());
            });
            System.out.println("[oldworld-test] stock full: " + full);
            world.getServer().runOnServer(server -> {
                Village village = village(server, villageId);
                check("stock_full".equals(village.workplace(farm(village)).status()), "the farm should stay paused: " + full);
                check(Workplaces.stockUsed(server.overworld(), village) == 10, "the stock should stop at 10: " + full);
                check(wheat(server, village) == 1, "only 1 wheat fits (9 material + 1): " + full);
                check(village.workforceOf(farm(village).workKey()) == 2, "the workforce should stay on the paused farm: " + full);
            });

            // Print do painel do campo pausado.
            OpenVillageViewPayload view = new OpenVillageViewPayload(villageId, "Estoque", 8, y, 6, 24);
            context.setScreen(() -> new IsometricViewScreen(view));
            context.waitTicks(20);
            int[] origin = world.getServer().computeOnServer(server -> {
                Building farm = farm(village(server, villageId));
                return new int[]{farm.origin().x(), farm.origin().y(), farm.origin().z()};
            });
            context.waitFor(client -> BuildingHighlight.select(FARM, origin[0], origin[1], origin[2]), 100);
            context.getInput().setCursorPos(2, 2);
            context.waitTicks(40);
            context.takeScreenshot("stock_full");
            context.setScreen(() -> null);

            // 2) Um armazém pronto: cabem 210 e o campo volta a produzir.
            world.getServer().runCommand("village build " + STORAGE + " -24 " + (y + 1) + " 6");
            world.getServer().waitFor(server -> village(server, villageId).buildings().size() == 2, 100);
            check(world.getServer().computeOnServer(server -> Workplaces.stockCapacity(village(server, villageId)))
                    == VillageStock.BASE + VillageStock.PER_STORAGE, "one warehouse should make the stock 210");
            world.getServer().waitFor(server -> wheat(server, village(server, villageId)) >= 3, 3000);
            String again = world.getServer().computeOnServer(server -> {
                Village village = village(server, villageId);
                return "status " + village.workplace(farm(village)).status() + ", stock "
                        + Workplaces.stockUsed(server.overworld(), village) + "/" + Workplaces.stockCapacity(village);
            });
            System.out.println("[oldworld-test] with a warehouse: " + again);
        }
    }

    private static String farmState(MinecraftServer server, int villageId) {
        Village village = village(server, villageId);
        return village.workplace(farm(village)).status();
    }

    private static Building farm(Village village) {
        return village.buildings().stream().filter(b -> b.blueprintId().equals(FARM)).findFirst().orElseThrow();
    }

    private static int wheat(MinecraftServer server, Village village) {
        return VillageChests.count(server.overworld(), village, stack -> stack.is(Items.WHEAT));
    }

    private static Village village(MinecraftServer server, int id) {
        return VillageSavedData.get(server).findById(id).orElseThrow();
    }

    private static void check(boolean ok, String message) {
        if (!ok) {
            throw new AssertionError(message);
        }
    }
}
