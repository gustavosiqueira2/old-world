package com.oldworld.test;

import com.oldworld.client.view.IsometricViewScreen;
import com.oldworld.core.construction.BlueprintLibrary;
import com.oldworld.core.construction.Building;
import com.oldworld.core.construction.BuildingPlanner;
import com.oldworld.core.need.NeedStatus;
import com.oldworld.core.need.NeedType;
import com.oldworld.core.village.BlockCoord;
import com.oldworld.core.village.Village;
import com.oldworld.network.OpenVillageViewPayload;
import com.oldworld.registry.ModBlocks;
import com.oldworld.world.VillageSavedData;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.List;
import java.util.Map;
import java.util.Set;

// TESTE AUTOMÁTICO (H5.5, a vila constrói o que precisa): o BuildingPlanner com necessidades.
//  1) Cenários "de mentira" (prédios e estado dos locais criados no teste, sem construir nada):
//     comida faltando sem padaria -> campo primeiro (insumo), depois padaria; vagas livres -> nada;
//     padaria cheia -> segunda padaria; padaria cheia e sem trigo -> mais um campo (se o campo estiver cheio).
//  2) Fundação de verdade: as obras guardam o MOTIVO, e o painel de tarefas mostra (print).
public class PlannerClientGameTest implements FabricClientGameTest {

    // A única casa hoje: a modular (dá +2 de workforce).
    private static final String HOUSE = "oldworld:e_house_modular_tst";
    private static final String FIELD = "oldworld:e_fac_wheat_main";
    private static final String BAKERY = "oldworld:e_fac_bread";
    private static final String PLAZA = "oldworld:e_center_main_1";
    private static final String MINE = "oldworld:e_fac_material";
    private static final String FOOD_MISSING = "need:food:missing";
    private static final String FOOD_LOW = "need:food:low";

