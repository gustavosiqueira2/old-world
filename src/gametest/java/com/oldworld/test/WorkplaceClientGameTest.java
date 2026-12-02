package com.oldworld.test;

import com.oldworld.client.view.IsometricViewScreen;
import com.oldworld.core.construction.Building;
import com.oldworld.core.construction.Workplace;
import com.oldworld.core.need.DailyMeal;
import com.oldworld.core.village.BlockCoord;
import com.oldworld.core.village.Village;
import com.oldworld.core.work.WorkplaceState;
import com.oldworld.network.OpenVillageViewPayload;
import com.oldworld.world.VillageNeeds;
import com.oldworld.world.VillageSavedData;
import com.oldworld.world.Workplaces;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.Map;

// TESTE AUTOMÁTICO (H5.2 + H5.4): a primeira cadeia de comida, com WORKFORCE.
// Vila com 2 de workforce, 1 baú vazio, a padaria e a fazenda já prontas (/village build).
// Confere:
//  1) o distribuidor põe 1 de workforce na padaria e 1 na fazenda;
//  3) sem trigo no baú, a padaria pausa com "faltando insumos" (3 trigos);
//  4) 5 dias de trabalho (adiantados pelo código): a fazenda faz trigo, a padaria gasta 3 trigos por pão,
//     e a vila não passa fome.
public class WorkplaceClientGameTest implements FabricClientGameTest {

