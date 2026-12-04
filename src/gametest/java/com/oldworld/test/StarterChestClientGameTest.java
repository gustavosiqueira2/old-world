package com.oldworld.test;

import com.oldworld.core.construction.Blueprint;
import com.oldworld.core.construction.BlueprintLibrary;
import com.oldworld.core.construction.Building;
import com.oldworld.core.construction.BuildingPlanner;
import com.oldworld.core.village.BlockCoord;
import com.oldworld.core.village.Village;
import com.oldworld.registry.ModBlocks;
import com.oldworld.world.VillageSavedData;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.List;
import java.util.Map;

// TESTE AUTOMÁTICO (fundação): ao colocar o Marco da Vila, a vila já nasce com 10 de WORKFORCE (nenhuma entidade),
// mais o das 2 casas da vila inicial (StarterVillage),
// e com o material de construção do campo de trigo, da padaria e da mina; as obras começam juntas
// (a conta do material deixa) e o planejador escolhe na ordem certa. Não espera construir: isso é o BuilderClientGameTest.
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
                GameTests.autoBuildFounding(server); // a vila nasce sem construir sozinha: liga e planeja a fundação

                Village village = VillageSavedData.get(server).all().iterator().next();
                // Workforce do marco: 10, sem nenhuma entidade de morador, mais o das 2 casas prontas da vila
                // inicial (StarterVillage: 2 cada).
                System.out.println("[oldworld-test] workforce after founding: " + village.workforce());
                int expectedWorkforce = Village.FOUNDING_WORKFORCE + village.buildings().stream()
                        .mapToInt(b -> BlueprintLibrary.get(b.blueprintId()).map(Blueprint::workforce).orElse(0)).sum();
                if (village.workforce() != expectedWorkforce || expectedWorkforce != Village.FOUNDING_WORKFORCE + 4) {
                    throw new AssertionError("expected " + expectedWorkforce + " workforce, got " + village.workforce());
                }

                // Material inicial = fazenda + padaria + mina (10 cada) = 30. As obras começam na hora e
                // PAGAM o material. A mina não cabe no mundo plano do teste (o planejador pula), então sobram os 10 dela.
                System.out.println("[oldworld-test] material left after founding: " + village.material());
                if (village.material() != 10) {
                    throw new AssertionError("the starter material should pay the 2 first sites and keep the mine's 10, left "
                            + village.material());
                }

                // As obras já estão na fila e COMEÇADAS: a comida (fazenda e padaria).
                List<String> sites = village.sites().stream()
                        .map(site -> site.blueprintId() + (site.started() ? "(started)" : "(queued)")).toList();
                System.out.println("[oldworld-test] sites after founding: " + sites);
                if (!sites.equals(List.of("oldworld:e_fac_wheat_main(started)", "oldworld:e_fac_bread(started)"))) {
                    throw new AssertionError("expected the farm and the bakery started, got " + sites);
                }

                // Ordem das obras (sem necessidades nesta conta): fazenda (produz o trigo) -> padaria (gasta o trigo)
                // -> mina -> uma casa (crescer: +2 de workforce; sem limite de comida nesta conta).
                String house = "oldworld:e_house_1";
                Building field = new Building("oldworld:e_fac_wheat_main", new BlockCoord(-10, y, 10));
                Building bakery = new Building("oldworld:e_fac_bread", new BlockCoord(-10, y, -10));
                Building mine = new Building("oldworld:e_fac_material", new BlockCoord(30, y, 30));
                List<String> order = List.of(plan(List.of()), plan(List.of(field)), plan(List.of(field, bakery)),
                        plan(List.of(field, bakery, mine)));
                System.out.println("[oldworld-test] planner order: " + order);
                List<String> expected = List.of("oldworld:e_fac_wheat_main", "oldworld:e_fac_bread",
                        "oldworld:e_fac_material", house);
                if (!order.equals(expected)) {
                    throw new AssertionError("wrong build order: " + order);
                }
            });
            context.waitTicks(10);
            context.takeScreenshot("starter_chest");
        }
    }

    // O que o planejador escolhe com 10 de workforce, sem necessidades e com comida "sem limite"
    // (todas as melhorias "cabem", para testar só a ordem).
    private static String plan(List<Building> buildings) {
        return BuildingPlanner.next(Village.FOUNDING_WORKFORCE, buildings, BlueprintLibrary.all(), building -> true,
                        java.util.Map.of(), BuildingPlanner.WorkplaceStatus.NONE, BuildingPlanner.UNLIMITED_FOOD)
                .map(decision -> decision.blueprint().id()).orElse("nothing");
    }
}
