package com.villagemod.test;

import com.villagemod.client.view.IsometricViewScreen;
import com.villagemod.content.entity.SettlerEntity;
import com.villagemod.core.construction.Building;
import com.villagemod.core.construction.Workplace;
import com.villagemod.core.need.DailyMeal;
import com.villagemod.core.village.BlockCoord;
import com.villagemod.core.village.SettlerKind;
import com.villagemod.core.village.Village;
import com.villagemod.core.work.WorkplaceState;
import com.villagemod.network.OpenVillageViewPayload;
import com.villagemod.registry.ModBlocks;
import com.villagemod.registry.ModEntities;
import com.villagemod.world.VillageBeds;
import com.villagemod.world.VillageNeeds;
import com.villagemod.world.VillageSavedData;
import com.villagemod.world.Workplaces;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;

import java.util.List;
import java.util.Map;
import java.util.UUID;

// TESTE AUTOMÁTICO (H5.2 + H5.4 + camas): a primeira cadeia de comida.
// Vila com 2 adultos, 1 criança, 1 baú vazio, a padaria e o campo de trigo já prontos (/village build).
// Confere:
//  1) um adulto vira padeiro (no Forno de Pão, com pão na mão) e o outro fazendeiro (no campo, com enxada);
//  2) o fazendeiro colhe o trigo maduro e replanta, SEM soltar itens (é só visual);
//  3) sem trigo no baú, a padaria pausa com "faltando insumos" (3 trigos);
//  4) 5 dias de trabalho (adiantados pelo código): o campo faz trigo, a padaria gasta 3 trigos por pão,
//     e ninguém passa fome;
//  5) a casa nível 1 pronta dá uma cama para cada morador, sozinha.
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
                for (SettlerKind kind : List.of(SettlerKind.MAN, SettlerKind.MAN, SettlerKind.CHILD)) {
                    SettlerEntity settler = ModEntities.SETTLER.spawn(level, s -> s.joinVillage(village),
                            new BlockPos(2, y, -3), EntitySpawnReason.MOB_SUMMONED, false, false);
                    settler.assignKind(kind); // tipo + nome combinando
                    villages.addResident(village, settler.getUUID(), kind.id());
                }
                level.setBlockAndUpdate(chestPos, Blocks.CHEST.defaultBlockState());
                villages.addChest(village, new BlockCoord(chestPos.getX(), chestPos.getY(), chestPos.getZ()));
                return village.id();
            });

            // y + 1: as plantas têm y_offset -1 (o piso desce um bloco), então o canto fica em y.
            world.getServer().runCommand("village build villagemod:e_fac_bread " + BAKERY_X + " " + (y + 1) + " " + BAKERY_Z);
            world.getServer().runCommand("village build villagemod:e_fac_wheat " + FIELD_X + " " + (y + 1) + " " + FIELD_Z);
            world.getServer().runCommand("tp @a " + (FIELD_X + 12) + " " + (y + 12) + " " + (FIELD_Z - 12) + " 20 35");
            world.getConnection().waitForChunksRender();

            // 1) Os dois adultos ganham as vagas e chegam ao trabalho.
            world.getServer().waitFor(server -> {
                Village village = village(server, villageId);
                return village.buildings().size() == 2
                        && worker(server, village, bakery(village)) instanceof SettlerEntity baker && baker.isAtWorkstation()
                        && worker(server, village, field(village)) instanceof SettlerEntity farmer && farmer.isAtWorkstation();
            }, 1200);
            world.getServer().runOnServer(server -> {
                Village village = village(server, villageId);
                SettlerEntity baker = (SettlerEntity) worker(server, village, bakery(village));
                SettlerEntity farmer = (SettlerEntity) worker(server, village, field(village));
                System.out.println("[villagemod-test] baker at " + baker.blockPosition() + " holding " + baker.getMainHandItem()
                        + " | farmer at " + farmer.blockPosition() + " holding " + farmer.getMainHandItem());
                check(baker != farmer, "baker and farmer should be different settlers");
                check(baker.getMainHandItem().is(Items.BREAD), "baker should hold bread");
                check(farmer.getMainHandItem().is(Items.WOODEN_HOE), "farmer should hold a wooden hoe");
                // O padeiro do lado do forno, em pé no chão de dentro (o forno fica num pedestal).
                Building bakery = bakery(village);
                BlockPos oven = Workplaces.postOf(server, bakery, Workplaces.of(bakery).orElseThrow());
                double dx = baker.getX() - (oven.getX() + 0.5);
                double dz = baker.getZ() - (oven.getZ() + 0.5);
                check(server.overworld().getBlockState(oven).is(ModBlocks.BREAD_OVEN), "post should be the bread oven");
                check(dx * dx + dz * dz <= 2.0 * 2.0, "baker should stand next to the oven");
                check(baker.getBlockY() == oven.getY() - 1, "baker should stand on the floor inside the bakery");

                // 2) Prepara a colheita: deixa o trigo todo MADURO.
                for (BlockPos crop : Workplaces.cropsOf(server, field(village))) {
                    BlockState state = server.overworld().getBlockState(crop);
                    if (state.getBlock() instanceof CropBlock block) {
                        server.overworld().setBlock(crop, block.getStateForAge(block.getMaxAge()), Block.UPDATE_ALL);
                    }
                }
            });

            // 2) O fazendeiro colhe e replanta (algum trigo volta para a idade 0), sem soltar itens.
            world.getServer().waitFor(server -> replanted(server, villageId) >= 2, 1200);
            world.getServer().runOnServer(server -> {
                Village village = village(server, villageId);
                List<BlockPos> crops = Workplaces.cropsOf(server, field(village));
                BlockPos first = crops.getFirst();
                BlockPos last = crops.getLast();
                List<ItemEntity> drops = server.overworld().getEntitiesOfClass(ItemEntity.class,
                        new AABB(first.getX() - 2, first.getY() - 2, first.getZ() - 2, last.getX() + 3, last.getY() + 3, last.getZ() + 3));
                System.out.println("[villagemod-test] replanted crops: " + replanted(server, villageId) + ", drops: " + drops.size());
                check(drops.isEmpty(), "harvest should not drop items, got " + drops);
            });

            // Print da visão com os painéis Tarefas e Moradores ("Padeiro (Padaria)", "Fazendeiro (Campo de Trigo)").
            OpenVillageViewPayload view = new OpenVillageViewPayload(villageId, "Fazenda", 0, y, 0, 32);
            context.setScreen(() -> new IsometricViewScreen(view));
            context.waitTicks(5);
            context.runOnClient(client -> {
                IsometricViewScreen screen = (IsometricViewScreen) client.gui.screen();
                screen.toggleTasks();
                screen.toggleResidents();
            });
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
                System.out.println("[villagemod-test] bakery without wheat: " + state.status() + " missing " + state.missing());
                check(state.missing().equals(Map.of("minecraft:wheat", 3)), "bakery should miss 3 wheat, got " + state.missing());
                check(count(server, chestPos, Items.BREAD) == 0, "no bread without wheat");
            });

            // 4) Cinco dias de trabalho, adiantados pelo código (os testes do cliente não aceleram):
            //    a cada "segundo" roda a produção, como o VillageWork faz; no fim do dia, a refeição.
            world.getServer().runOnServer(server -> {
                ServerLevel level = server.overworld();
                Village village = village(server, villageId);
                SettlerEntity baker = (SettlerEntity) worker(server, village, bakery(village));
                SettlerEntity farmer = (SettlerEntity) worker(server, village, field(village));
                for (int day = 1; day <= 5; day++) {
                    for (int second = 0; second < Workplace.PRODUCTIVE_TICKS_PER_DAY / 20; second++) {
                        baker.setAtWorkstation(true);
                        farmer.setAtWorkstation(true);
                        Workplaces.tick(level, village, 20);
                    }
                    int breadBefore = count(server, chestPos, Items.BREAD);
                    DailyMeal.Result meal = VillageNeeds.serveMeal(level, village, 1000 + day);
                    System.out.println("[villagemod-test] day " + day + ": bread " + breadBefore + " -> "
                            + count(server, chestPos, Items.BREAD) + ", wheat " + count(server, chestPos, Items.WHEAT)
                            + ", fed " + meal.fed().size() + ", hungry " + meal.hungry().size());
                    check(meal.hungry().isEmpty(), "nobody should go hungry on day " + day);
                }
                check(count(server, chestPos, Items.BREAD) >= 3, "bread should pile up (+1 a day)");
            });

            // 5) Casa nível 1 pronta (3 camas): cada cama ganha um dono sozinha (VillageBeds, a cada 5 s).
            world.getServer().runCommand("village build villagemod:test_house_1 -20 " + (y + 1) + " -20");
            world.getServer().waitFor(server -> village(server, villageId).residents().stream()
                    .allMatch(id -> server.overworld().getEntity(id) instanceof SettlerEntity s && s.getBedPos() != null), 300);
            world.getServer().runOnServer(server -> {
                Village village = village(server, villageId);
                List<BlockPos> houseBeds = VillageBeds.bedsOf(server.overworld(), village);
                List<BlockPos> owners = village.residents().stream()
                        .map(id -> ((SettlerEntity) server.overworld().getEntity(id)).getBedPos()).toList();
                System.out.println("[villagemod-test] beds " + houseBeds + " -> residents' beds " + owners);
                check(houseBeds.size() == 3, "test_house_1 should have 3 beds, got " + houseBeds.size());
                check(houseBeds.containsAll(owners) && owners.stream().distinct().count() == 3,
                        "each resident should own a different bed of the house");
            });
        }
    }

    private static Village village(MinecraftServer server, int id) {
        return VillageSavedData.get(server).findById(id).orElseThrow();
    }

    private static Building bakery(Village village) {
        return building(village, "villagemod:e_fac_bread");
    }

    private static Building field(Village village) {
        return building(village, "villagemod:e_fac_wheat");
    }

    private static Building building(Village village, String blueprintId) {
        return village.buildings().stream().filter(b -> b.blueprintId().equals(blueprintId)).findFirst().orElseThrow();
    }

    // O primeiro trabalhador da vaga deste prédio (ou null).
    private static Object worker(MinecraftServer server, Village village, Building building) {
        List<UUID> workers = village.workersOf(building.workKey());
        return workers.isEmpty() ? null : server.overworld().getEntity(workers.getFirst());
    }

    // Quantos trigos do campo NÃO estão maduros (o teste deixou todos maduros; os replantados voltam à idade 0).
    private static int replanted(MinecraftServer server, int villageId) {
        Village village = village(server, villageId);
        int count = 0;
        for (BlockPos crop : Workplaces.cropsOf(server, field(village))) {
            BlockState state = server.overworld().getBlockState(crop);
            if (state.getBlock() instanceof CropBlock block && !block.isMaxAge(state)) {
                count++;
            }
        }
        return count;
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
