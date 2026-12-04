package com.oldworld.test;

import com.oldworld.client.view.BuildingHighlight;
import com.oldworld.client.view.IsometricViewScreen;
import com.oldworld.core.construction.Building;
import com.oldworld.core.village.Village;
import com.oldworld.network.OpenVillageViewPayload;
import com.oldworld.network.VillageBuildingsPayload;
import com.oldworld.world.VillageSavedData;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.levelgen.Heightmap;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;

// MEDIÇÃO (não confere nada): o FPS da visão da vila em cada ZOOM, com e sem o contorno branco (silhueta)
// de uma construção embaixo do mouse / selecionada. Também cronometra o cálculo do contorno
// (BuildingHighlight.computeRuns) no tamanho da janela do teste e simulando uma tela 1920x1080.
// Rode só ele: .\gradlew runClientGameTest -Ptests=FpsProbe
public class FpsProbeClientGameTest implements FabricClientGameTest {

    private static final String HOUSE = "oldworld:e_house_1";
    private static final String BAKERY = "oldworld:e_fac_bread";
    private static final double[] ZOOMS = {1.0, 0.6, 0.3};

    @Override
    public void runTest(ClientGameTestContext context) {
        if (!GameTests.shouldRun(getClass()) || System.getProperty("oldworld.tests") == null) {
            return; // só roda quando pedido pelo nome
        }
        try (TestSingleplayerContext world = context.worldBuilder().create()) {
            world.getConnection().waitForChunksRender();
            world.getServer().runCommand(GameTests.SPEED); // regra do projeto: testes sempre acelerados
            world.getServer().runCommand("time set 1000");
            int y = world.getServer().computeOnServer(server ->
                    server.overworld().getHeight(Heightmap.Types.MOTION_BLOCKING, 0, 0));
            int villageId = world.getServer().computeOnServer(server -> {
                VillageSavedData villages = VillageSavedData.get(server);
                Village village = villages.found("Fps", "minecraft:overworld", 0, y, 0);
                villages.setAutoBuild(village, false);
                return village.id();
            });
            // A casa bem no meio da tela (o mouse no meio fica em cima dela) e a padaria ao lado.
            world.getServer().runCommand("village build " + HOUSE + " -4 " + (y + 1) + " -4");
            world.getServer().runCommand("village build " + BAKERY + " 12 " + (y + 1) + " -4");
            world.getServer().waitFor(server -> village(server, villageId).buildings().size() == 2, 200);
            int[] house = world.getServer().computeOnServer(server -> {
                Building b = village(server, villageId).buildings().stream()
                        .filter(x -> x.blueprintId().equals(HOUSE)).findFirst().orElseThrow();
                return new int[]{b.origin().x(), b.origin().y(), b.origin().z()};
            });

            OpenVillageViewPayload view = new OpenVillageViewPayload(villageId, "Fps", 0, y, 0, 32);
            context.setScreen(() -> new IsometricViewScreen(view));
            context.waitTicks(40);
            world.getConnection().waitForChunksRender();
            context.runOnClient(client -> System.out.println("[oldworld-test] fps window "
                    + client.getWindow().getWidth() + "x" + client.getWindow().getHeight()
                    + " guiScale " + client.getWindow().getGuiScale()));

            // Mede nas DUAS velocidades: a do teste (500) recalcula o contorno muito mais vezes (ele refaz a cada
            // 10 ticks), então a medida que vale para o jogador é a normal (20 ticks/s).
            for (String rate : new String[]{"tick rate 20", GameTests.SPEED}) {
            world.getServer().runCommand(rate);
            System.out.println("[oldworld-test] fps ---- " + rate + " ----");
            for (double zoom : ZOOMS) {
                setZoom(context, zoom);
                // a) Mouse no canto (sem construção embaixo) e nada selecionado: só o mundo.
                context.runOnClient(client -> BuildingHighlight.deselect());
                context.getInput().setCursorPos(2, 2);
                measure(context, zoom, "nothing    ");
                // b) Mouse em cima da casa (contorno de hover).
                double[] middle = context.computeOnClient(client -> new double[]{
                        client.getWindow().getScreenWidth() / 2.0, client.getWindow().getScreenHeight() / 2.0});
                context.getInput().setCursorPos(middle[0], middle[1]);
                context.waitTicks(5);
                measure(context, zoom, "hover      ");
                // c) Casa selecionada e mouse no canto (contorno de seleção).
                context.waitFor(client -> BuildingHighlight.select(HOUSE, house[0], house[1], house[2]), 100);
                context.getInput().setCursorPos(2, 2);
                measure(context, zoom, "selected   ");
                // d) Quanto custa UMA vez o cálculo do contorno da casa nesse zoom.
                timeSilhouette(context, zoom);
                context.takeScreenshot("fps_zoom_" + (int) Math.round(zoom * 100));
            }
            }
            context.runOnClient(client -> BuildingHighlight.deselect());
            context.setScreen(() -> null);
        }
    }

