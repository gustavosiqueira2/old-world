package com.oldworld.test;

import com.oldworld.client.view.BuildingHighlight;
import com.oldworld.client.view.BuildingInfoPanel;
import com.oldworld.client.view.GhostRenderer;
import com.oldworld.client.view.IsometricViewScreen;
import com.oldworld.client.view.ReachMarkers;
import com.oldworld.core.construction.Building;
import com.oldworld.core.village.Village;
import com.oldworld.network.BuildingReachPayload;
import com.oldworld.network.OpenVillageViewPayload;
import com.oldworld.network.PlaceRoadPayload;
import com.oldworld.world.SiteFinder;
import com.oldworld.world.VillageSavedData;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.List;

// TESTE AUTOMÁTICO: ALCANCE do mercado pelas ruas ("reach": 40 no JSON).
//  1) Mercado pronto, uma rua encostada no lado leste dele (no eixo Z) e um GALHO saindo dela para o leste,
//     bem mais comprido que o alcance.
//  2) Seleciona o mercado: chega o alcance; a linha começa (distância 0) na rua encostada, em frente ao lote,
//     e anda pelo galho EXATAMENTE 40 blocos (nenhum bloco além disso).
//  3) As cores: verde na porta, amarelo no meio, vermelho no último bloco (print "reach_market").
//     E as casas: a que fica com a frente dentro do alcance ganha o selo "+", a de depois do alcance não.
//  4) Ao tirar a seleção a linha some devagar (a opacidade desce até 0), como ao aparecer.
// Roda com: .\gradlew runClientGameTest -Ptests=Reach
public class ReachClientGameTest implements FabricClientGameTest {

    private static final String MARKET = "oldworld:e_strut_market";
    private static final String HOUSE = "oldworld:e_house_1";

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
            int villageId = world.getServer().computeOnServer(server -> {
                VillageSavedData villages = VillageSavedData.get(server);
                Village village = villages.found("Alcance", "minecraft:overworld", 0, y, 0);
                villages.setAutoBuild(village, false);
                return village.id();
            });
            world.getServer().runCommand("village build " + MARKET + " 6 " + (y + 1) + " 6");
            world.getServer().waitFor(server -> !village(server, villageId).buildings().isEmpty(), 100);

            // 1) O lote do mercado no chão e as ruas: uma encostada no lado leste, e o galho para o leste.
            int[] lot = world.getServer().computeOnServer(server -> {
                Building market = village(server, villageId).buildings().getFirst();
                SiteFinder.Area area = SiteFinder.chainArea(server, MARKET, market.rotation()).orElseThrow()
                        .offset(market.origin().x(), market.origin().z());
                return new int[]{area.minX(), area.minZ(), area.maxX(), area.maxZ()};
            });
            int roadX = lot[2] + 1;                    // linha do meio: a beira de dentro encosta no lote
            int branchZ = (lot[1] + lot[3]) / 2;       // o galho sai em frente ao meio do lote
            System.out.println("[oldworld-test] market lot x " + lot[0] + ".." + lot[2] + ", z " + lot[1] + ".." + lot[3]);
            place(context, world, villageId, roadX, lot[1] - 10, roadX, lot[3] + 10);
            place(context, world, villageId, roadX, branchZ, roadX + 60, branchZ);

            // Duas casas ao norte do galho, com o lote encostado nele: uma DENTRO do alcance (começa 10 blocos
            // depois da rua do mercado) e outra FORA (começa 45 blocos depois, o alcance acaba em 40).
            int[] house = world.getServer().computeOnServer(server -> {
                SiteFinder.Area area = SiteFinder.chainArea(server, HOUSE, 0).orElseThrow();
                int branchMinZ = village(server, villageId).roads().stream()
                        .filter(r -> r.alongX() && r.z1() == branchZ).mapToInt(r -> r.minZ()).min().orElseThrow();
                return new int[]{area.minX(), branchMinZ - area.maxZ()}; // origem z: o fundo do lote encosta na rua
            });
            int nearX = roadX + 10 - house[0];
            int farX = roadX + 45 - house[0];
            world.getServer().runCommand("village build " + HOUSE + " " + nearX + " " + (y + 1) + " " + house[1]);
            world.getServer().runCommand("village build " + HOUSE + " " + farX + " " + (y + 1) + " " + house[1]);
            world.getServer().waitFor(server -> village(server, villageId).buildings().size() == 3, 200);
            int[] houseIds = world.getServer().computeOnServer(server -> {
                List<Building> houses = village(server, villageId).buildings().stream()
                        .filter(b -> b.blueprintId().equals(HOUSE)).toList();
                Building near = houses.stream().filter(b -> b.origin().x() == nearX).findFirst().orElseThrow();
                Building far = houses.stream().filter(b -> b.origin().x() == farX).findFirst().orElseThrow();
                return new int[]{near.id(), far.id()};
            });

