package com.villagemod.test;

import com.villagemod.core.construction.BlueprintLibrary;
import com.villagemod.core.construction.Building;
import com.villagemod.core.construction.BuildingPlanner;
import com.villagemod.core.village.BlockCoord;
import com.villagemod.core.village.Village;
import com.villagemod.registry.ModBlocks;
import com.villagemod.world.ConstructionPlans;
import com.villagemod.world.VillageChests;
import com.villagemod.world.VillageSavedData;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

// TESTE AUTOMÁTICO (fundação): ao colocar o Marco da Vila, o baú já vem com o material da primeira casa, da
// padaria e do campo de trigo, nascem 2 adultos e 1 criança, as TRÊS obras começam juntas (a conta do
// material deixa) e o planejador escolhe na ordem certa. Não espera construir: isso é o BuilderClientGameTest.
// O /setblock não chama o setPlacedBy, então o teste coloca o bloco e chama o setPlacedBy na mão,
// com o jogador como "quem colocou" (igual ao jogo faz).
public class StarterChestClientGameTest implements FabricClientGameTest {

    @Override
    public void runTest(ClientGameTestContext context) {
        if (!GameTests.shouldRun(getClass())) {
            return;
        }
        try (TestSingleplayerContext world = context.worldBuilder().create()) {
            world.getConnection().waitForChunksRender();
            world.getServer().runCommand(GameTests.SPEED); // regra do projeto: testes sempre acelerados (500 ticks/s)
            world.getServer().runCommand("time set 1000"); // de dia: os moradores trabalham
            world.getServer().runOnServer(server -> {
                ServerLevel level = server.overworld();
                int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING, 0, 0);
                BlockPos pos = new BlockPos(0, y, 0);
                BlockState state = ModBlocks.VILLAGE_MARKER.defaultBlockState();
                level.setBlockAndUpdate(pos, state);
                ModBlocks.VILLAGE_MARKER.setPlacedBy(level, pos, state, server.getPlayerList().getPlayers().get(0),
                        ItemStack.EMPTY);

                Village village = VillageSavedData.get(server).all().iterator().next();
                Map<Item, Integer> inChest = VillageChests.totals(level, village);
                // Kit = primeira casa + padaria + campo de trigo + praça.
                Map<Item, Integer> expected = new HashMap<>();
                for (String id : List.of("villagemod:test_house_1", "villagemod:e_fac_bread", "villagemod:e_fac_wheat",
                        "villagemod:e_center_main_1")) {
                    ConstructionPlans.totalNeeds(ConstructionPlans.get(server, id).orElseThrow())
                            .forEach((item, n) -> expected.merge(item, n, Integer::sum));
                }
                System.out.println("[villagemod-test] starter chest: " + inChest);
                System.out.println("[villagemod-test] expected:      " + expected);
                if (!inChest.equals(expected)) {
                    throw new AssertionError("starter chest " + inChest + " != " + expected);
                }

                // Moradores: 2 adultos e 1 criança.
                long children = village.residentKinds().values().stream().filter("child"::equals).count();
                System.out.println("[villagemod-test] founders: " + village.residentKinds().values());
                if (village.residents().size() != 3 || children != 1) {
                    throw new AssertionError("expected 2 adults + 1 child, got " + village.residentKinds().values());
                }

                // As quatro obras já estão na fila e COMEÇADAS (o kit cobre todas).
                List<String> sites = village.sites().stream()
                        .map(site -> site.blueprintId() + (site.started() ? "(started)" : "(queued)")).toList();
                System.out.println("[villagemod-test] sites after founding: " + sites);
                if (!sites.equals(List.of("villagemod:test_house_1(started)", "villagemod:e_fac_wheat(started)",
                        "villagemod:e_fac_bread(started)", "villagemod:e_center_main_1(started)"))) {
                    throw new AssertionError("expected house, wheat field, bakery and plaza started, got " + sites);
                }

                // Ordem das obras: casa -> campo (produz o trigo) -> padaria (gasta o trigo) -> praça -> melhoria da casa.
                BlockCoord origin = new BlockCoord(10, y, 10);
                Building house = new Building("villagemod:test_house_1", origin);
                Building bakery = new Building("villagemod:e_fac_bread", new BlockCoord(-10, y, -10));
                Building field = new Building("villagemod:e_fac_wheat", new BlockCoord(-10, y, 10));
                String second = plan(server, 3, List.of(house));
                String third = plan(server, 3, List.of(house, field));
                String fourth = plan(server, 3, List.of(house, field, bakery));
                Building plaza = new Building("villagemod:e_center_main_1", new BlockCoord(10, y, -10));
                String fifth = plan(server, 3, List.of(house, field, bakery, plaza));
                System.out.println("[villagemod-test] planner order: house -> " + second + " -> " + third + " -> " + fourth
                        + " -> " + fifth);
                if (!second.equals("villagemod:e_fac_wheat") || !third.equals("villagemod:e_fac_bread")
                        || !fourth.equals("villagemod:e_center_main_1") || !fifth.equals("villagemod:test_house_2")) {
                    throw new AssertionError("wrong build order: " + second + ", " + third + ", " + fourth + ", " + fifth);
                }
            });
            context.waitTicks(10);
            context.takeScreenshot("starter_chest");
        }
    }

    // O que o planejador escolhe (todas as melhorias "cabem", para testar só a ordem).
    private static String plan(net.minecraft.server.MinecraftServer server, int residents, List<Building> buildings) {
        return BuildingPlanner.next(residents, buildings, BlueprintLibrary.all(),
                        id -> ConstructionPlans.get(server, id).map(ConstructionPlans.Plan::beds).orElse(0),
                        building -> true)
                .map(decision -> decision.blueprint().id()).orElse("nothing");
    }
}
