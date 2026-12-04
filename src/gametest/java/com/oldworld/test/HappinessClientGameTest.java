package com.oldworld.test;

import com.oldworld.client.view.IsometricViewScreen;
import com.oldworld.client.view.VillagePanels;
import com.oldworld.core.construction.Blueprint;
import com.oldworld.core.construction.BlueprintLibrary;
import com.oldworld.core.construction.Building;
import com.oldworld.core.construction.ConstructionSite;
import com.oldworld.core.village.BlockCoord;
import com.oldworld.core.village.Village;
import com.oldworld.network.OpenVillageViewPayload;
import com.oldworld.registry.ModBlocks;
import com.oldworld.world.SiteFinder;
import com.oldworld.world.VillageBuffs;
import com.oldworld.world.VillageSavedData;
import com.oldworld.world.VillageWork;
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
import java.util.Set;

// TESTE AUTOMÁTICO (FELICIDADE): o bar ("happiness": 1, "reach": 40) dá +1 de felicidade por CASA PRONTA
// no alcance dele pelas ruas.
//  1) Vila inicial pelo marco (centro, a rua da frente e 2 casas do outro lado): felicidade 0 (sem bar).
//  2) Um bar pronto encostado na mesma rua, depois da ponta do centro: as 2 casas ficam no alcance -> 2.
//  3) Um 2º bar na outra ponta, alcançando as MESMAS casas: o efeito não repete. Cada casa tem a lista de
//     buffs {bar} (sem repetidos) e a felicidade continua 2.
//  4) O painel do topo da visão mostra o 2 (print "happiness").
public class HappinessClientGameTest implements FabricClientGameTest {

    private static final String BAR = "oldworld:e_strut_bar";

    // Um bar pronto alinhado com a rua perto de (x, z), construído na hora.
    private static void buildBar(MinecraftServer server, ServerLevel level, VillageSavedData villages, Village village,
                                 double x, double z) {
        Blueprint bar = BlueprintLibrary.get(BAR).orElseThrow();
        SiteFinder.Aligned a = SiteFinder.alignToRoad(server, village, bar, x, z)
                .orElseThrow(() -> new AssertionError("the bar should align to the front road"));
        SiteFinder.Spot spot = SiteFinder.checkSpot(level, village, bar, a.x(), a.z(), a.rotation());
        if (!spot.ok()) {
            throw new AssertionError("no room for the bar at " + x + ": " + spot.problem());
        }
        ConstructionSite site = villages.startConstruction(village, BAR, new BlockCoord(a.x(), spot.y(), a.z()),
                "test", a.rotation(), null);
        villages.markStarted(site);
        if (!VillageWork.buildQuietly(level, villages, village, site)) {
            throw new AssertionError("the bar should be built");
        }
    }

    @Override
    public void runTest(ClientGameTestContext context) {
        if (!GameTests.shouldRun(getClass())) {
            return;
        }
        try (TestSingleplayerContext world = context.worldBuilder().create()) {
            world.getConnection().waitForChunksRender();
            world.getServer().runCommand(GameTests.SPEED); // regra do projeto: testes sempre acelerados
            world.getServer().runCommand("time set 1000");
            OpenVillageViewPayload view = world.getServer().computeOnServer(server -> {
                ServerLevel level = server.overworld();
                int ground = level.getHeight(Heightmap.Types.MOTION_BLOCKING, 0, 0);
                BlockPos pos = new BlockPos(0, ground, 0);
                BlockState state = ModBlocks.VILLAGE_MARKER.defaultBlockState();
                level.setBlockAndUpdate(pos, state);
                ModBlocks.VILLAGE_MARKER.setPlacedBy(level, pos, state, server.getPlayerList().getPlayers().get(0),
                        ItemStack.EMPTY);
                VillageSavedData villages = VillageSavedData.get(server);
                Village village = villages.all().getLast();

                // 1) Sem bar, sem felicidade.
                int before = VillageBuffs.happiness(server, village);
                if (before != 0) {
                    throw new AssertionError("no bar: expected happiness 0, got " + before);
                }

                // 2) O bar do lado do centro, encostado na rua da frente (ela corre no eixo X, ao norte do
                // centro), depois da ponta leste dele. O mesmo alinhamento do jogador (frente para a rua).
                int roadZ = village.roads().getFirst().z1();
                buildBar(server, level, villages, village, 22, roadZ + 8);
                int one = VillageBuffs.happiness(server, village);
                System.out.println("[oldworld-test] happiness with 1 bar: " + one);
                if (one != 2) {
                    throw new AssertionError("bar reaching the 2 starter houses: expected happiness 2, got " + one);
                }

                // 3) O 2º bar, na ponta oeste: alcança as mesmas 2 casas, mas o buff "bar" não repete.
                buildBar(server, level, villages, village, -22, roadZ + 8);
                int two = VillageBuffs.happiness(server, village);
                List<Building> houses = village.buildings().stream()
                        .filter(b -> BlueprintLibrary.get(b.blueprintId()).map(Blueprint::group)
                                .map("oldworld:e_house"::equals).orElse(false))
                        .toList();
                List<Set<String>> lists = houses.stream()
                        .map(h -> VillageBuffs.of(server, village).of(h.id())).toList();
                System.out.println("[oldworld-test] happiness with 2 bars: " + two + ", house buffs: " + lists);
                if (two != 2 || houses.size() != 2 || !lists.stream().allMatch(Set.of(BAR)::equals)) {
                    throw new AssertionError("two bars on the same houses: expected happiness 2 and buffs [bar], got "
                            + two + ", " + lists);
                }
                return OpenVillageViewPayload.of(village);
            });

            // 4) A visão aberta: o painel do topo pede o resumo e mostra a felicidade.
            world.getServer().runCommand("tp @p 22 " + (view.y() + 2) + " 10");
            context.setScreen(() -> new IsometricViewScreen(view));
            context.waitFor(client -> VillagePanels.shownHappiness() == 2, 200);
            context.waitTicks(20);
            context.takeScreenshot("happiness");
            context.setScreen(() -> null);
        }
    }
}
