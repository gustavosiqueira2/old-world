package com.oldworld.test;

import com.oldworld.core.construction.Blueprint;
import com.oldworld.core.construction.BlueprintLibrary;
import com.oldworld.core.construction.Building;
import com.oldworld.core.village.Road;
import com.oldworld.core.village.Village;
import com.oldworld.registry.ModBlocks;
import com.oldworld.world.VillageCenter;
import com.oldworld.client.view.IsometricViewScreen;
import com.mojang.blaze3d.platform.InputConstants;
import com.oldworld.world.ConstructionPlans;
import com.oldworld.world.StarterVillage;
import com.oldworld.world.VillageSavedData;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BannerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.List;

// TESTE AUTOMÁTICO (vila inicial): ao colocar o Marco da Vila, a vila já nasce com o CENTRO pronto no lugar do
// marco (o marco SOME e não há baú: os itens da vila ficam em memória), UMA rua na frente do centro e duas
// casas DIFERENTES prontas do outro lado dela. Depois, o centro faz o papel do marco:
// clique direito com a mão vazia num bloco dele abre a visão da vila. Prints: "starter_village", "center_banner", "center_click".
public class StarterVillageClientGameTest implements FabricClientGameTest {

    @Override
    public void runTest(ClientGameTestContext context) {
        if (!GameTests.shouldRun(getClass())) {
            return;
        }
        try (TestSingleplayerContext world = context.worldBuilder().create()) {
            world.getConnection().waitForChunksRender();
            world.getServer().runCommand(GameTests.SPEED); // regra do projeto: testes sempre acelerados
            world.getServer().runCommand("time set 1000");
            int y = world.getServer().computeOnServer(server -> {
                ServerLevel level = server.overworld();
                int ground = level.getHeight(Heightmap.Types.MOTION_BLOCKING, 0, 0);
                BlockPos pos = new BlockPos(0, ground, 0);
                BlockState state = ModBlocks.VILLAGE_MARKER.defaultBlockState();
                level.setBlockAndUpdate(pos, state);
                // O /setblock não chama o setPlacedBy: chama na mão, com o jogador como "quem colocou".
                ModBlocks.VILLAGE_MARKER.setPlacedBy(level, pos, state, server.getPlayerList().getPlayers().get(0),
                        ItemStack.EMPTY);

                Village village = VillageSavedData.get(server).all().getLast();
                List<String> buildings = village.buildings().stream().map(Building::blueprintId).toList();
                System.out.println("[oldworld-test] starter buildings: " + buildings + ", roads: " + village.roads()
                        + ", workforce: " + village.workforce());

                // 1) O marco sumiu e não nasceu baú nenhum (nem no mundo, nem ligado à vila).
                if (level.getBlockState(pos).is(ModBlocks.VILLAGE_MARKER) || level.getBlockState(pos.above()).is(Blocks.CHEST)
                        || !village.chests().isEmpty()) {
                    throw new AssertionError("the marker should vanish and no chest should be placed");
                }
                // 2) O centro pronto, com o marco no meio do desenho, e todos os blocos certos.
                Building center = village.buildings().stream()
                        .filter(b -> b.blueprintId().equals(StarterVillage.CENTER)).findFirst()
                        .orElseThrow(() -> new AssertionError("no village center: " + buildings));
                ConstructionPlans.Plan plan = ConstructionPlans.get(server, StarterVillage.CENTER).orElseThrow();
                BlockPos origin = new BlockPos(center.origin().x(), center.origin().y(), center.origin().z());
                int wrong = GameTests.wrongBlocks(level, plan, origin);
                if (wrong != 0) {
                    throw new AssertionError("the center has " + wrong + " wrong blocks");
                }
                if (pos.getX() - origin.getX() != plan.size().getX() / 2 || pos.getZ() - origin.getZ() != plan.size().getZ() / 2) {
                    throw new AssertionError("the marker should be in the middle of the center, origin " + origin);
                }
                // 2b) Os banners vêm com o DESENHO da planta (dados extras do bloco), não lisos.
                if (!(level.getBlockEntity(origin.offset(4, 4, 7)) instanceof BannerBlockEntity banner)
                        || banner.getPatterns().layers().isEmpty()) {
                    throw new AssertionError("the center banner should keep its patterns");
                }
                // 3) UMA rua só (todas ligadas), reta, encostada na frente do centro (o norte: a planta não tem
                // Marcador de Frente) e passando dele dos dois lados.
                if (village.roads().size() != 1) {
                    throw new AssertionError("expected 1 road in front of the center, got " + village.roads());
                }
                Road road = village.roads().getFirst();
                if (!road.alongX() || road.maxZ() != origin.getZ() || road.minX() >= origin.getX()
                        || road.maxX() < origin.getX() + plan.size().getX()) {
                    throw new AssertionError("the road should run along the front of the center: " + road
                            + ", center origin " + origin);
                }
                // 4) Duas casas diferentes do grupo, prontas e certas bloco a bloco.
                List<Building> houses = village.buildings().stream()
                        .filter(b -> BlueprintLibrary.get(b.blueprintId()).map(Blueprint::group)
                                .map(StarterVillage.HOUSE_GROUP::equals).orElse(false))
                        .toList();
                if (houses.size() != 2 || houses.get(0).blueprintId().equals(houses.get(1).blueprintId())) {
                    throw new AssertionError("expected 2 different houses, got " + buildings);
                }
                for (Building house : houses) {
                    ConstructionPlans.Plan housePlan = ConstructionPlans.get(server, house.blueprintId(), house.rotation())
                            .orElseThrow();
                    int wrongHouse = GameTests.wrongBlocks(level, housePlan,
                            new BlockPos(house.origin().x(), house.origin().y(), house.origin().z()));
                    if (wrongHouse != 0) {
                        throw new AssertionError(house.blueprintId() + " has " + wrongHouse + " wrong blocks");
                    }
                }
                // Nenhuma obra sobrando na fila.
                if (!village.sites().isEmpty()) {
                    throw new AssertionError("no site should be left: " + village.sites());
                }
                // 5) O chão do centro é "do centro" (o clique acha a vila); fora dele, não.
                if (VillageCenter.villageWithCenterAt(level, new BlockPos(0, ground - 1, 3)).isEmpty()
                        || VillageCenter.villageWithCenterAt(level, new BlockPos(0, ground - 1, 40)).isPresent()) {
                    throw new AssertionError("only the center blocks should open the village view");
                }
                return ground;
            });
            // De cima, olhando para baixo, para ver a vila inteira.
            world.getServer().runCommand("tp @p 0 " + (y + 50) + " 30 180 60");
            context.waitTicks(20);
            world.getConnection().waitForChunksRender();
            context.takeScreenshot("starter_village");

            // De perto, de frente para um banner do centro (no norte dele), para ver o desenho.
            world.getServer().runCommand("tp @p -5.5 " + (y + 2) + " -9.5 0 0");
            context.waitTicks(20);
            world.getConnection().waitForChunksRender();
            context.takeScreenshot("center_banner");

            // CLIQUE DIREITO de verdade, com a mão vazia, no chão do centro (na rua do meio, olhando para baixo).
            world.getServer().runCommand("tp @p 0.5 " + y + " 3.5 0 90");
            context.waitTicks(10);
            context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_RIGHT);
            context.waitFor(client -> client.gui.screen() instanceof IsometricViewScreen, 100);
            context.waitTicks(20);
            context.takeScreenshot("center_click");
        }
    }

}
