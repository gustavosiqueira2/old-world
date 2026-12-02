package com.oldworld.test;

import com.mojang.blaze3d.platform.InputConstants;
import com.oldworld.client.settings.ClientSettings;
import com.oldworld.client.settings.ModSettingsScreen;
import com.oldworld.core.village.Village;
import com.oldworld.network.ModSettingsPayload;
import com.oldworld.world.VillageSavedData;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.List;

// TESTE AUTOMÁTICO: a tela de configurações do mod (tecla K).
//  1) K abre a tela com as 3 configurações (debug, construção instantânea, vila constrói sozinha).
//  2) Clicar no botão da construção instantânea liga ela no servidor (e a tela mostra o estado novo).
//  3) "Vila constrói sozinha" é da vila onde o jogador está: nasce desligada, clicar liga a dela.
//  3b) "Nuvens na visão da vila" (do cliente, depois das do servidor): clicar liga e desliga.
//  4) Mouse em cima do "i": a ajuda com o comando (print "settings_info").
// Roda com: .\gradlew runClientGameTest -Ptests=Settings
public class SettingsClientGameTest implements FabricClientGameTest {

    @Override
    public void runTest(ClientGameTestContext context) {
        if (!GameTests.shouldRun(getClass())) {
            return;
        }
        try (TestSingleplayerContext world = context.worldBuilder().create()) {
            world.getConnection().waitForChunksRender();
            world.getServer().runCommand(GameTests.SPEED); // regra do projeto: testes sempre acelerados
            int villageId = world.getServer().computeOnServer(server -> {
                var player = server.getPlayerList().getPlayers().getFirst();
                int y = server.overworld().getHeight(Heightmap.Types.MOTION_BLOCKING, player.getBlockX(), player.getBlockZ());
                Village village = VillageSavedData.get(server).found("Config", "minecraft:overworld",
                        player.getBlockX(), y, player.getBlockZ());
                return village.id();
            });

            // 1) K abre a tela.
            context.getInput().pressKey(InputConstants.KEY_K);
            context.waitFor(client -> client.gui.screen() instanceof ModSettingsScreen && ModSettingsScreen.settings() != null, 100);
            List<String> ids = context.computeOnClient(client ->
                    ModSettingsScreen.settings().settings().stream().map(ModSettingsPayload.Entry::id).toList());
            System.out.println("[oldworld-test] settings: " + ids);
            check(ids.equals(List.of("debug", "instant_build", "auto_build")), "settings: " + ids);
            check(entry(context, "auto_build").available() && entry(context, "auto_build").context().equals("Config"),
                    "auto_build should be the village of the player");
            check(!entry(context, "auto_build").enabled(), "a new village should not build on its own");

            // 2) Construção instantânea: clicar no botão Ligado/Desligado da 2ª linha.
            click(context, toggleOf(context, 1));
            context.waitFor(client -> ModSettingsScreen.settings().settings().get(1).enabled(), 100);
            check(world.getServer().computeOnServer(server -> VillageSavedData.get(server).instantBuild()),
                    "instant build should be on in the server");

            // 3) Vila constrói sozinha: liga a da vila onde o jogador está.
            click(context, toggleOf(context, 2));
            context.waitFor(client -> ModSettingsScreen.settings().settings().get(2).enabled(), 100);
            check(world.getServer().computeOnServer(server ->
                    VillageSavedData.get(server).findById(villageId).orElseThrow().autoBuild()), "auto build should be on");

            // 3b) Nuvens na visão da vila (do cliente, 4ª linha): nasce desligada, clicar liga, clicar de novo desliga.
            check(!ClientSettings.cloudsInCityView(), "clouds on city view should start off");
            click(context, toggleOf(context, 3));
            check(context.computeOnClient(client -> ClientSettings.cloudsInCityView()), "clouds on city view should be on");
            click(context, toggleOf(context, 3));
            check(!context.computeOnClient(client -> ClientSettings.cloudsInCityView()), "clouds on city view should be off again");

            // 4) Mouse no "i" da construção instantânea: a ajuda aparece.
            int[] info = context.computeOnClient(client -> bounds(buttons(client).get(1 * 2 + 1)));
            hover(context, info);
            context.waitTicks(20);
            context.takeScreenshot("settings_info");
            context.getInput().pressKey(InputConstants.KEY_ESCAPE);
            context.waitTicks(2);
            check(context.computeOnClient(client -> client.gui.screen() == null), "ESC should close the settings");
        }
    }

    private static ModSettingsPayload.Entry entry(ClientGameTestContext context, String id) {
        return context.computeOnClient(client -> ModSettingsScreen.settings().settings().stream()
                .filter(e -> e.id().equals(id)).findFirst().orElseThrow());
    }

    // Os botões da tela na ordem em que foram criados: [ligado da linha 0, "i" da linha 0, ligado da 1, ...].
    private static List<Button> buttons(net.minecraft.client.Minecraft client) {
        return client.gui.screen().children().stream()
                .filter(child -> child instanceof Button).map(child -> (Button) child).toList();
    }

    private static int[] toggleOf(ClientGameTestContext context, int row) {
        return context.computeOnClient(client -> bounds(buttons(client).get(row * 2)));
    }

    private static int[] bounds(AbstractWidget widget) {
        return new int[]{widget.getX(), widget.getY(), widget.getWidth(), widget.getHeight()};
    }

    private static void hover(ClientGameTestContext context, int[] area) {
        double scale = context.computeOnClient(client -> client.getWindow().getGuiScale());
        context.getInput().setCursorPos((area[0] + area[2] / 2.0) * scale, (area[1] + area[3] / 2.0) * scale);
        context.waitTicks(2);
    }

    private static void click(ClientGameTestContext context, int[] area) {
        hover(context, area);
        context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
        context.waitTicks(2);
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
