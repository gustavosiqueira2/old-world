package com.oldworld.test;

import com.mojang.blaze3d.platform.InputConstants;
import com.oldworld.client.view.IsometricViewScreen;
import com.oldworld.client.view.RoadMode;
import com.oldworld.core.construction.Blueprint;
import com.oldworld.core.construction.BlueprintLibrary;
import com.oldworld.core.construction.ConstructionSite;
import com.oldworld.core.village.Road;
import com.oldworld.core.village.Village;
import com.oldworld.network.CheckPlacementPayload;
import com.oldworld.network.OpenVillageViewPayload;
import com.oldworld.network.PlaceRoadPayload;
import com.oldworld.network.SurroundRoadPayload;
import com.oldworld.world.ConstructionPlans;
import com.oldworld.world.SiteFinder;
import com.oldworld.world.VillageSavedData;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.Comparator;
import java.util.List;

// TESTE AUTOMÁTICO: RUAS retas e construções alinhadas com elas.
//  1) Uma rua pelo pacote (como o soltar do arraste): fica reta no eixo X, o chão vira caminho de terra.
//  2) Alinhar: perto da rua, a padaria gira para a FRENTE (Marcador de Frente) ficar virada para a rua,
//     encostada nela, dos dois lados.
//  3) Arrastando ao longo da rua: várias casas modulares, todas giradas igual e coladas, encostadas na rua.
//  4) O planejador (findPlacement) põe a padaria na beira da rua, com a frente para ela.
//  5) Construção instantânea: as casas giradas ficam certas bloco a bloco (portas/camas giradas juntas).
//  6) Na tela: botão Ruas, segura, arrasta e solta = outra rua (prints "road_drag" e "road_houses").
// Roda com: .\gradlew runClientGameTest -Ptests=Road
public class RoadClientGameTest implements FabricClientGameTest {

    private static final String BAKERY = "oldworld:e_fac_bread";
    // Uma variação da casa (para o tamanho do lote; todas são 9x9).
    private static final String MODULAR = "oldworld:e_house_1";

