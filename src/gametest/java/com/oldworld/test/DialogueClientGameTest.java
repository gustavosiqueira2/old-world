package com.oldworld.test;

import com.mojang.blaze3d.platform.InputConstants;
import com.oldworld.client.dialogue.DialogueScreen;
import com.oldworld.registry.ModEntities;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;

// TESTE AUTOMÁTICO: a conversa com o NPC.
//  1) Um NPC na frente do jogador: a 3 blocos o clique direito não abre nada (longe demais);
//     a 2 blocos, o clique DIREITO de verdade abre a DialogueScreen.
//  2) Transição: logo ao abrir o blur ainda não está no máximo; depois chega ao raio das opções.
//  3) Enter passa para a 2ª fala, clique esquerdo em qualquer lugar (no céu) para a 3ª; na última, Enter não faz nada
//     e o clique no prompt encerra a conversa.
//  4) ESC fecha na hora (fechar não tem animação).
//  5) De novo: o X no canto do prompt fecha.
// Prints: dialogue_opening, dialogue_open (+ _small 640x360 e _large 1920x1080), dialogue_last.
// Roda com: .\gradlew runClientGameTest -Ptests=Dialogue
public class DialogueClientGameTest implements FabricClientGameTest {

    // Espera máxima (em ticks) pelas transições. Elas usam o relógio de VERDADE (0,35 s), mas o teste roda
    // acelerado: 100 ticks passam em menos de 0,35 s. Por isso uma espera bem maior.
    private static final int FADE_WAIT = 2000;

    @Override
    public void runTest(ClientGameTestContext context) {
        if (!GameTests.shouldRun(getClass())) {
            return;
        }
        try (TestSingleplayerContext world = context.worldBuilder().create()) {
            world.getConnection().waitForChunksRender();
            world.getServer().runCommand(GameTests.SPEED); // regra do projeto: testes sempre acelerados
            // Jogador olhando para o sul (+Z), reto; NPC 3 blocos à frente, virado para ele.
            world.getServer().runCommand("gamemode creative @a");
            world.getServer().runCommand("execute as @a at @s run tp @s ~ ~ ~ 0 0");
            world.getServer().runCommand("execute as @a at @s run summon oldworld:npc ~ ~ ~3 {Rotation:[180f,0f]}");
            context.waitTicks(10);
            int npcs = world.getServer().computeOnServer(server ->
                    server.overworld().getEntities(ModEntities.NPC, npc -> true).size());
            check(npcs == 1, "one NPC should exist, found " + npcs);

            // 0) longe (3 blocos, ainda na mira do alcance normal do jogo): o clique NÃO abre a conversa.
            context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_RIGHT);
            context.waitTicks(10);
            check(context.computeOnClient(client -> client.gui.screen() == null), "too far: the dialogue should not open");
            // Chega perto (2 blocos do NPC).
            world.getServer().runCommand("execute as @a at @s run tp @s ~ ~ ~1 0 0");
            context.waitTicks(10);

            // 1) clique direito no NPC (a mira está nele).
            context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_RIGHT);
            context.waitFor(client -> DialogueScreen.active() != null, FADE_WAIT);
            // 2) logo no começo, a transição ainda está no meio.
            float early = context.computeOnClient(client -> DialogueScreen.active().progress());
            System.out.println("[oldworld-test] dialogue progress right after opening " + early);
            check(early < 1f, "the dialogue should fade in, not appear at once");
            // Print no meio da transição (blur e prompt pela metade).
            context.waitFor(client -> DialogueScreen.active().progress() >= 0.4f, FADE_WAIT);
            context.takeScreenshot("dialogue_opening");
            context.waitFor(client -> DialogueScreen.active().progress() >= 1f, FADE_WAIT);
            int[] blur = context.computeOnClient(client -> new int[]{
                    DialogueScreen.active().blurRadius(), DialogueScreen.active().blurTarget(), client.getWindow().getHeight()});
            System.out.println("[oldworld-test] blur radius " + blur[0] + " of " + blur[1] + " (window height " + blur[2] + ")");
            check(blur[1] >= 10 && blur[0] == blur[1], "after the transition the blur should be at its full radius");
            check(index(context) == 0 && count(context) == 3, "should start at the first of 3 lines");
            context.takeScreenshot("dialogue_open");
            // Enquadramento responsivo: o NPC tem que ficar igual (proporcionalmente) em janela pequena e grande.
            context.getInput().resizeWindow(640, 360);
            context.waitTicks(5);
            context.takeScreenshot("dialogue_open_small");
            context.getInput().resizeWindow(1920, 1080);
            context.waitTicks(5);
            context.takeScreenshot("dialogue_open_large");
            context.getInput().resizeWindow(854, 480); // volta ao tamanho padrão dos testes
            context.waitTicks(5);

