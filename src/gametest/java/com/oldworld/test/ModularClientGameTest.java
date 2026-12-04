package com.oldworld.test;

import com.oldworld.client.view.IsometricViewScreen;
import com.oldworld.client.view.PlacementMode;
import com.oldworld.core.construction.Blueprint;
import com.oldworld.core.construction.BlueprintLibrary;
import com.oldworld.core.village.BlockCoord;
import com.oldworld.core.village.Village;
import com.oldworld.network.CheckPlacementPayload;
import com.oldworld.network.OpenVillageViewPayload;
import com.oldworld.world.SiteFinder;
import com.oldworld.world.VillageSavedData;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

// TESTE AUTOMÁTICO: plantas MODULARES (o .nbt é o lote inteiro; lotes modulares podem ficar colados).
//  1) Regras do terreno: outra casa modular pode ENCOSTAR no lote (x + largura), mas não sobrepor;
//     uma planta não modular (o armazém) continua precisando da margem de 2 blocos.
//  2) O ímã do fantasma (PlacementMode.snap): perto de um vizinho, encosta e alinha; longe, não muda.
//  3) Pelo caminho de verdade (o pacote do confirmar da visão), 3 casas modulares em fila, coladas.
//     Print "modular_row" com o fantasma das 3 obras.
// Roda com: .\gradlew runClientGameTest -Ptests=Modular
public class ModularClientGameTest implements FabricClientGameTest {

    // Uma variação da casa (todas são lotes modulares 9x9).
    private static final String MODULAR = "oldworld:e_house_1";
    // Uma planta NÃO modular (o armazém), para conferir que a margem continua valendo com ela.
    private static final String SIMPLE = "oldworld:e_storage_main";
    // Canto da 1ª casa: a fila de 3 vai de x -13 até 14, perto do centro da vila.
    private static final int X0 = -13;
    private static final int Z0 = 6;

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

            int villageId = world.getServer().computeOnServer(server -> {
                VillageSavedData villages = VillageSavedData.get(server);
                Village village = villages.found("Modulo", "minecraft:overworld", 0, y, 0);
                villages.setAutoBuild(village, false);
                return village.id();
            });

            // 1) Uma casa modular com o canto em (X0, Z0) e o tamanho do lote.
            int[] size = world.getServer().computeOnServer(server -> {
                Village village = village(server, villageId);
                Blueprint modular = BlueprintLibrary.get(MODULAR).orElseThrow();
                check(modular.modular(), "the modular house should have \"modular\": true");
                SiteFinder.Spot spot = SiteFinder.checkSpot(server.overworld(), village, modular, X0, Z0);
                check(spot.ok(), "the first modular house should fit at (X0, Z0): " + spot.problem());
                VillageSavedData.get(server).startConstruction(village, MODULAR, new BlockCoord(X0, spot.y(), Z0), "");
                var plan = com.oldworld.world.ConstructionPlans.get(server, MODULAR).orElseThrow();
                return new int[]{plan.size().getX(), plan.size().getZ()};
            });
            int w = size[0];
            int d = size[1];
            Map<String, String> expected = new LinkedHashMap<>();
            expected.put("modular touching (x + width)", "ok");
            expected.put("modular touching (z + depth)", "ok");
            expected.put("modular overlapping 1 block", "occupied");
            expected.put("non-modular warehouse touching", "occupied");
            Map<String, String> got = world.getServer().computeOnServer(server -> {
                ServerLevel level = server.overworld();
                Village village = village(server, villageId);
                Blueprint modular = BlueprintLibrary.get(MODULAR).orElseThrow();
                Blueprint simple = BlueprintLibrary.get(SIMPLE).orElseThrow();
                Map<String, String> results = new LinkedHashMap<>();
                results.put("modular touching (x + width)", problem(SiteFinder.checkSpot(level, village, modular, X0 + w, Z0)));
                results.put("modular touching (z + depth)", problem(SiteFinder.checkSpot(level, village, modular, X0, Z0 + d)));
                results.put("modular overlapping 1 block", problem(SiteFinder.checkSpot(level, village, modular, X0 + w - 1, Z0)));
                // O armazém (não modular) encostado, sem margem: não pode.
                results.put("non-modular warehouse touching", problem(SiteFinder.checkSpot(level, village, simple, X0 + w, Z0)));
                return results;
            });
            System.out.println("[oldworld-test] modular spot checks: " + got);
            check(got.equals(expected), "expected " + expected + ", got " + got);

            // 2) O ímã: canto 1 bloco para fora e 1 para baixo do encaixe -> encaixa; longe -> não muda.
            int[] snapped = PlacementMode.snap(X0 + w + 1, Z0 + 1, w, d, List.of(new int[]{X0, Z0, w, d}));
            System.out.println("[oldworld-test] snap: " + Arrays.toString(snapped));
            check(snapped[0] == X0 + w && snapped[1] == Z0, "the ghost should snap next to the neighbour, got "
                    + Arrays.toString(snapped));
            int[] far = PlacementMode.snap(X0 + w + 6, Z0, w, d, List.of(new int[]{X0, Z0, w, d}));
            check(far[0] == X0 + w + 6 && far[1] == Z0, "a far ghost should not move, got " + Arrays.toString(far));

            // 3) Mais duas pelo pacote do confirmar (como o clique na visão): ficam coladas em fila.
            for (int i = 1; i <= 2; i++) {
                int x = X0 + w * i;
                int expectedSites = i + 1;
                context.runOnClient(client -> ClientPlayNetworking.send(
                        new CheckPlacementPayload(villageId, "oldworld:e_house", x, Z0, true)));
                world.getServer().waitFor(server -> village(server, villageId).sites().size() == expectedSites, 100);
            }
            String row = world.getServer().computeOnServer(server -> village(server, villageId).sites().stream()
                    // Em ordem de x (as pedidas pelo jogador passam na frente na fila, H6.4).
                    .sorted(java.util.Comparator.comparingInt(s -> s.origin().x()))
                    .map(s -> s.origin().x() + "," + s.origin().z()).toList().toString());
            System.out.println("[oldworld-test] modular row: " + row);
            check(row.equals("[" + X0 + "," + Z0 + ", " + (X0 + w) + "," + Z0 + ", " + (X0 + 2 * w) + "," + Z0 + "]"), "the row should be glued, got " + row);

            OpenVillageViewPayload view = new OpenVillageViewPayload(villageId, "Modulo", 0, y, 0, 32);
            context.setScreen(() -> new IsometricViewScreen(view));
            context.getInput().setCursorPos(2, 2);
            context.waitTicks(40); // o fantasma das obras chega do servidor
            context.takeScreenshot("modular_row");
            context.setScreen(() -> null);
        }
    }

    private static String problem(SiteFinder.Spot spot) {
        return spot.ok() ? "ok" : spot.problem();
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
