package com.oldworld.test;

import com.oldworld.core.village.BlockCoord;
import com.oldworld.core.village.Village;
import com.oldworld.world.ConstructionPlans;
import com.oldworld.world.VillageSavedData;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.levelgen.Heightmap;

// TESTE AUTOMÁTICO: construção instantânea e o comando de dar material.
//  1) Vila SEM moradores (ninguém para construir) e uma obra esperando material.
//  2) /village instantbuild true e /village give material 10 (rodados pelo jogador, dentro da vila).
//  3) A obra paga o material e fica pronta na hora: vira prédio, bloco a bloco certo, material 0.
// Roda com: .\gradlew runClientGameTest -Ptests=InstantBuild
public class InstantBuildClientGameTest implements FabricClientGameTest {

    private static final String HOUSE = "oldworld:e_house_1";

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
            world.getServer().runCommand("tp @a 0 " + y + " 0");

            // Vila sem moradores e uma obra na fila (sem material ainda).
            int villageId = world.getServer().computeOnServer(server -> {
                VillageSavedData villages = VillageSavedData.get(server);
                Village village = villages.found("Instante", "minecraft:overworld", 0, y, 0);
                villages.setAutoBuild(village, false);
                villages.startConstruction(village, HOUSE, new BlockCoord(8, y - 1, 6), "");
                return village.id();
            });

            // Os comandos de verdade, como o jogador (o "give material" usa a vila onde ele está).
            world.getServer().runCommand("execute as @p at @p run village instantbuild true");
            world.getServer().runCommand("execute as @p at @p run village give material 10");
            world.getServer().waitFor(server -> village(server, villageId).sites().isEmpty(), 200);

            world.getServer().runOnServer(server -> {
                Village village = village(server, villageId);
                ConstructionPlans.Plan plan = ConstructionPlans.get(server, HOUSE).orElseThrow();
                int wrong = GameTests.wrongBlocks(server.overworld(), plan, new BlockPos(8, y - 1, 6));
                System.out.println("[oldworld-test] instant build: buildings " + village.buildings()
                        + ", wrong blocks " + wrong + ", material " + village.material()
                        + ", flag " + VillageSavedData.get(server).instantBuild());
                // Compara planta e canto (o número de identidade do prédio é dado pela vila).
                check(village.buildings().size() == 1 && village.buildings().getFirst().blueprintId().equals(HOUSE)
                                && village.buildings().getFirst().origin().equals(new BlockCoord(8, y - 1, 6))
                                && village.buildings().getFirst().id() > 0,
                        "the house should be a finished building: " + village.buildings());
                check(wrong == 0, wrong + " wrong blocks");
                check(village.material() == 0, "the site should have paid 10 material, left " + village.material());
            });

            // Desligada: a próxima obra fica esperando o construtor (que não existe) e não fica pronta.
            world.getServer().runCommand("execute as @p at @p run village instantbuild false");
            world.getServer().runCommand("execute as @p at @p run village give material 10");
            world.getServer().runOnServer(server -> VillageSavedData.get(server).startConstruction(
                    village(server, villageId), HOUSE, new BlockCoord(-14, y - 1, 6), ""));
            context.waitTicks(100);
            world.getServer().runOnServer(server -> {
                Village village = village(server, villageId);
                System.out.println("[oldworld-test] with the flag off: sites " + village.sites().size()
                        + ", started " + (!village.sites().isEmpty() && village.sites().getFirst().started()));
                check(village.sites().size() == 1 && village.sites().getFirst().started(),
                        "with the flag off the site should start and wait for a builder");
            });
            world.getConnection().waitForChunksRender();
            context.takeScreenshot("instant_build");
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
