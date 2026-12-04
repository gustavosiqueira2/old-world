package com.oldworld.test;

import com.mojang.blaze3d.platform.InputConstants;
import com.oldworld.client.view.BuildingHighlight;
import com.oldworld.client.view.BuildingInfoPanel;
import com.oldworld.client.view.IsometricViewScreen;
import com.oldworld.core.construction.Building;
import com.oldworld.core.village.Village;
import com.oldworld.network.BuildingInfoPayload;
import com.oldworld.network.OpenVillageViewPayload;
import com.oldworld.world.ConstructionPlans;
import com.oldworld.world.VillageSavedData;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;

// TESTE AUTOMÁTICO: o PINCEL do painel de informações troca o modelo da casa pronta.
//  1) casa e_house_6 pronta, selecionada na visão -> o painel mostra o pincel (próximo = e_house_1, volta ao começo);
//  2) clique no pincel com o mouse -> a casa vira e_house_1 na hora: os blocos do mundo são os da planta nova
//     e o painel continua mostrando a mesma casa;
//  3) outro clique -> e_house_2.
// Em todas as trocas: a casa mantém o MESMO número de identidade (Building.id) e nenhum item cai no chão
// (antes, a cama do modelo antigo se quebrava sozinha e soltava o item).
public class RestyleClientGameTest implements FabricClientGameTest {

    private static final String HOUSE_6 = "oldworld:e_house_6";
    private static final String HOUSE_1 = "oldworld:e_house_1";
    private static final String HOUSE_2 = "oldworld:e_house_2";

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
            Vec3i size = world.getServer().computeOnServer(server ->
                    ConstructionPlans.get(server, HOUSE_6).orElseThrow().size());
            int bx = 4;
            int bz = 4;
            int centerX = bx + size.getX() / 2;
            int centerZ = bz + size.getZ() / 2;
            int villageId = world.getServer().computeOnServer(server -> {
                VillageSavedData villages = VillageSavedData.get(server);
                Village village = villages.found("Pincel", "minecraft:overworld", centerX, y, centerZ);
                villages.setAutoBuild(village, false);
                return village.id();
            });
            world.getServer().runCommand("village build " + HOUSE_6 + " " + bx + " " + (y + 1) + " " + bz);
            world.getConnection().waitForChunksRender();

            OpenVillageViewPayload view = new OpenVillageViewPayload(villageId, "Pincel", centerX, y, centerZ, 32);
            context.setScreen(() -> new IsometricViewScreen(view));
            context.waitTicks(40); // o formato das construções chega do servidor

            // 1) Seleciona a casa; o painel recebe o próximo modelo e desenha o pincel.
            int houseId = world.getServer().computeOnServer(server -> house(server, villageId).id());
            BlockPos origin = world.getServer().computeOnServer(server -> {
                Building house = house(server, villageId);
                return new BlockPos(house.origin().x(), house.origin().y(), house.origin().z());
            });
            context.waitFor(client -> BuildingHighlight.select(HOUSE_6, origin.getX(), origin.getY(), origin.getZ()), 100);
            context.waitFor(client -> {
                BuildingInfoPayload info = BuildingInfoPanel.info();
                return info != null && BuildingInfoPanel.restyleButton() != null;
            }, 100);
            String next = context.computeOnClient(client -> BuildingInfoPanel.info().nextStyle());
            System.out.println("[oldworld-test] next style of e_house_6: " + next);
            context.takeScreenshot("restyle_button");
            check(next.equals(HOUSE_1), "the next style of e_house_6 should be e_house_1, got " + next);

