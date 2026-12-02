package com.oldworld.test;

import com.mojang.blaze3d.platform.InputConstants;
import com.oldworld.client.view.BuildMenu;
import com.oldworld.client.view.BuildingHighlight;
import com.oldworld.client.view.BuildingInfoPanel;
import com.oldworld.client.view.IsometricViewScreen;
import com.oldworld.client.view.PlacementMode;
import com.oldworld.core.construction.BlueprintLibrary;
import com.oldworld.core.village.BlockCoord;
import com.oldworld.core.village.Village;
import com.oldworld.network.CheckPlacementPayload;
import com.oldworld.network.OpenVillageViewPayload;
import com.oldworld.world.VillageSavedData;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.levelgen.Heightmap;

// TESTE AUTOMÁTICO: a FAZENDA nova (casa principal + campos 3x3 ligados).
//  1) O campo não aparece no menu de construção (é parte da fazenda).
//  2) No painel de informações da fazenda: "Campos: 0/20" e o botão com o trigo; clicar começa a posicionar
//     o campo LIGADO à fazenda (print "farm_panel").
//  3) Encaixe: o campo gruda na grade da fazenda (colado nela); campo solto (sem encostar) é recusado.
//  4) Arrastando: os campos ficam ligados à fazenda (em cadeia), e o limite é 20.
//  5) Sem fazenda (link errado): o campo não pode.
// Roda com: .\gradlew runClientGameTest -Ptests=Farm
public class FarmClientGameTest implements FabricClientGameTest {

    private static final String MAIN = "oldworld:e_fac_wheat_main";
    private static final String FIELD = "oldworld:e_fac_wheat_field";
    private static final int MAIN_X = 10;
    private static final int MAIN_Z = -20;

