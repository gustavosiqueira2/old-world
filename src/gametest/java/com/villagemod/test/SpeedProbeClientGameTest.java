package com.villagemod.test;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;

// MEDIÇÃO (não confere nada): quantos ticks de jogo por segundo de verdade cada jeito de acelerar dá.
// Rode só ele: .\gradlew runClientGameTest -Ptests=SpeedProbe
public class SpeedProbeClientGameTest implements FabricClientGameTest {

    private static final int TICKS = 400;

    @Override
    public void runTest(ClientGameTestContext context) {
        if (!GameTests.shouldRun(getClass()) || System.getProperty("villagemod.tests") == null) {
            return; // só roda quando pedido pelo nome
        }
        try (TestSingleplayerContext world = context.worldBuilder().create()) {
            world.getConnection().waitForChunksRender();
            measure(context, world, "normal (20)", "tick rate 20", false);
            measure(context, world, "tick rate 200", "tick rate 200", false);
            measure(context, world, "tick rate 500", "tick rate 500", false);
            measure(context, world, "tick rate 500 + waitFor", "tick rate 500", true);
            measure(context, world, "tick rate 1000 + waitFor", "tick rate 1000", true);
        }
    }

    private static void measure(ClientGameTestContext context, TestSingleplayerContext world, String label,
                                String command, boolean useServerWait) {
        world.getServer().runCommand(command);
        context.waitTicks(5);
        long startTick = world.getServer().computeOnServer(server -> server.overworld().getGameTime());
        long startNanos = System.nanoTime();
        if (useServerWait) {
            long target = startTick + TICKS;
            world.getServer().waitFor(server -> server.overworld().getGameTime() >= target, TICKS * 2);
        } else {
            context.waitTicks(TICKS);
        }
        long ticks = world.getServer().computeOnServer(server -> server.overworld().getGameTime()) - startTick;
        double seconds = (System.nanoTime() - startNanos) / 1e9;
        System.out.printf("[villagemod-test] speed %-26s %5d ticks in %6.2f s = %7.1f ticks/s%n",
                label, ticks, seconds, ticks / seconds);
        context.runOnClient(client -> System.out.println("[villagemod-test] speed   fps=" + client.getFps()
                + " vsync=" + client.options.enableVsync().get() + " limit=" + client.options.framerateLimit().get()
                + " inactivity=" + client.options.inactivityFpsLimit().get()
                + " focused=" + client.isWindowActive()));
    }
}