    private static final int BAKERY_X = 6;
    private static final int BAKERY_Z = 6;
    private static final int FIELD_X = 6;
    private static final int FIELD_Z = -16;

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
                Village village = villages.found("Fazenda", "minecraft:overworld", 0, y, 0);
                villages.setAutoBuild(village, false);
                villages.setBaseWorkforce(village, 2);
                level.setBlockAndUpdate(chestPos, Blocks.CHEST.defaultBlockState());
                villages.addChest(village, new BlockCoord(chestPos.getX(), chestPos.getY(), chestPos.getZ()));
                return village.id();
            });

            // y + 1: as plantas têm y_offset -1 (o piso desce um bloco), então o canto fica em y.
            world.getServer().runCommand("village build oldworld:e_fac_bread " + BAKERY_X + " " + (y + 1) + " " + BAKERY_Z);
            world.getServer().runCommand("village build oldworld:e_fac_wheat_main " + FIELD_X + " " + (y + 1) + " " + FIELD_Z);
            // A fazenda nova: a casa principal + 3 campos 3x3 LIGADOS a ela, encostados do lado (x 15 a 23).
            for (int i = 0; i < 3; i++) {
                world.getServer().runCommand("village build oldworld:e_fac_wheat_field " + (FIELD_X + 9 + i * 3) + " "
                        + (y + 1) + " " + FIELD_Z);
            }
            world.getServer().runOnServer(server -> {
                Village village = village(server, villageId);
                BlockCoord main = field(village).origin();
                for (int i = 0; i < 3; i++) {
                    BlockCoord origin = new BlockCoord(FIELD_X + 9 + i * 3, y, FIELD_Z);
                    // O /village build registra o campo sem ligação: troca pelo campo ligado à fazenda.
                    village.addBuilding(new Building("oldworld:e_fac_wheat_field", origin, 0, main), origin);
                }
            });
            world.getServer().runCommand("tp @a " + (FIELD_X + 12) + " " + (y + 12) + " " + (FIELD_Z - 12) + " 20 35");
            world.getConnection().waitForChunksRender();

            // 1) O workforce (2) vai 1 para a padaria e 1 para a fazenda (o distribuidor põe 1 em cada local primeiro).
            world.getServer().waitFor(server -> {
                Village village = village(server, villageId);
                return village.buildings().size() == 5 // padaria + fazenda + 3 campos
                        && village.workforceOf(bakery(village).workKey()) == 1
                        && village.workforceOf(field(village).workKey()) == 1;
            }, 1200);

            // Print da visão com o painel Tarefas (workforce em cada local).
            OpenVillageViewPayload view = new OpenVillageViewPayload(villageId, "Fazenda", 0, y, 0, 32);
            context.setScreen(() -> new IsometricViewScreen(view));
            context.waitTicks(5);
            context.runOnClient(client -> ((IsometricViewScreen) client.gui.screen()).toggleTasks());
            context.waitTicks(60);
            context.takeScreenshot("food_chain_working");
            context.setScreen(() -> null);
            context.waitTicks(5);

            // 3) Sem trigo no baú, a padaria pausa: relógio do forno quase no fim e o do campo zerado.
            world.getServer().runOnServer(server -> {
                Village village = village(server, villageId);
                VillageSavedData villages = VillageSavedData.get(server);
                int perItem = Workplaces.currentRecipe(server.overworld(), village,
                        Workplaces.of(bakery(village)).orElseThrow()).workTicks();
                villages.setWorkProgress(village, bakery(village), perItem - 10);
                villages.setWorkProgress(village, field(village), 0);
            });
            world.getServer().waitFor(server -> "no_input".equals(village(server, villageId)
                    .workplace(bakery(village(server, villageId))).status()), 200);
            world.getServer().runOnServer(server -> {
                WorkplaceState state = village(server, villageId).workplace(bakery(village(server, villageId)));
                System.out.println("[oldworld-test] bakery without wheat: " + state.status() + " missing " + state.missing());
                check(state.missing().equals(Map.of("minecraft:wheat", 3)), "bakery should miss 3 wheat, got " + state.missing());
                check(count(server, chestPos, Items.BREAD) == 0, "no bread without wheat");
            });

            // 4) Cinco dias de trabalho, adiantados pelo código (os testes do cliente não aceleram):
            //    a cada "segundo" roda a produção, como o VillageWork faz; no fim do dia, a refeição.
            //    (A divisão do workforce feita pelo distribuidor continua valendo durante o laço.)
            world.getServer().runOnServer(server -> {
                ServerLevel level = server.overworld();
                Village village = village(server, villageId);
                for (int day = 1; day <= 5; day++) {
                    for (int second = 0; second < Workplace.PRODUCTIVE_TICKS_PER_DAY / 20; second++) {
                        Workplaces.tick(level, village, 20);
                    }
                    int breadBefore = count(server, chestPos, Items.BREAD);
                    DailyMeal.Result meal = VillageNeeds.serveMeal(level, village, 1000 + day);
                    System.out.println("[oldworld-test] day " + day + ": bread " + breadBefore + " -> "
                            + count(server, chestPos, Items.BREAD) + ", wheat " + count(server, chestPos, Items.WHEAT)
                            + ", eaten " + meal.eaten() + ", hungry " + meal.hungry());
                    check(!meal.anyHungry(), "the village should not go hungry on day " + day);
                }
                check(count(server, chestPos, Items.BREAD) >= 3, "bread should pile up (+1 a day)");
            });
        }
    }

    private static Village village(MinecraftServer server, int id) {
        return VillageSavedData.get(server).findById(id).orElseThrow();
    }

    private static Building bakery(Village village) {
        return building(village, "oldworld:e_fac_bread");
    }

    private static Building field(Village village) {
        return building(village, "oldworld:e_fac_wheat_main");
    }

    private static Building building(Village village, String blueprintId) {
        return village.buildings().stream().filter(b -> b.blueprintId().equals(blueprintId)).findFirst().orElseThrow();
    }

    private static int count(MinecraftServer server, BlockPos chestPos, Item item) {
        Container chest = (Container) server.overworld().getBlockEntity(chestPos);
        int total = 0;
        for (int slot = 0; slot < chest.getContainerSize(); slot++) {
            ItemStack stack = chest.getItem(slot);
            if (stack.is(item)) {
                total += stack.getCount();
            }
        }
        return total;
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
