package com.oldworld.test;

import com.oldworld.world.ConstructionPlans;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.Heightmap;

// TESTE AUTOMÁTICO (H4.1): o comando /village build coloca mesmo a Casa Simples (nível 1) no mundo?
// Roda com: .\gradlew runClientGameTest   (abre o jogo sozinho, testa e fecha)
// Se algo der errado, o teste FALHA (AssertionError) e a task do Gradle termina com erro.
public class BlueprintClientGameTest implements FabricClientGameTest {

    @Override
    public void runTest(ClientGameTestContext context) {
        if (!GameTests.shouldRun(getClass())) {
            return;
        }
        // Cria um mundo de teste (plano, sempre com as mesmas configurações).
        try (TestSingleplayerContext world = context.worldBuilder().create()) {
            world.getConnection().waitForChunksRender();
            world.getServer().runCommand(GameTests.SPEED); // regra do projeto: testes sempre acelerados (500 ticks/s)

            // Altura do chão em (0, 5): o primeiro bloco livre acima do terreno.
            int y = world.getServer().computeOnServer(server ->
                    server.overworld().getHeight(Heightmap.Types.MOTION_BLOCKING, 0, 5));
            // y + 1: a planta tem y_offset -1 (o piso desce um bloco), então o canto fica em y.
            world.getServer().runCommand("village build oldworld:e_house_modular_tst 0 " + (y + 1) + " 5");
            context.waitTicks(5);

            // Confere pelo SERVIDOR (que é quem manda no mundo): cada bloco da planta está no lugar?
            world.getServer().runOnServer(server -> {
                ServerLevel level = server.overworld();
                ConstructionPlans.Plan plan = ConstructionPlans.get(server, "oldworld:e_house_modular_tst").orElseThrow();
                int wrong = GameTests.wrongBlocks(level, plan, new BlockPos(0, y, 5));
                System.out.println("[oldworld-test] house blocks: " + plan.target().size() + ", wrong: " + wrong);
                if (wrong != 0) {
                    throw new AssertionError("House was not placed correctly: " + wrong + " wrong blocks");
                }
            });

            // Põe o jogador de frente para a casa e tira um print (fica em build/run/clientGameTest/screenshots).
            world.getServer().runCommand("tp @a 3 " + (y + 4) + " -4 0 25");
            world.getConnection().waitForChunksRender();
            context.waitTicks(10);
            context.takeScreenshot("e_house_modular_tst");
        }
    }
}
