package com.oldworld.test;

import com.mojang.blaze3d.platform.InputConstants;
import com.oldworld.client.view.BuildMenu;
import com.oldworld.core.village.Village;
import com.oldworld.world.ConstructionPlans;
import com.oldworld.world.VillagePlanner;
import com.oldworld.world.VillageSavedData;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.server.MinecraftServer;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;

import java.util.Arrays;
import java.util.Locale;
import java.util.Map;

// Ajudantes comuns dos testes automáticos.
public final class GameTests {
    private GameTests() {
    }

    // Velocidade dos testes: 500 ticks por segundo (25x a velocidade normal, de 20).
    // Use runCommand(SPEED) logo depois de criar o mundo. NÃO use /tick sprint nos testes: o Fabric roda
    // o servidor no mesmo passo do cliente, e o sprint ficava a 20 ticks por segundo (medido).
    public static final String SPEED = "tick rate 500";

    // Este teste deve rodar? Sem -Ptests, roda todos. Com -Ptests=StarterChest,Construction, só os
    // testes cujo nome de classe começa com um desses nomes (sem diferença de maiúsculas).
    public static boolean shouldRun(Class<?> test) {
        String filter = System.getProperty("oldworld.tests");
        if (filter == null || filter.isBlank()) {
            return true;
        }
        String name = test.getSimpleName().toLowerCase(Locale.ROOT);
        boolean run = Arrays.stream(filter.split(","))
                .map(part -> part.trim().toLowerCase(Locale.ROOT))
                .anyMatch(part -> !part.isEmpty() && name.startsWith(part));
        if (!run) {
            System.out.println("[oldworld-test] skipped " + test.getSimpleName());
        }
        return run;
    }

    // Quantos blocos do prédio estão DIFERENTES da planta (só compara o tipo do bloco, não as
    // propriedades, como porta aberta/fechada). "origin" = o canto do prédio no mundo. 0 = prédio certo.
    public static int wrongBlocks(ServerLevel level, ConstructionPlans.Plan plan, BlockPos origin) {
        int wrong = 0;
        for (Map.Entry<BlockPos, BlockState> entry : plan.target().entrySet()) {
            BlockState actual = level.getBlockState(origin.offset(entry.getKey()));
            if (!actual.is(entry.getValue().getBlock())) {
                wrong++;
            }
        }
        return wrong;
    }

    // A vila nasce com "construir sozinha" DESLIGADO. Nos testes da fundação pelo marco: liga na vila recém-fundada
    // (a última da lista) e planeja na hora, como a fundação fazia antes.
    public static void autoBuildFounding(MinecraftServer server) {
        VillageSavedData villages = VillageSavedData.get(server);
        Village village = villages.all().getLast();
        villages.setAutoBuild(village, true);
        VillagePlanner.plan(server, village);
    }

    // Põe o mouse em cima de um botão da barra de construção da visão (um grupo, BuildMenu.ROAD ou o id de
    // uma planta) e, com click = true, clica com o esquerdo. Falha se o botão não está na tela.
    public static void pointBuildButton(ClientGameTestContext context, String key, boolean click) {
        double[] cursor = context.computeOnClient(client -> {
            double[] center = BuildMenu.buttonCenter(key);
            if (center == null) {
                return null;
            }
            double scale = client.getWindow().getGuiScale();
            return new double[]{center[0] * scale, center[1] * scale};
        });
        if (cursor == null) {
            throw new AssertionError("build bar button not on screen: " + key);
        }
        context.getInput().setCursorPos(cursor[0], cursor[1]);
        context.waitTicks(3);
        if (click) {
            context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
            context.waitTicks(3);
        }
    }
}