            // 3) Enter -> 2ª fala; clique no prompt -> 3ª; Enter na última não faz nada.
            context.getInput().pressKey(InputConstants.KEY_RETURN);
            context.waitTicks(2);
            check(index(context) == 1, "Enter should show the 2nd line");
            clickWindow(context, 0.15, 0.15); // no céu, longe do prompt: o clique vale em QUALQUER lugar
            check(index(context) == 2, "a left click anywhere should show the 3rd line");
            context.takeScreenshot("dialogue_last");
            context.getInput().pressKey(InputConstants.KEY_RETURN);
            context.waitTicks(2);
            check(index(context) == 2 && context.computeOnClient(client -> DialogueScreen.active() != null),
                    "Enter on the last line should do nothing");
            // Clique no prompt na última fala: encerra a conversa NA HORA.
            click(context, false);
            check(context.computeOnClient(client -> client.gui.screen() == null), "a click on the last line should close the dialogue");

            // 4) ESC: fecha na hora (sem animação).
            context.getInput().setCursorPos(0, 0); // tira o mouse de cima do prompt antes do clique direito
            context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_RIGHT);
            context.waitFor(client -> DialogueScreen.active() != null && DialogueScreen.active().progress() >= 1f, FADE_WAIT);
            context.getInput().pressKey(InputConstants.KEY_ESCAPE);
            check(context.computeOnClient(client -> client.gui.screen() == null), "ESC should go back to the game");

            // 5) De novo, agora fechando pelo X.
            context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_RIGHT);
            context.waitFor(client -> DialogueScreen.active() != null && DialogueScreen.active().progress() >= 1f, FADE_WAIT);
            check(index(context) == 0, "a new conversation should start at the first line");
            click(context, true);
            context.waitFor(client -> DialogueScreen.active() == null, FADE_WAIT);
            check(context.computeOnClient(client -> client.gui.screen() == null), "the X should close the dialogue");
        }
    }

    // Clica com o esquerdo no meio do prompt ou no X (posições da GUI convertidas para pixels da janela).
    private static void click(ClientGameTestContext context, boolean closeButton) {
        double[] cursor = context.computeOnClient(client -> {
            DialogueScreen screen = DialogueScreen.active();
            int[] point = closeButton ? screen.closeButton() : screen.promptCenter();
            double offset = closeButton ? 6 : 0; // o meio do X (12x12)
            double scale = client.getWindow().getGuiScale();
            return new double[]{(point[0] + offset) * scale, (point[1] + offset) * scale};
        });
        context.getInput().setCursorPos(cursor[0], cursor[1]);
        context.waitTicks(2);
        context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
        context.waitTicks(2);
    }

    // Clica com o esquerdo num ponto da janela dado em frações da largura e da altura (0 a 1).
    private static void clickWindow(ClientGameTestContext context, double fx, double fy) {
        int[] size = context.computeOnClient(client -> new int[]{client.getWindow().getWidth(), client.getWindow().getHeight()});
        context.getInput().setCursorPos(size[0] * fx, size[1] * fy);
        context.waitTicks(2);
        context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
        context.waitTicks(2);
    }

    private static int index(ClientGameTestContext context) {
        return context.computeOnClient(client -> DialogueScreen.active().index());
    }

    private static int count(ClientGameTestContext context) {
        return context.computeOnClient(client -> DialogueScreen.active().lineCount());
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
