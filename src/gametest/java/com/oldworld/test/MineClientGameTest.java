package com.oldworld.test;

import com.oldworld.client.view.IsometricViewScreen;
import com.oldworld.core.construction.BlueprintLibrary;
import com.oldworld.core.construction.Building;
import com.oldworld.core.village.Village;
import com.oldworld.network.OpenVillageViewPayload;
import com.oldworld.world.ConstructionPlans;
import com.oldworld.world.VillageSavedData;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.Heightmap;


// TESTE AUTOMÁTICO: a MINA DE MATERIAL (e_fac_material).
//  1) Construída pela obra de verdade (construção instantânea): fica AFUNDADA no chão (o y_offset do JSON),
//     bloco a bloco certa.
//  2) Um adulto vira minerador (com picareta) e chega ao posto (o baú dentro da mina).
//  3) Ela produz MATERIAL DE CONSTRUÇÃO para a vila (um número, não itens no baú).
// Roda com: .\gradlew runClientGameTest -Ptests=Mine
public class MineClientGameTest implements FabricClientGameTest {

    private static final String MINE = "oldworld:e_fac_material";
    private static final int MINE_X = 8;
    private static final int MINE_Z = 6;

    @Override
    public void runTest(ClientGameTestContext context) {
        if (!GameTests.shouldRun(getClass())) {
            return;
        }
        try (TestSingleplayerContext world = context.worldBuilder().create()) {
            world.getConnection().waitForChunksRender();
            world.getServer().runCommand(GameTests.SPEED); // regra do projeto: testes sempre acelerados (500 ticks/s)
            world.getServer().runCommand("time set 1000");
            int flatY = world.getServer().computeOnServer(server ->
                    server.overworld().getHeight(Heightmap.Types.MOTION_BLOCKING, 0, 0));
            // O mundo plano tem só 3 blocos de terra em cima da rocha-mãe: a mina (6 blocos para baixo) não
            // caberia. Sobe o terreno 8 blocos numa área grande (morro de terra com grama em cima).
            world.getServer().runCommand("fill -20 " + flatY + " -20 30 " + (flatY + 6) + " 30 minecraft:dirt");
            world.getServer().runCommand("fill -20 " + (flatY + 7) + " -20 30 " + (flatY + 7) + " 30 minecraft:grass_block");
            int y = flatY + 8;
            world.getServer().runCommand("tp @a 0 " + y + " 0");

            // y = altura dos pés (chão = y - 1). O canto da mina fica y_offset blocos abaixo (o usuário ajusta
            // o y_offset no JSON; o teste lê o valor de lá).
            int yOffset = world.getServer().computeOnServer(server -> BlueprintLibrary.get(MINE).orElseThrow().yOffset());
            int cornerY = y + yOffset;
            int villageId = world.getServer().computeOnServer(server -> {
                ServerLevel level = server.overworld();
                VillageSavedData villages = VillageSavedData.get(server);
                Village village = villages.found("Mina", "minecraft:overworld", 0, y, 0);
                villages.setAutoBuild(village, false);
                villages.setBaseWorkforce(village, 1);
                return village.id();
            });
            world.getServer().runCommand("execute as @p at @p run village instantbuild true");
            world.getServer().runCommand("village construct " + MINE + " " + MINE_X + " " + y + " " + MINE_Z);
            world.getServer().runCommand("execute as @p at @p run village give material 10");
            world.getServer().waitFor(server -> village(server, villageId).buildings().size() == 1, 200);
            world.getServer().runCommand("execute as @p at @p run village instantbuild false");

            // 1) Afundada e certa.
            world.getServer().runOnServer(server -> {
                Building mine = village(server, villageId).buildings().getFirst();
                ConstructionPlans.Plan plan = ConstructionPlans.get(server, MINE).orElseThrow();
                int wrong = GameTests.wrongBlocks(server.overworld(), plan,
                        new BlockPos(mine.origin().x(), mine.origin().y(), mine.origin().z()));
                System.out.println("[oldworld-test] mine at " + mine.origin() + " (feet y " + y + "), wrong blocks " + wrong
                        + ", front marker at layer " + plan.entrance().getY());
                check(mine.origin().y() == cornerY, "the mine corner should be at y " + cornerY + ", got " + mine.origin());
                check(wrong == 0, wrong + " wrong blocks");
            });

            // 2) e 3) O workforce vai para a mina e a vila ganha material.
            world.getServer().waitFor(server -> {
                Village village = village(server, villageId);
                return village.workforceOf(village.buildings().getFirst().workKey()) > 0;
            }, 2000);
            world.getServer().waitFor(server -> village(server, villageId).material() >= 1, 3000);
            int material = world.getServer().computeOnServer(server -> village(server, villageId).material());
            System.out.println("[oldworld-test] mine produced material: " + material);

            OpenVillageViewPayload view = new OpenVillageViewPayload(villageId, "Mina", 0, y, 0, 24);
            context.setScreen(() -> new IsometricViewScreen(view));
            context.getInput().setCursorPos(2, 2);
            context.waitTicks(30);
            context.takeScreenshot("mine");
            context.setScreen(() -> null);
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
