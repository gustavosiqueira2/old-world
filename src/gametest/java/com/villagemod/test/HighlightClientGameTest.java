package com.villagemod.test;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.core.BlockPos;
import com.villagemod.registry.ModEntities;
import com.villagemod.core.village.SettlerKind;
import com.villagemod.content.entity.SettlerEntity;
import com.villagemod.network.BuildingInfoPayload;
import com.villagemod.client.view.BuildingInfoPanel;
import com.villagemod.client.view.BuildingHighlight;
import com.villagemod.client.view.IsometricViewScreen;
import com.villagemod.core.village.Village;
import com.villagemod.network.OpenVillageViewPayload;
import com.villagemod.network.VillageBuildingsPayload;
import com.villagemod.world.ConstructionPlans;
import com.villagemod.world.VillageSavedData;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.Vec3i;
import net.minecraft.world.level.levelgen.Heightmap;

// TESTE AUTOMÁTICO: destaque da construção embaixo do mouse na visão isométrica.
// A vila é fundada bem no meio da padaria, então o centro da tela (para onde a câmera olha) cai nela.
//  1) mouse no centro da tela -> a padaria fica destacada (print);
//  2) clique -> o painel de informações (canto inferior direito) mostra a padaria e o padeiro (print);
//  3) mouse no canto de cima da tela (céu) -> nada destacado; 4) ESC tira a seleção sem fechar a visão.
public class HighlightClientGameTest implements FabricClientGameTest {

    private static final String BAKERY = "villagemod:e_fac_bread";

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
                    ConstructionPlans.get(server, BAKERY).orElseThrow().size());
            int bx = 4;
            int bz = 4;
            int centerX = bx + size.getX() / 2;
            int centerZ = bz + size.getZ() / 2;
            int villageId = world.getServer().computeOnServer(server -> {
                VillageSavedData villages = VillageSavedData.get(server);
                Village village = villages.found("Destaque", "minecraft:overworld", centerX, y, centerZ);
                villages.setAutoBuild(village, false);
                // Um padeiro, para o painel ter quem mostrar.
                SettlerEntity settler = ModEntities.SETTLER.spawn(server.overworld(), s -> s.joinVillage(village),
                        new BlockPos(centerX, y, centerZ - 8), EntitySpawnReason.MOB_SUMMONED, false, false);
                settler.assignKind(SettlerKind.MAN);
                villages.addResident(village, settler.getUUID(), SettlerKind.MAN.id());
                return village.id();
            });
            world.getServer().runCommand("village build " + BAKERY + " " + bx + " " + (y + 1) + " " + bz);
            world.getConnection().waitForChunksRender();

            OpenVillageViewPayload view = new OpenVillageViewPayload(villageId, "Destaque", centerX, y, centerZ, 32);
            context.setScreen(() -> new IsometricViewScreen(view));
            context.waitTicks(40); // o formato das construções chega do servidor

            // 1) Mouse no centro da janela.
            int[] window = context.computeOnClient(client ->
                    new int[]{client.getWindow().getWidth(), client.getWindow().getHeight()});
            context.getInput().setCursorPos(window[0] / 2.0, window[1] / 2.0);
            context.waitTicks(5);
            String centre = context.computeOnClient(client -> describe(BuildingHighlight.hovered()));
            System.out.println("[villagemod-test] hovered at centre: " + centre);
            context.takeScreenshot("highlight_bakery");
            if (!centre.equals(BAKERY)) {
                throw new AssertionError("the bakery should be highlighted, got " + centre);
            }

            // 2) Clique na padaria: o painel de informações recebe os dados (print).
            context.getInput().pressMouse(0); // 0 = botão esquerdo
            context.waitTicks(60);
            String panel = context.computeOnClient(client -> {
                BuildingInfoPayload info = BuildingInfoPanel.info();
                return info == null ? "nothing" : info.blueprintId() + " site=" + info.site() + " workers="
                        + info.workers().size() + "/" + info.slots() + " status=" + info.status()
                        + " recipe=" + info.inputs() + "->" + info.outputs();
            });
            System.out.println("[villagemod-test] info panel: " + panel);
            context.takeScreenshot("building_info");
            if (!panel.startsWith(BAKERY + " site=false workers=1/1")) {
                throw new AssertionError("the info panel should show the bakery with its baker, got " + panel);
            }

            // 3) Mouse no alto da janela (céu).
            context.getInput().setCursorPos(window[0] / 2.0, 2);
            context.waitTicks(5);
            String sky = context.computeOnClient(client -> describe(BuildingHighlight.hovered()));
            System.out.println("[villagemod-test] hovered at the top: " + sky);
            if (!sky.equals("nothing")) {
                throw new AssertionError("nothing should be highlighted in the sky, got " + sky);
            }
            // 4) ESC tira a seleção (e a visão continua aberta).
            context.getInput().pressKey(InputConstants.KEY_ESCAPE);
            context.waitTicks(2);
            boolean stillOpen = context.computeOnClient(client -> IsometricViewScreen.active() != null
                    && BuildingHighlight.selected() == null);
            if (!stillOpen) {
                throw new AssertionError("ESC should only clear the selection");
            }
            // 5) O botão 1 também seleciona (no PC do usuário o clique esquerdo chega como botão 1).
            context.getInput().setCursorPos(window[0] / 2.0, window[1] / 2.0);
            context.waitTicks(3);
            context.getInput().pressMouse(1);
            context.waitTicks(3);
            boolean selectedWithButton1 = context.computeOnClient(client -> BuildingHighlight.selected() != null);
            System.out.println("[villagemod-test] selected with button 1: " + selectedWithButton1);
            if (!selectedWithButton1) {
                throw new AssertionError("button 1 should also select the building");
            }
            context.setScreen(() -> null);
        }
    }

    private static String describe(VillageBuildingsPayload.Shape shape) {
        return shape == null ? "nothing" : shape.blueprintId();
    }
}