    @Override
    public void runTest(ClientGameTestContext context) {
        if (!GameTests.shouldRun(getClass())) {
            return;
        }
        try (TestSingleplayerContext world = context.worldBuilder().create()) {
            world.getConnection().waitForChunksRender();
            world.getServer().runCommand(GameTests.SPEED); // regra do projeto: testes sempre acelerados (500 ticks/s)
            world.getServer().runCommand("time set 1000");
            int y = world.getServer().computeOnServer(server ->
                    server.overworld().getHeight(Heightmap.Types.MOTION_BLOCKING, 0, 0));
            world.getServer().runCommand("tp @a 0 " + y + " 0");
            int villageId = world.getServer().computeOnServer(server -> {
                VillageSavedData villages = VillageSavedData.get(server);
                Village village = villages.found("Rua", "minecraft:overworld", 0, y, 0);
                villages.setAutoBuild(village, false);
                return village.id();
            });

            // 1) Rua de (-25, 20) até (25, 22): andou mais em X, então fica reta em z = 20, largura 3 (z 19 a 21).
            context.runOnClient(client -> ClientPlayNetworking.send(new PlaceRoadPayload(villageId, -25, 20, 25, 22, true)));
            world.getServer().waitFor(server -> village(server, villageId).roads().size() == 1, 100);
            world.getServer().runOnServer(server -> {
                Road road = village(server, villageId).roads().getFirst();
                System.out.println("[oldworld-test] road: " + road + " area z " + road.minZ() + ".." + road.maxZ());
                check(road.alongX() && road.minZ() == 19 && road.maxZ() == 22 && road.length() == 51, "wrong road " + road);
                for (int x = -25; x <= 25; x += 5) {
                    for (int z = 19; z <= 21; z++) {
                        check(server.overworld().getBlockState(new BlockPos(x, y - 1, z)).is(Blocks.DIRT_PATH),
                                "the ground should be a dirt path at " + x + "," + z);
                    }
                }
                check(!server.overworld().getBlockState(new BlockPos(0, y - 1, 18)).is(Blocks.DIRT_PATH),
                        "the road should be only 3 wide");
            });

            // 2) Alinhar a padaria: ao norte da rua (meio em z = 13) e ao sul (z = 28). A frente dela fica na
            //    fileira encostada na rua (z = 18 ao norte, z = 22 ao sul).
            String aligned = world.getServer().computeOnServer(server -> {
                Village village = village(server, villageId);
                Blueprint bakery = BlueprintLibrary.get(BAKERY).orElseThrow();
                StringBuilder out = new StringBuilder();
                for (double cz : new double[]{13, 28}) {
                    SiteFinder.Aligned a = SiteFinder.alignToRoad(server, village, bakery, 0, cz).orElseThrow();
                    ConstructionPlans.Plan plan = ConstructionPlans.get(server, BAKERY, a.rotation()).orElseThrow();
                    int entranceZ = a.z() + plan.entrance().getZ();
                    int lotMaxZ = a.z() + plan.size().getZ();
                    out.append("center z ").append(cz).append(": rotation ").append(a.rotation())
                            .append(", entrance z ").append(entranceZ).append(", lot z ").append(a.z()).append("..")
                            .append(lotMaxZ).append("; ");
                    if (cz < 19) {
                        check(entranceZ == 18 && lotMaxZ == 19, "north side: the front should touch the road: " + out);
                    } else {
                        check(entranceZ == 22 && a.z() == 22, "south side: the front should touch the road: " + out);
                    }
                }
                return out.toString();
            });
            System.out.println("[oldworld-test] aligned bakery: " + aligned);

            // 3) Arrastando casas modulares ao longo da rua, ao norte: o meio vai de x = -15 até x = 15.
            int[] size = world.getServer().computeOnServer(server -> {
                var plan = ConstructionPlans.get(server, MODULAR).orElseThrow();
                return new int[]{plan.size().getX(), plan.size().getZ()};
            });
            int startX = -15 - size[0] / 2;
            int endX = 15 - size[0] / 2;
            int cornerZ = 13 - size[1] / 2;
            context.runOnClient(client -> ClientPlayNetworking.send(
                    new CheckPlacementPayload(villageId, "oldworld:e_house", startX, cornerZ, endX, cornerZ, true)));
            world.getServer().waitFor(server -> village(server, villageId).sites().size() >= 2, 100);
            context.waitTicks(5);
            List<ConstructionSite> houses = world.getServer().computeOnServer(server -> village(server, villageId).sites()
                    .stream().sorted(Comparator.comparingInt(s -> s.origin().x())).toList());
            StringBuilder row = new StringBuilder();
            houses.forEach(s -> row.append(s.origin().x()).append(",").append(s.origin().z()).append(" r")
                    .append(s.rotation()).append("; "));
            System.out.println("[oldworld-test] houses along the road: " + row);
            check(houses.size() == 4, "4 houses should fit along the road, got " + houses.size());
            for (int i = 0; i < houses.size(); i++) {
                ConstructionSite h = houses.get(i);
                check(h.rotation() == houses.getFirst().rotation() && h.origin().z() + size[1] == 19,
                        "every house should touch the road with the same rotation: " + row);
                if (i > 0) {
                    check(h.origin().x() - houses.get(i - 1).origin().x() == size[0], "the houses should be glued: " + row);
                }
            }

            // 4) O planejador: a padaria vai para a beira da rua, com a frente para ela.
            String planned = world.getServer().computeOnServer(server -> {
                Village village = village(server, villageId);
                SiteFinder.Placement p = SiteFinder.findPlacement(server.overworld(), village,
                        BlueprintLibrary.get(BAKERY).orElseThrow()).orElseThrow();
                ConstructionPlans.Plan plan = ConstructionPlans.get(server, BAKERY, p.rotation()).orElseThrow();
                int entranceZ = p.corner().z() + plan.entrance().getZ();
                check(entranceZ == 18 || entranceZ == 22, "the planner should put the bakery's front by the road: "
                        + p + " entrance z " + entranceZ);
                VillageSavedData.get(server).startConstruction(village, BAKERY, p.corner(), "", p.rotation(), null);
                return p + " entrance z " + entranceZ;
            });
            System.out.println("[oldworld-test] planner placement: " + planned);

            // 5) Constrói tudo na hora e confere bloco a bloco com o plano GIRADO.
            world.getServer().runCommand("execute as @p at @p run village instantbuild true");
            world.getServer().runCommand("execute as @p at @p run village give material 100");
            world.getServer().waitFor(server -> village(server, villageId).sites().isEmpty(), 200);
            world.getServer().runOnServer(server -> {
                Village village = village(server, villageId);
                int wrong = 0;
                for (var building : village.buildings()) {
                    ConstructionPlans.Plan plan = ConstructionPlans.get(server, building.blueprintId(), building.rotation())
                            .orElseThrow();
                    wrong += GameTests.wrongBlocks(server.overworld(), plan, new BlockPos(building.origin().x(),
                            building.origin().y(), building.origin().z()));
                }
                System.out.println("[oldworld-test] built " + village.buildings().size() + " rotated buildings, wrong blocks "
                        + wrong);
                check(village.buildings().size() == 5 && wrong == 0, "rotated buildings should be built right");
            });
            world.getServer().runCommand("execute as @p at @p run village instantbuild false");

            // 5b) CERCAR: duplo clique numa das 4 casas coladas = ruas em volta do BLOCO todo (x -19 em diante, z 10 a 19).
            //     A rua de baixo (sul) já existe ali; as outras 3 (norte, oeste, leste) encostam no bloco.
            int roadsBefore = world.getServer().computeOnServer(server -> village(server, villageId).roads().size());
            context.runOnClient(client -> ClientPlayNetworking.send(new SurroundRoadPayload(villageId, -15, 14)));
            world.getServer().waitFor(server -> village(server, villageId).roads().size() > roadsBefore, 100);
            world.getServer().runOnServer(server -> {
                List<Road> roads = village(server, villageId).roads();
                System.out.println("[oldworld-test] roads after surround: " + roads.size() + " " + roads);
                // As ruas são guardadas em TRECHOS (cortadas onde outra rua encosta): o lado norte pode ser vários
                // trechos seguidos; juntos, eles vão de uma ponta do bloco à outra.
                int northMin = roads.stream().filter(r -> r.alongX() && r.maxZ() == 10).mapToInt(Road::minX).min()
                        .orElse(Integer.MAX_VALUE);
                int northMax = roads.stream().filter(r -> r.alongX() && r.maxZ() == 10).mapToInt(Road::maxX).max()
                        .orElse(Integer.MIN_VALUE);
                check(northMin <= -22 && northMax >= 20, "a road should run along the north side of the whole block");
                check(roads.stream().anyMatch(r -> !r.alongX() && r.maxX() == -19), "a road should run along the west side");
                // A borda leste do bloco: a última construção colada na fila (a padaria do planejador, modular, pode ter
                // encostado nas casas e entrado no bloco).
                int blockMaxX = village(server, villageId).buildings().stream().filter(b -> b.origin().z() == 10)
                        .mapToInt(b -> b.origin().x() + 9).max().orElseThrow();
                check(roads.stream().anyMatch(r -> !r.alongX() && r.minX() == blockMaxX),
                        "a road should run along the east side (x " + blockMaxX + ")");
            });

            // 6) Na tela: botão Ruas, arrasta outra rua (no eixo Z, a oeste).
            OpenVillageViewPayload view = new OpenVillageViewPayload(villageId, "Rua", 0, y, 0, Village.DEFAULT_RADIUS);
            context.setScreen(() -> new IsometricViewScreen(view));
            context.waitTicks(20);
            context.runOnClient(client -> RoadMode.toggle(villageId));
            // Quantas ruas antes (o passo 5, cercar, já criou várias).
            List<Road> roadsBeforeDrag = world.getServer().computeOnServer(server ->
                    List.copyOf(village(server, villageId).roads()));
            int[] window = context.computeOnClient(client ->
                    new int[]{client.getWindow().getWidth(), client.getWindow().getHeight()});
            // Em cima do chão, na parte de baixo da tela (a câmera da visão mudou: o ponto antigo, 0.35 x 0.45,
            // caía no céu e a rua saía comprida até fora da área carregada).
            context.getInput().setCursorPos(window[0] * 0.45, window[1] * 0.62);
            context.waitTicks(5);
            context.getInput().holdMouse(InputConstants.MOUSE_BUTTON_LEFT);
            context.waitTicks(3);
            context.getInput().setCursorPos(window[0] * 0.33, window[1] * 0.74);
            context.waitFor(client -> RoadMode.preview() != null && RoadMode.preview().length() > 3, 100);
            System.out.println("[oldworld-test] dragging a road: " + context.computeOnClient(client -> RoadMode.preview()));
            context.takeScreenshot("road_drag");
            boolean okToPlace = context.computeOnClient(client -> RoadMode.preview().ok());
            context.getInput().releaseMouse(InputConstants.MOUSE_BUTTON_LEFT);
            if (okToPlace) {
                // A rede muda (a rua nova pode cortar ou ser cortada por outras, então não dá para contar +1).
                world.getServer().waitFor(server -> !village(server, villageId).roads().equals(roadsBeforeDrag), 100);
            }
            context.runOnClient(client -> RoadMode.stop());
            context.getInput().setCursorPos(2, 2);
            context.waitTicks(20);
            context.takeScreenshot("road_houses");
            context.setScreen(() -> null);
        }
    }

    private static Village village(MinecraftServer server, int id) {
        return VillageSavedData.get(server).findById(id).orElseThrow();
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