            // 2) Seleciona o mercado na visão e espera o alcance.
            OpenVillageViewPayload view = new OpenVillageViewPayload(villageId, "Alcance", roadX + 10, y, branchZ, 48);
            context.setScreen(() -> new IsometricViewScreen(view));
            context.waitTicks(40);
            int[] origin = world.getServer().computeOnServer(server -> {
                Building market = village(server, villageId).buildings().getFirst();
                return new int[]{market.origin().x(), market.origin().y(), market.origin().z()};
            });
            context.waitFor(client -> BuildingHighlight.select(MARKET, origin[0], origin[1], origin[2]), 100);
            context.waitFor(client -> BuildingInfoPanel.reach() != null, 100);
            BuildingReachPayload reach = context.computeOnClient(client -> BuildingInfoPanel.reach());
            int maxDistance = reach.cells().stream().mapToInt(BuildingReachPayload.Cell::distance).max().orElse(-1);
            int branchEnd = reach.cells().stream().filter(c -> c.z() == branchZ && c.x() > roadX)
                    .mapToInt(BuildingReachPayload.Cell::x).max().orElse(-1);
            int atDoor = (int) reach.cells().stream().filter(c -> c.distance() == 0).count();
            System.out.println("[oldworld-test] reach " + reach.reach() + ": " + reach.cells().size() + " cells, max distance "
                    + maxDistance + ", start cells " + atDoor + ", branch reaches x " + branchEnd + " (road at x " + roadX + ")");
            check(reach.reach() == 40, "the market reach should be 40, got " + reach.reach());
            check(maxDistance == 40, "the line should go exactly 40 blocks, got " + maxDistance);
            check(atDoor == lot[3] - lot[1], "the line should start along the whole side of the lot, got " + atDoor);
            check(reach.cells().stream().allMatch(c -> c.distance() > 0 || (c.x() == roadX && c.z() >= lot[1] && c.z() < lot[3])),
                    "distance 0 only on the road in front of the lot");
            check(branchEnd == roadX + 40, "the branch should be reached up to x " + (roadX + 40) + ", got " + branchEnd);
            List<BuildingReachPayload.Cell> branch = reach.cells().stream().filter(c -> c.z() == branchZ && c.x() > roadX).toList();
            check(branch.stream().allMatch(c -> c.distance() == c.x() - roadX), "each branch block = blocks walked from the road");

            // As casas afetadas: a de perto ganha o "+", a de longe não.
            System.out.println("[oldworld-test] affected " + reach.affected() + " (near house " + houseIds[0]
                    + ", far house " + houseIds[1] + ")");
            check(reach.affected().contains(new BuildingReachPayload.Target(houseIds[0], false)),
                    "the house inside the reach should be affected");
            check(reach.affected().stream().noneMatch(t -> t.buildingId() == houseIds[1]),
                    "the house beyond the reach should not be affected");
            context.waitFor(client -> ReachMarkers.lastDrawn() == 1, 400);

            // 3) As cores: verde -> amarelo -> vermelho.
            System.out.printf("[oldworld-test] colors: door %06X, middle %06X, end %06X%n", GameTestsColor.of(0),
                    GameTestsColor.of(20), GameTestsColor.of(40));
            check(GhostRenderer.reachColor(0, 40) == 0x30E040, "green at the door");
            check(GhostRenderer.reachColor(20, 40) == 0xFFE030, "yellow in the middle");
            check(GhostRenderer.reachColor(40, 40) == 0xFF3030, "red at the end of the reach");
            context.getInput().setCursorPos(2, 2);
            context.waitTicks(10);
            context.waitFor(client -> GhostRenderer.reachFade() == 1, 100);
            context.takeScreenshot("reach_market");

            // 4) Tira a seleção: a linha SOME DEVAGAR (a opacidade desce até 0), do mesmo jeito que aparece.
            context.runOnClient(client -> BuildingHighlight.deselect());
            context.waitFor(client -> GhostRenderer.reachFade() > 0 && GhostRenderer.reachFade() < 1, 100);
            System.out.println("[oldworld-test] fading out: " + context.computeOnClient(client -> GhostRenderer.reachFade()));
            context.waitFor(client -> GhostRenderer.reachFade() == 0, 200);
            context.waitFor(client -> ReachMarkers.lastDrawn() == 0, 100); // o selo some junto com a linha
            context.setScreen(() -> null);
        }
    }

    // As cores da linha com o alcance do mercado (só para o print do log).
    private static final class GameTestsColor {
        static int of(int distance) {
            return GhostRenderer.reachColor(distance, 40);
        }
    }

    private static void place(ClientGameTestContext context, TestSingleplayerContext world, int villageId,
                              int x1, int z1, int x2, int z2) {
        int before = world.getServer().computeOnServer(server -> village(server, villageId).roads().hashCode());
        context.runOnClient(client -> ClientPlayNetworking.send(new PlaceRoadPayload(villageId, x1, z1, x2, z2, true)));
        world.getServer().waitFor(server -> village(server, villageId).roads().hashCode() != before, 100);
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