            // 2) Clique no pincel com o mouse de verdade.
            clickBrush(context);
            // Sem piscar: logo depois do clique o painel ainda tem as informações (não volta a "Carregando...").
            boolean kept = context.computeOnClient(client -> BuildingInfoPanel.info() != null);
            check(kept, "the panel should keep its info while the new style loads (no flicker)");
            world.getServer().waitFor(server -> house(server, villageId).blueprintId().equals(HOUSE_1), 100);
            checkBlocks(world, villageId, HOUSE_1);
            checkSameHouse(world, villageId, houseId, origin);
            context.waitFor(client -> {
                BuildingInfoPayload info = BuildingInfoPanel.info();
                return info != null && info.blueprintId().equals(HOUSE_1);
            }, 100);
            String selected = context.computeOnClient(client -> BuildingHighlight.selected() == null
                    ? "nothing" : BuildingHighlight.selected().blueprintId());
            System.out.println("[oldworld-test] after the brush: " + selected);
            check(selected.equals(HOUSE_1), "the panel should keep the house selected, got " + selected);
            context.waitTicks(10);
            context.takeScreenshot("restyle_house_1");

            // 3) Outro clique: e_house_2.
            context.waitFor(client -> BuildingInfoPanel.restyleButton() != null, 100);
            clickBrush(context);
            world.getServer().waitFor(server -> house(server, villageId).blueprintId().equals(HOUSE_2), 100);
            checkBlocks(world, villageId, HOUSE_2);
            checkSameHouse(world, villageId, houseId, origin);
            int houses = world.getServer().computeOnServer(server -> VillageSavedData.get(server)
                    .findById(villageId).orElseThrow().buildings().size());
            check(houses == 1, "the village should still have 1 building, got " + houses);
            context.setScreen(() -> null);
        }
    }

    // Clica no meio do pincel (posição da GUI -> pixels da janela).
    private static void clickBrush(ClientGameTestContext context) {
        double[] pos = context.computeOnClient(client -> {
            int[] area = BuildingInfoPanel.restyleButton();
            double scale = client.getWindow().getGuiScale();
            return new double[]{(area[0] + area[2] / 2.0) * scale, (area[1] + area[3] / 2.0) * scale};
        });
        context.getInput().setCursorPos(pos[0], pos[1]);
        context.waitTicks(2);
        context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
    }

    private static Building house(MinecraftServer server, int villageId) {
        return VillageSavedData.get(server).findById(villageId).orElseThrow().buildings().getFirst();
    }

    // A casa continua com o mesmo número, e não há nenhum item solto no chão em volta dela.
    private static void checkSameHouse(TestSingleplayerContext world, int villageId, int houseId, BlockPos origin) {
        String result = world.getServer().computeOnServer(server -> {
            int id = house(server, villageId).id();
            int items = server.overworld().getEntitiesOfClass(ItemEntity.class,
                    new AABB(origin).inflate(16)).size();
            return id + "," + items;
        });
        System.out.println("[oldworld-test] id before " + houseId + ", after (id,items on the ground): " + result);
        check(result.equals(houseId + ",0"), "the house should keep id " + houseId + " and drop nothing, got " + result);
    }

    // Os blocos do mundo são os da planta nova (com o giro da casa)?
    private static void checkBlocks(TestSingleplayerContext world, int villageId, String blueprintId) {
        String wrong = world.getServer().computeOnServer(server -> {
            Building house = house(server, villageId);
            ConstructionPlans.Plan plan = ConstructionPlans.get(server, blueprintId, house.rotation()).orElseThrow();
            BlockPos origin = new BlockPos(house.origin().x(), house.origin().y(), house.origin().z());
            int bad = 0;
            for (ConstructionPlans.Step step : plan.buildOrder()) {
                if (!server.overworld().getBlockState(origin.offset(step.relative())).equals(step.state())) {
                    bad++;
                }
            }
            return bad + " of " + plan.buildOrder().size();
        });
        System.out.println("[oldworld-test] " + blueprintId + " wrong blocks: " + wrong);
        check(wrong.startsWith("0 of"), blueprintId + " should be built exactly, wrong blocks: " + wrong);
    }

    private static void check(boolean ok, String message) {
        if (!ok) {
            throw new AssertionError(message);
        }
    }
}