    @Override
    public void runTest(ClientGameTestContext context) {
        if (!GameTests.shouldRun(getClass())) {
            return;
        }
        try (TestSingleplayerContext world = context.worldBuilder().create()) {
            world.getConnection().waitForChunksRender();
            world.getServer().runCommand(GameTests.SPEED); // regra do projeto: testes sempre acelerados (500 ticks/s)
            int y = world.getServer().computeOnServer(server ->
                    server.overworld().getHeight(Heightmap.Types.MOTION_BLOCKING, 0, 0));
            int villageId = world.getServer().computeOnServer(server -> {
                VillageSavedData villages = VillageSavedData.get(server);
                Village village = villages.found("Fazenda", "minecraft:overworld", 0, y, 0);
                villages.setAutoBuild(village, false);
                return village.id();
            });
            world.getServer().runCommand("village build " + MAIN + " " + MAIN_X + " " + (y + 1) + " " + MAIN_Z);
            String link = MAIN_X + "," + y + "," + MAIN_Z;
            BlockCoord main = new BlockCoord(MAIN_X, y, MAIN_Z);

            // 1) Campo fora do menu.
            world.getServer().runOnServer(server -> check(BlueprintLibrary.get(FIELD).orElseThrow().isPart(),
                    "the field should be a part of the farm"));

            // 2) Painel da fazenda com o botão do campo.
            OpenVillageViewPayload view = new OpenVillageViewPayload(villageId, "Fazenda", 0, y, 0, 32);
            context.setScreen(() -> new IsometricViewScreen(view));
            context.waitFor(client -> BuildingHighlight.select(MAIN, MAIN_X, y, MAIN_Z), 100);
            context.waitFor(client -> BuildingInfoPanel.info() != null && BuildingInfoPanel.info().fields().present(), 100);
            context.getInput().setCursorPos(2, 2);
            context.waitTicks(10);
            context.takeScreenshot("farm_panel");
            String fieldsText = context.computeOnClient(client -> BuildingInfoPanel.info().fields().count() + "/"
                    + BuildingInfoPanel.info().fields().max());
            System.out.println("[oldworld-test] farm fields: " + fieldsText);
            check(fieldsText.equals("0/20"), "the farm should start with 0/20 fields, got " + fieldsText);
            // O grupo "trabalho" da barra de construção aberto: o botão do campo não pode fechá-lo.
            context.runOnClient(client -> BuildMenu.toggleGroup(BuildMenu.GROUP_WORK));
            int[] button = context.computeOnClient(client -> BuildingInfoPanel.addFieldButton());
            check(button != null, "the plant-a-field button should be on the screen");
            double scale = context.computeOnClient(client -> client.getWindow().getGuiScale());
            context.getInput().setCursorPos((button[0] + button[2] / 2.0) * scale, (button[1] + button[3] / 2.0) * scale);
            context.waitTicks(3);
            context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
            context.waitTicks(3);
            String mode = context.computeOnClient(client -> PlacementMode.blueprintId() + " link " + PlacementMode.link());
            System.out.println("[oldworld-test] after the button: " + mode);
            check(mode.equals(FIELD + " link " + link), "the button should start placing a linked field, got " + mode);
            check(context.computeOnClient(client -> BuildMenu.GROUP_WORK.equals(BuildMenu.openGroup())),
                    "the build bar group should stay open while placing a field");
            context.runOnClient(client -> PlacementMode.cancel());
            context.setScreen(() -> null);

            // 3) ENCAIXE: um campo com o canto torto (1 bloco fora da grade) gruda na grade da fazenda e fica
            //    colado nela; um campo LONGE (sem encostar na fazenda nem em campo dela) é recusado.
            int fx = MAIN_X + 9;
            context.runOnClient(client -> ClientPlayNetworking.send(new CheckPlacementPayload(villageId, FIELD, fx + 1,
                    MAIN_Z + 1, fx + 1, MAIN_Z + 1, true, link)));
            world.getServer().waitFor(server -> village(server, villageId).sites().size() == 1, 100);
            String snapped = world.getServer().computeOnServer(server -> {
                var site = village(server, villageId).sites().getFirst();
                return site.origin().x() + "," + site.origin().z() + " linked " + site.linkedTo();
            });
            System.out.println("[oldworld-test] snapped field: " + snapped);
            check(snapped.startsWith(fx + "," + MAIN_Z + " "), "the field should snap next to the farm, got " + snapped);
            context.runOnClient(client -> ClientPlayNetworking.send(new CheckPlacementPayload(villageId, FIELD, MAIN_X - 20,
                    MAIN_Z + 30, MAIN_X - 20, MAIN_Z + 30, true, link)));
            context.waitTicks(20);
            check(world.getServer().computeOnServer(server -> village(server, villageId).sites().size()) == 1,
                    "a field that does not touch the farm should not be placed");

            // 4) Uma área de 5 x 5 campos (25) encostada na fazenda: só entram até completar 20 (1 já existe e
            //    ocupa o primeiro lugar da área), todos ligados a ela, em cadeia.
            context.runOnClient(client -> ClientPlayNetworking.send(new CheckPlacementPayload(villageId, FIELD, fx, MAIN_Z,
                    fx + 12, MAIN_Z + 12, true, link)));
            world.getServer().waitFor(server -> village(server, villageId).sites().size() >= 20, 100);
            context.waitTicks(5);
            int linked = world.getServer().computeOnServer(server -> village(server, villageId).linkedCount(main, FIELD));
            int sites = world.getServer().computeOnServer(server -> village(server, villageId).sites().size());
            System.out.println("[oldworld-test] fields linked: " + linked + ", sites " + sites);
            check(linked == 20 && sites == 20, "only 20 fields should be linked to the farm, got " + linked + " / " + sites);

            // 5) Link errado: nada.
            context.runOnClient(client -> ClientPlayNetworking.send(new CheckPlacementPayload(villageId, FIELD, -20, 20,
                    -20, 20, true, "1,2,3")));
            context.waitTicks(20);
            int after = world.getServer().computeOnServer(server -> village(server, villageId).sites().size());
            check(after == 20, "a field without its farm should not be placed");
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
