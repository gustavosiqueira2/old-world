package com.villagemod.test;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;

// TESTE AUTOMÁTICO (H4.1): o comando /village build coloca mesmo a Casa Pequena no mundo?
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
            world.getServer().runCommand("village build villagemod:small_house 0 " + (y + 1) + " 5");
            context.waitTicks(5);

            // Confere pelo SERVIDOR (que é quem manda no mundo) o que foi colocado.
            world.getServer().runOnServer(server -> {
                ServerLevel level = server.overworld();
                int nonAir = 0;
                for (BlockPos pos : BlockPos.betweenClosed(0, y, 5, 6, y + 4, 11)) {
                    if (!level.getBlockState(pos).isAir()) {
                        nonAir++;
                    }
                }
                System.out.println("[villagemod-test] floor block at (0," + y + ",5): "
                        + level.getBlockState(new BlockPos(0, y, 5)) + " | non-air blocks in the house box: " + nonAir);
                if (!level.getBlockState(new BlockPos(0, y, 5)).is(Blocks.COBBLESTONE)) {
                    throw new AssertionError("Small house was not placed: floor corner is "
                            + level.getBlockState(new BlockPos(0, y, 5)) + ", non-air blocks: " + nonAir);
                }
            });

            // Põe o jogador de frente para a casa e tira um print (fica em build/run/clientGameTest/screenshots).
            world.getServer().runCommand("tp @a 3 " + (y + 4) + " -4 0 25");
            world.getConnection().waitForChunksRender();
            context.waitTicks(10);
            context.takeScreenshot("small_house");
        }
    }
}