    // Muda o zoom pela própria roda do mouse da tela (aproximar = scroll positivo).
    private static void setZoom(ClientGameTestContext context, double target) {
        context.runOnClient(client -> {
            IsometricViewScreen screen = (IsometricViewScreen) client.gui.screen();
            double current = (double) read(screen, "zoom");
            screen.mouseScrolled(0, 0, 0, (current - target) / 0.15);
        });
        context.waitTicks(10);
    }

    // FPS médio: espera ~2,5 s de relógio de verdade (o getFps conta os quadros do último segundo).
    private static void measure(ClientGameTestContext context, double zoom, String label) {
        long end = System.nanoTime() + 2_500_000_000L;
        while (System.nanoTime() < end) {
            context.waitTicks(1);
        }
        int fps = context.computeOnClient(Minecraft::getFps);
        boolean hovered = context.computeOnClient(client -> BuildingHighlight.hovered() != null);
        System.out.printf("[oldworld-test] fps zoom %.1f %s fps=%4d (hovered=%s)%n", zoom, label, fps, hovered);
    }

    // Cronometra o computeRuns (privado: chamado por reflexão) da casa selecionada, com a câmera de agora:
    // no tamanho da janela do teste e com o tamanho de uma tela 1920x1080 (mesma proporção).
    private static void timeSilhouette(ClientGameTestContext context, double zoom) {
        context.runOnClient(client -> {
            try {
                VillageBuildingsPayload.Shape shape = BuildingHighlight.selected();
                if (shape == null) {
                    System.out.println("[oldworld-test] fps no selected shape");
                    return;
                }
                Method compute = BuildingHighlight.class.getDeclaredMethod("computeRuns", ClientLevel.class,
                        Camera.class, VillageBuildingsPayload.Shape.class, int.class, int.class, double.class,
                        boolean.class, int.class);
                compute.setAccessible(true);
                Camera camera = client.gameRenderer.mainCamera();
                double fov = ((IsometricViewScreen) client.gui.screen()).fov();
                int w = client.getWindow().getWidth();
                int h = client.getWindow().getHeight();
                for (int[] size : new int[][]{{w, h}, {1920, 1080}}) {
                    // Aquece (o Java compila o método depois de algumas chamadas) e mede a média de 5.
                    for (int i = 0; i < 3; i++) {
                        compute.invoke(null, client.level, camera, shape, size[0], size[1], fov, false, 0xFFFFFF);
                    }
                    long start = System.nanoTime();
                    List<?> runs = null;
                    for (int i = 0; i < 5; i++) {
                        runs = (List<?>) compute.invoke(null, client.level, camera, shape, size[0], size[1], fov, false, 0xFFFFFF);
                    }
                    double ms = (System.nanoTime() - start) / 5 / 1e6;
                    System.out.printf("[oldworld-test] fps zoom %.1f silhouette at %dx%d: %.2f ms per compute (%d runs)%n",
                            zoom, size[0], size[1], ms, runs.size());
                }
            } catch (ReflectiveOperationException e) {
                throw new RuntimeException(e);
            }
        });
    }

    private static Object read(Object target, String name) {
        try {
            Field field = target.getClass().getDeclaredField(name);
            field.setAccessible(true);
            return field.get(target);
        } catch (ReflectiveOperationException e) {
            throw new RuntimeException(e);
        }
    }

    private static Village village(MinecraftServer server, int id) {
        return VillageSavedData.get(server).findById(id).orElseThrow();
    }
}