    @Override
    public void runTest(ClientGameTestContext context) {
        if (!GameTests.shouldRun(getClass())) {
            return;
        }
        try (TestSingleplayerContext world = context.worldBuilder().create()) {
            world.getConnection().waitForChunksRender();
            world.getServer().runCommand(GameTests.SPEED); // regra do projeto: testes sempre acelerados
            world.getServer().runCommand("time set 1000");

            // 1) Cenários do planejador.
            world.getServer().runOnServer(server -> {
                Building house = new Building(HOUSE, new BlockCoord(10, 64, 10));
                Building house2 = new Building(HOUSE, new BlockCoord(30, 64, 10));
                Building field = new Building(FIELD, new BlockCoord(-10, 64, 10));
                Building bakery = new Building(BAKERY, new BlockCoord(-10, 64, -10));
                Building plaza = new Building(PLAZA, new BlockCoord(0, 64, 20));
                Building mine = new Building(MINE, new BlockCoord(30, 64, 30));
                // "all" = o estágio final da fundação: 2 casas, fazenda, padaria, mina e praça.
                List<Building> all = List.of(house, house2, field, bakery, mine, plaza);

                expect(server, "food missing, nothing built", List.of(house, house2), FOOD_MISSING_MAP, Set.of(), Set.of(),
                        FIELD, FOOD_MISSING);
                expect(server, "food missing, field only", List.of(house, house2, field), FOOD_MISSING_MAP, Set.of(), Set.of(),
                        BAKERY, FOOD_MISSING);
                expect(server, "food low, free slots", all, FOOD_LOW_MAP, Set.of(), Set.of(),
                        null, null);
                expect(server, "food low, bakery full", all, FOOD_LOW_MAP, Set.of(bakery), Set.of(),
                        BAKERY, FOOD_LOW);
                expect(server, "food low, bakery full without wheat, field has slots", all, FOOD_LOW_MAP,
                        Set.of(bakery), Set.of(bakery), null, null);
                expect(server, "food low, bakery full without wheat, field full", all, FOOD_LOW_MAP,
                        Set.of(bakery, field), Set.of(bakery), FIELD, FOOD_LOW);
                expect(server, "food ok, no work buildings", List.of(house, house2), Map.of(), Set.of(), Set.of(),
                        FIELD, BuildingPlanner.REASON_WORK);
                expect(server, "food ok, no mine", List.of(house, house2, field, bakery), Map.of(), Set.of(), Set.of(),
                        MINE, BuildingPlanner.REASON_WORK);
                expect(server, "food ok, no plaza", List.of(house, house2, field, bakery, mine), Map.of(), Set.of(), Set.of(),
                        PLAZA, BuildingPlanner.REASON_CENTER);
                // Caso relatado pelo usuário: 2 de workforce, 2 locais de trabalho, comida baixa e padaria cheia.
                // Uma 2ª padaria ficaria vazia: não pode pedir. Casa nova também não (a comida não sobra),
                // então o resultado é "nada".
                expect(server, "food low, bakery full, no spare workforce", all, FOOD_LOW_MAP,
                        Set.of(bakery), Set.of(), 2, -1, null, null);
                // Comida sobrando (saldo +1): o estoque baixo enche sozinho, também não pede padaria. Cabe só mais
                // 1 de workforce e a casa dá 2: nada.
                expect(server, "food low, bakery full, positive balance", all, FOOD_LOW_MAP, Set.of(bakery), Set.of(),
                        5, 1, null, null);

                // H5.6: crescer só com comida sobrando (tudo construído). Crescer = mais uma casa (+2 de workforce),
                // que só entra se o saldo de comida cobrir os 2 novos (cada ponto de workforce come 1 por dia).
                expectGrowth(server, "food ok, balance 0", all, 0, "nothing");
                expectGrowth(server, "food ok, balance covers a house", all, 2,
                        HOUSE + " (" + BuildingPlanner.REASON_GROWTH + ")");
                expectGrowth(server, "food ok, balance one short of a house", all, 1, "nothing");
                // Não existe mais "falta cama": sem casa e sem comida sobrando, nada.
                expectGrowth(server, "no houses, balance 0", List.of(field, bakery, mine, plaza), 0, "nothing");
            });

            // 2) Fundação de verdade: cada obra com o seu motivo.
            int villageId = world.getServer().computeOnServer(server -> {
                ServerLevel level = server.overworld();
                int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING, 0, 0);
                BlockPos pos = new BlockPos(0, y, 0);
                BlockState state = ModBlocks.VILLAGE_MARKER.defaultBlockState();
                level.setBlockAndUpdate(pos, state);
                ModBlocks.VILLAGE_MARKER.setPlacedBy(level, pos, state, server.getPlayerList().getPlayers().get(0),
                        ItemStack.EMPTY);
                GameTests.autoBuildFounding(server); // a vila nasce sem construir sozinha: liga e planeja a fundação
                Village village = VillageSavedData.get(server).all().iterator().next();
                List<String> sites = village.sites().stream()
                        .map(site -> site.blueprintId() + "=" + site.reason()).toList();
                System.out.println("[oldworld-test] founding sites with reasons: " + sites);
                // Sem casas para os fundadores (agora é workforce): primeiro a comida (fazenda e padaria), depois
                // a praça. A mina não cabe no mundo plano do teste (é pulada, NO_SPACE).
                List<String> expected = List.of(FIELD + "=" + FOOD_MISSING, BAKERY + "=" + FOOD_MISSING,
                        PLAZA + "=" + BuildingPlanner.REASON_CENTER);
                if (!sites.equals(expected)) {
                    throw new AssertionError("expected " + expected + ", got " + sites);
                }
                return village.id();
            });

            // Print do painel de tarefas com as linhas "Motivo: ...".
            int y = world.getServer().computeOnServer(server ->
                    server.overworld().getHeight(Heightmap.Types.MOTION_BLOCKING, 0, 0));
            OpenVillageViewPayload view = new OpenVillageViewPayload(villageId, "Planner", 0, y, 0, 32);
            context.setScreen(() -> new IsometricViewScreen(view));
            context.waitTicks(5);
            context.runOnClient(client -> ((IsometricViewScreen) client.gui.screen()).toggleTasks());
            context.waitTicks(60);
            context.takeScreenshot("planner_reasons");
            context.setScreen(() -> null);
        }
    }

    // Crescimento: comida ok, ninguém cheio, só o saldo muda (10 de workforce).
    private static void expectGrowth(MinecraftServer server, String scenario, List<Building> buildings,
                                     int foodBalance, String expected) {
        String got = BuildingPlanner.next(10, buildings, BlueprintLibrary.all(),
                        building -> true, Map.of(), BuildingPlanner.WorkplaceStatus.NONE, foodBalance)
                .map(decision -> decision.blueprint().id() + " (" + decision.reason() + ")")
                .orElse("nothing");
        System.out.println("[oldworld-test] " + scenario + " (balance " + foodBalance + ") -> " + got);
        if (!got.equals(expected)) {
            throw new AssertionError(scenario + ": expected " + expected + ", got " + got);
        }
    }

    private static final Map<NeedType, NeedStatus> FOOD_MISSING_MAP = Map.of(NeedType.FOOD, NeedStatus.MISSING);
    private static final Map<NeedType, NeedStatus> FOOD_LOW_MAP = Map.of(NeedType.FOOD, NeedStatus.LOW);

    // Roda o planejador (todas as melhorias "cabem") e confere planta e motivo.
    private static void expect(MinecraftServer server, String scenario, List<Building> buildings,
                               Map<NeedType, NeedStatus> needs, Set<Building> full, Set<Building> starved,
                               String blueprint, String reason) {
        // 5 de workforce e saldo -1: os cenários de necessidade testam só as vagas e os insumos. Com saldo
        // negativo, casa nova nunca sai (H5.6).
        expect(server, scenario, buildings, needs, full, starved, 5, -1, blueprint, reason);
    }

    private static void expect(MinecraftServer server, String scenario, List<Building> buildings,
                               Map<NeedType, NeedStatus> needs, Set<Building> full, Set<Building> starved,
                               int workforce, int foodBalance, String blueprint, String reason) {
        BuildingPlanner.WorkplaceStatus status = new BuildingPlanner.WorkplaceStatus() {
            @Override
            public boolean full(Building building) {
                return full.contains(building);
            }

            @Override
            public boolean starved(Building building) {
                return starved.contains(building);
            }
        };
        String got = BuildingPlanner.next(workforce, buildings, BlueprintLibrary.all(),
                        building -> true, needs, status, foodBalance)
                .map(decision -> decision.blueprint().id() + " (" + decision.reason() + ")")
                .orElse("nothing");
        System.out.println("[oldworld-test] " + scenario + " -> " + got);
        // blueprint null = o planejador não deve construir nada.
        String expected = blueprint == null ? "nothing" : blueprint + " (" + reason + ")";
        if (!got.equals(expected)) {
            throw new AssertionError(scenario + ": expected " + expected + ", got " + got);
        }
    }
}
