package com.villagemod.test;

import com.villagemod.client.view.IsometricViewScreen;
import com.villagemod.core.construction.BlueprintLibrary;
import com.villagemod.core.construction.Building;
import com.villagemod.core.construction.BuildingPlanner;
import com.villagemod.core.need.NeedStatus;
import com.villagemod.core.need.NeedType;
import com.villagemod.core.village.BlockCoord;
import com.villagemod.core.village.Village;
import com.villagemod.network.OpenVillageViewPayload;
import com.villagemod.registry.ModBlocks;
import com.villagemod.world.ConstructionPlans;
import com.villagemod.world.VillageSavedData;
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

    private static final String HOUSE = "villagemod:test_house_1";
    private static final String HOUSE_2 = "villagemod:test_house_2";
    private static final String FIELD = "villagemod:e_fac_wheat";
    private static final String BAKERY = "villagemod:e_fac_bread";
    private static final String PLAZA = "villagemod:e_center_main_1";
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
                Building field = new Building(FIELD, new BlockCoord(-10, 64, 10));
                Building bakery = new Building(BAKERY, new BlockCoord(-10, 64, -10));
                Building plaza = new Building(PLAZA, new BlockCoord(0, 64, 20));
                // "all" = o estágio final da fundação: casa, campo, padaria e praça.
                List<Building> all = List.of(house, field, bakery, plaza);

                expect(server, "food missing, nothing built", List.of(house), FOOD_MISSING_MAP, Set.of(), Set.of(),
                        FIELD, FOOD_MISSING);
                expect(server, "food missing, field only", List.of(house, field), FOOD_MISSING_MAP, Set.of(), Set.of(),
                        BAKERY, FOOD_MISSING);
                expect(server, "food low, free slots", all, FOOD_LOW_MAP, Set.of(), Set.of(),
                        null, null);
                expect(server, "food low, bakery full", all, FOOD_LOW_MAP, Set.of(bakery), Set.of(),
                        BAKERY, FOOD_LOW);
                expect(server, "food low, bakery full without wheat, field has slots", all, FOOD_LOW_MAP,
                        Set.of(bakery), Set.of(bakery), null, null);
                expect(server, "food low, bakery full without wheat, field full", all, FOOD_LOW_MAP,
                        Set.of(bakery, field), Set.of(bakery), FIELD, FOOD_LOW);
                expect(server, "food ok, no work buildings", List.of(house), Map.of(), Set.of(), Set.of(),
                        FIELD, BuildingPlanner.REASON_WORK);
                expect(server, "food ok, no plaza", List.of(house, field, bakery), Map.of(), Set.of(), Set.of(),
                        PLAZA, BuildingPlanner.REASON_CENTER);
                // Caso relatado pelo usuário: 2 adultos, 2 locais de trabalho, comida baixa e padaria cheia.
                // Uma 2ª padaria ficaria vazia: não pode pedir. A melhoria da casa também não (traz camas e a comida
                // não sobra), então o resultado é "nada", o estágio final da fundação.
                expect(server, "food low, bakery full, no spare adult", all, FOOD_LOW_MAP, Set.of(bakery), Set.of(),
                        2, -1, null, null);
                // Comida sobrando (saldo +1): o estoque baixo enche sozinho, também não pede padaria.
                expect(server, "food low, bakery full, positive balance", all, FOOD_LOW_MAP, Set.of(bakery), Set.of(),
                        5, 1, null, null);

                // H5.6: crescer só com comida sobrando (3 moradores, casa de 3 camas, tudo construído).
                System.out.println("[villagemod-test] beds: " + HOUSE + "=" + beds(server, HOUSE) + ", "
                        + HOUSE_2 + "=" + beds(server, HOUSE_2));
                int extraBeds = beds(server, HOUSE_2) - beds(server, HOUSE);
                expectGrowth(server, "food ok, balance 0", all, 0, "nothing");
                expectGrowth(server, "food ok, balance covers the upgrade", all, extraBeds,
                        HOUSE_2 + " (" + BuildingPlanner.REASON_UPGRADE + ")");
                expectGrowth(server, "food ok, balance one short of the upgrade", all, extraBeds - 1, "nothing");
                // Sem a casa (moradores dormindo no chão): a regra das camas não olha a comida.
                expectGrowth(server, "no beds at all, balance 0", List.of(field, bakery, plaza), 0,
                        HOUSE + " (" + BuildingPlanner.REASON_BEDS + ")");
                // 3 moradores em 6 camas (2 casas): 3 livres; saldo 3 só "paga" as livres, não uma casa nova.
                Building house2 = new Building(HOUSE, new BlockCoord(30, 64, 30));
                expectGrowth(server, "free beds use up the balance", List.of(house, house2, field, bakery, plaza), 3, "nothing");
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
                Village village = VillageSavedData.get(server).all().iterator().next();
                List<String> sites = village.sites().stream()
                        .map(site -> site.blueprintId() + "=" + site.reason()).toList();
                System.out.println("[villagemod-test] founding sites with reasons: " + sites);
                List<String> expected = List.of(HOUSE + "=" + BuildingPlanner.REASON_BEDS,
                        FIELD + "=" + FOOD_MISSING, BAKERY + "=" + FOOD_MISSING, PLAZA + "=" + BuildingPlanner.REASON_CENTER);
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

    // Crescimento: comida ok, ninguém cheio, só o saldo muda. As melhorias que não aumentam camas não
    // dependem do saldo; HOUSE_2 aumenta (o teste imprime as camas de cada uma).
    private static void expectGrowth(MinecraftServer server, String scenario, List<Building> buildings,
                                     int foodBalance, String expected) {
        String got = BuildingPlanner.next(3, 2, buildings, BlueprintLibrary.all(),
                        id -> beds(server, id), building -> true, Map.of(), BuildingPlanner.WorkplaceStatus.NONE,
                        foodBalance)
                .map(decision -> decision.blueprint().id() + " (" + decision.reason() + ")")
                .orElse("nothing");
        System.out.println("[villagemod-test] " + scenario + " (balance " + foodBalance + ") -> " + got);
        if (!got.equals(expected)) {
            throw new AssertionError(scenario + ": expected " + expected + ", got " + got);
        }
    }

    private static int beds(MinecraftServer server, String blueprintId) {
        return ConstructionPlans.get(server, blueprintId).map(ConstructionPlans.Plan::beds).orElse(0);
    }

    private static final Map<NeedType, NeedStatus> FOOD_MISSING_MAP = Map.of(NeedType.FOOD, NeedStatus.MISSING);
    private static final Map<NeedType, NeedStatus> FOOD_LOW_MAP = Map.of(NeedType.FOOD, NeedStatus.LOW);

    // Roda o planejador (3 moradores; todas as melhorias "cabem") e confere planta e motivo.
    private static void expect(MinecraftServer server, String scenario, List<Building> buildings,
                               Map<NeedType, NeedStatus> needs, Set<Building> full, Set<Building> starved,
                               String blueprint, String reason) {
        // 5 adultos e saldo -1: os cenários de necessidade testam só as vagas e os insumos. Com saldo
        // negativo, melhoria que traz camas nunca sai (H5.6).
        expect(server, scenario, buildings, needs, full, starved, 5, -1, blueprint, reason);
    }

    private static void expect(MinecraftServer server, String scenario, List<Building> buildings,
                               Map<NeedType, NeedStatus> needs, Set<Building> full, Set<Building> starved,
                               int adults, int foodBalance, String blueprint, String reason) {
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
        String got = BuildingPlanner.next(3, adults, buildings, BlueprintLibrary.all(),
                        id -> ConstructionPlans.get(server, id).map(ConstructionPlans.Plan::beds).orElse(0),
                        building -> true, needs, status, foodBalance)
                .map(decision -> decision.blueprint().id() + " (" + decision.reason() + ")")
                .orElse("nothing");
        System.out.println("[villagemod-test] " + scenario + " -> " + got);
        // blueprint null = o planejador não deve construir nada.
        String expected = blueprint == null ? "nothing" : blueprint + " (" + reason + ")";
        if (!got.equals(expected)) {
            throw new AssertionError(scenario + ": expected " + expected + ", got " + got);
        }
    }
}
