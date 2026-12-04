package com.oldworld.test;

import com.mojang.blaze3d.platform.InputConstants;
import com.oldworld.client.view.IsometricViewScreen;
import com.oldworld.core.village.Village;
import com.oldworld.network.OpenVillageViewPayload;
import com.oldworld.world.VillageSavedData;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.world.level.levelgen.Heightmap;

// TESTE AUTOMÁTICO: a visão da vila esconde o HUD (como o F1) e, ao sair, ele VOLTA (relato do usuário:
// "às vezes, quando volta, ainda está com o F1 ativo"). Cada jeito de entrar e sair:
//  1) V e ESC;  2) V duas vezes rápido (duas respostas do servidor) e ESC;
//  3) outra tela (o chat) abre por cima da visão e fecha;  4) F1 apertado logo antes de abrir a visão;
//  5) o jogador morre com a visão aberta e renasce (a câmera tem que voltar para o jogador NOVO);
//  6) F1 apertado dentro da visão.
// Roda com: .\gradlew runClientGameTest -Ptests=Hud
public class HudClientGameTest implements FabricClientGameTest {

    @Override
    public void runTest(ClientGameTestContext context) {
        if (!GameTests.shouldRun(getClass())) {
            return;
        }
        try (TestSingleplayerContext world = context.worldBuilder().create()) {
            world.getConnection().waitForChunksRender();
            world.getServer().runCommand(GameTests.SPEED); // regra do projeto: testes sempre acelerados
            int y = world.getServer().computeOnServer(server ->
                    server.overworld().getHeight(Heightmap.Types.MOTION_BLOCKING, 0, 0));
            world.getServer().runCommand("tp @a 0 " + y + " 0");
            int villageId = world.getServer().computeOnServer(server -> {
                Village village = VillageSavedData.get(server).found("Hud", "minecraft:overworld", 0, y, 0);
                VillageSavedData.get(server).setAutoBuild(village, false);
                return village.id();
            });
            check(!hidden(context), "the HUD should start visible");

            // 1) V abre (HUD escondido), ESC fecha (HUD volta).
            context.getInput().pressKey(InputConstants.KEY_V);
            context.waitFor(client -> IsometricViewScreen.active() != null, 100);
            check(hidden(context), "the view should hide the HUD");
            context.getInput().pressKey(InputConstants.KEY_ESCAPE);
            context.waitFor(client -> client.gui.screen() == null, 100);
            report(context, "1) V, ESC");

            // 2) V duas vezes rápido: duas respostas, a 2ª visão troca a 1ª.
            context.getInput().pressKey(InputConstants.KEY_V);
            context.getInput().pressKey(InputConstants.KEY_V);
            context.waitFor(client -> IsometricViewScreen.active() != null, 100);
            context.waitTicks(20);
            check(hidden(context), "the view should hide the HUD (double V)");
            context.getInput().pressKey(InputConstants.KEY_ESCAPE);
            context.waitFor(client -> client.gui.screen() == null, 100);
            report(context, "2) V V, ESC");

            // 2b) A visão aberta de novo por cima dela mesma (o servidor manda outra vez).
            OpenVillageViewPayload view = new OpenVillageViewPayload(villageId, "Hud", 0, y, 0, 32);
            context.setScreen(() -> new IsometricViewScreen(view));
            context.setScreen(() -> new IsometricViewScreen(view));
            context.waitTicks(5);
            check(hidden(context), "the view should hide the HUD (view over view)");
            context.setScreen(() -> null);
            report(context, "2b) view over view, close");

            // 3) Outra tela por cima da visão (o chat) e depois fecha.
            context.setScreen(() -> new IsometricViewScreen(view));
            context.waitTicks(5);
            context.setScreen(() -> new ChatScreen("", false));
            context.waitTicks(5);
            context.setScreen(() -> null);
            report(context, "3) view, chat, close");

            // 4) F1 e V juntos (o F1 conta, a visão abre depois): ao sair, o HUD fica como o jogador deixou.
            context.getInput().pressKey(InputConstants.KEY_F1);
            context.waitTicks(2);
            boolean afterF1 = hidden(context);
            context.getInput().pressKey(InputConstants.KEY_V);
            context.waitFor(client -> IsometricViewScreen.active() != null, 100);
            context.getInput().pressKey(InputConstants.KEY_ESCAPE);
            context.waitFor(client -> client.gui.screen() == null, 100);
            context.waitTicks(2);
            System.out.println("[oldworld-test] hud: 4) F1 then V, ESC -> hidden " + hidden(context) + " (after F1: " + afterF1 + ")");
            check(hidden(context) == afterF1, "the HUD should stay as the player left it with F1");
            context.getInput().pressKey(InputConstants.KEY_F1); // volta o HUD
            context.waitTicks(2);
            report(context, "4b) F1 again");

            // 5) O jogador MORRE com a visão aberta (a tela de morte troca a visão) e renasce.
            context.setScreen(() -> new IsometricViewScreen(view));
            context.waitTicks(5);
            world.getServer().runCommand("kill @a");
            context.waitFor(client -> client.gui.screen() instanceof net.minecraft.client.gui.screens.DeathScreen, 200);
            context.runOnClient(client -> client.player.respawn());
            context.waitFor(client -> client.player != null && client.player.isAlive() && client.gui.screen() == null, 200);
            context.waitTicks(5);
            boolean cameraIsPlayer = context.computeOnClient(client -> client.getCameraEntity() == client.player);
            System.out.println("[oldworld-test] hud: 5) died in the view, respawned -> hidden " + hidden(context)
                    + ", camera is the player " + cameraIsPlayer);
            check(cameraIsPlayer, "after respawning the camera should be the player");
            report(context, "5) died in the view, respawned");

            // 6) F1 apertado DENTRO da visão e depois ESC.
            context.setScreen(() -> new IsometricViewScreen(view));
            context.waitTicks(5);
            context.getInput().pressKey(InputConstants.KEY_F1);
            context.waitTicks(5);
            System.out.println("[oldworld-test] hud: 6) F1 inside the view -> hidden " + hidden(context));
            context.getInput().pressKey(InputConstants.KEY_ESCAPE);
            context.waitFor(client -> client.gui.screen() == null, 100);
            report(context, "6) F1 inside the view, ESC");
        }
    }

    private static void report(ClientGameTestContext context, String step) {
        context.waitTicks(2);
        boolean hidden = hidden(context);
        System.out.println("[oldworld-test] hud: " + step + " -> hidden " + hidden);
        check(!hidden, "the HUD should come back after: " + step);
    }

    private static boolean hidden(ClientGameTestContext context) {
        return context.computeOnClient(client -> client.gui.hud.isHidden());
    }

    private static void check(boolean ok, String message) {
        if (!ok) {
            throw new AssertionError(message);
        }
    }
}
