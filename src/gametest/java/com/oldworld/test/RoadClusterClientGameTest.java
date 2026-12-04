package com.oldworld.test;

import com.mojang.blaze3d.platform.InputConstants;
import com.oldworld.client.view.BuildingHighlight;
import com.oldworld.client.view.BuildingInfoPanel;
import com.oldworld.client.view.IsometricViewScreen;
import com.oldworld.core.village.Road;
import com.oldworld.core.village.Village;
import com.oldworld.network.OpenVillageViewPayload;
import com.oldworld.network.PlaceRoadPayload;
import com.oldworld.world.VillageSavedData;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.List;

// TESTE AUTOMÁTICO: as ruas viram TRECHOS (cortadas em todo encontro) que dá para selecionar e apagar.
//  1) Um L (duas ruas que se encontram na quina) = 2 trechos. Uma cruz (+) = 4 trechos (cada rua cortada no meio).
//  2) Na visão: seleciona a perna de baixo do L, o painel mostra "Apagar rua"; clique com o mouse -> sobra o I:
//     a outra perna continua inteira (com a quina), e o chão da perna apagada volta a ser terreno.
//  3) Na cruz: apaga as duas pernas de uma rua -> a outra rua volta a ser UM trecho só (os pedaços se juntam),
//     e o chão do cruzamento continua rua (é dela).
// Roda com: .\gradlew runClientGameTest -Ptests=RoadCluster
public class RoadClusterClientGameTest implements FabricClientGameTest {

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
                Village village = villages.found("Trechos", "minecraft:overworld", 0, y, 0);
                villages.setAutoBuild(village, false);
                return village.id();
            });

            // 1) O L: rua em z = 8 de x 10 a 30, e rua em x = 30 de z 8 a 28 (começa na quina da primeira).
            place(context, world, villageId, 10, 8, 30, 8);
            place(context, world, villageId, 30, 8, 30, 28);
            //    A cruz: rua em z = -12 de x -32 a -8, e rua em x = -20 de z -24 a 0 (cruza no meio).
            place(context, world, villageId, -32, -12, -8, -12);
            place(context, world, villageId, -20, -24, -20, 0);
            String roads = world.getServer().computeOnServer(server -> village(server, villageId).roads().toString());
            System.out.println("[oldworld-test] stretches: " + roads);
            int count = world.getServer().computeOnServer(server -> village(server, villageId).roads().size());
            check(count == 6, "the L should be 2 stretches and the cross 4, got " + count + ": " + roads);

            // 2) Na visão: seleciona a perna de baixo do L (x = 30, z = 20) e clica em "Apagar rua".
            OpenVillageViewPayload view = new OpenVillageViewPayload(villageId, "Trechos", 10, y, 10, 48);
            context.setScreen(() -> new IsometricViewScreen(view));
            context.waitTicks(40); // os formatos (construções e trechos) chegam do servidor
            context.waitFor(client -> BuildingHighlight.selectRoad(30, 20), 100);
            context.waitFor(client -> BuildingInfoPanel.deleteRoadButton() != null, 100);
            context.waitTicks(5);
            context.takeScreenshot("road_stretch_selected");
            clickDelete(context);
            world.getServer().waitFor(server -> village(server, villageId).roads().size() == 5, 100);
            world.getServer().runOnServer(server -> {
                List<Road> left = village(server, villageId).roads();
                System.out.println("[oldworld-test] after deleting the L leg: " + left);
                check(left.stream().noneMatch(r -> covers(r, 30, 20)), "the deleted leg should be gone");
                check(left.stream().anyMatch(r -> r.alongX() && r.z1() == 8 && r.minX() == 10 && r.maxX() == 31),
                        "the other leg of the L (the I) should stay whole, with the corner");
                check(!ground(server, 30, 20).equals("minecraft:dirt_path"),
                        "the ground of the deleted leg should go back to terrain, got " + ground(server, 30, 20));
                check(ground(server, 20, 8).equals("minecraft:dirt_path"), "the I should still be a road");
                check(ground(server, 30, 8).equals("minecraft:dirt_path"), "the corner belongs to the I and stays");
                System.out.println("[oldworld-test] ground where the leg was: " + ground(server, 30, 20));
            });
            check(context.computeOnClient(client -> BuildingHighlight.selected() == null),
                    "the deleted stretch should not stay selected");

            // 3) A cruz: apaga as duas pernas da rua em x = -20 (pelo painel, sem mouse).
            deleteAt(context, world, villageId, -20, -20, 4);
            deleteAt(context, world, villageId, -20, -4, 2);
            world.getServer().runOnServer(server -> {
                List<Road> left = village(server, villageId).roads();
                System.out.println("[oldworld-test] after deleting the cross legs: " + left);
                check(left.stream().anyMatch(r -> r.alongX() && r.z1() == -12 && r.minX() == -32 && r.maxX() == -7),
                        "the road at z -12 should be ONE stretch again");
                check(ground(server, -20, -12).equals("minecraft:dirt_path"), "the crossing belongs to the other road");
                check(!ground(server, -20, -20).equals("minecraft:dirt_path"), "the deleted leg should be terrain");
            });
            context.waitTicks(20);
            context.takeScreenshot("road_stretch_deleted");
            context.setScreen(() -> null);
        }
    }

    // Faz uma rua pelo pacote (como o soltar do arraste) e espera ela aparecer.
    private static void place(ClientGameTestContext context, TestSingleplayerContext world, int villageId,
                              int x1, int z1, int x2, int z2) {
        List<Road> before = world.getServer().computeOnServer(server -> List.copyOf(village(server, villageId).roads()));
        context.runOnClient(client -> ClientPlayNetworking.send(new PlaceRoadPayload(villageId, x1, z1, x2, z2, true)));
        world.getServer().waitFor(server -> !village(server, villageId).roads().equals(before), 100);
    }

    // Seleciona o trecho que cobre (x, z) e aperta "Apagar rua" pelo gancho do painel; espera sobrar "expected".
    private static void deleteAt(ClientGameTestContext context, TestSingleplayerContext world, int villageId,
                                 int x, int z, int expected) {
        context.waitFor(client -> BuildingHighlight.selectRoad(x, z), 100);
        context.runOnClient(client -> BuildingInfoPanel.deleteRoad(villageId, BuildingHighlight.selected()));
        world.getServer().waitFor(server -> village(server, villageId).roads().size() == expected, 100);
        context.waitTicks(10); // os formatos novos chegam
    }

    // Clica no meio do botão "Apagar rua" com o mouse (posição da GUI -> pixels da janela).
    private static void clickDelete(ClientGameTestContext context) {
        double[] pos = context.computeOnClient(client -> {
            int[] area = BuildingInfoPanel.deleteRoadButton();
            double scale = client.getWindow().getGuiScale();
            return new double[]{(area[0] + area[2] / 2.0) * scale, (area[1] + area[3] / 2.0) * scale};
        });
        context.getInput().setCursorPos(pos[0], pos[1]);
        context.waitTicks(2);
        context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
    }

    private static boolean covers(Road r, int x, int z) {
        return x >= r.minX() && x < r.maxX() && z >= r.minZ() && z < r.maxZ();
    }

    // O bloco do chão na coluna (x, z), como id ("minecraft:dirt_path").
    private static String ground(MinecraftServer server, int x, int z) {
        var level = server.overworld();
        BlockPos pos = new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1, z);
        return BuiltInRegistries.BLOCK.getKey(level.getBlockState(pos).getBlock()).toString();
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
