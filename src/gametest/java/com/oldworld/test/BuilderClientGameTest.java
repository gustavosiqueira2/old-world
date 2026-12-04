package com.oldworld.test;

import com.oldworld.core.construction.Building;
import com.oldworld.core.village.Village;
import com.oldworld.registry.ModBlocks;
import com.oldworld.world.ConstructionPlans;
import com.oldworld.world.VillageSavedData;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;


// TESTE AUTOMÁTICO (construção com workforce): funda uma vila pelo marco (10 de workforce e o kit do campo,
// da padaria e da mina) e espera TRÊS prédios NOVOS ficarem prontos sozinhos (SiteBuilder); o centro e as 2 casas
// da vila inicial (StarterVillage) já nascem prontos e não contam. A mina não cabe
// no mundo plano do teste; o 3º (pago com o material dela) costuma ser uma 2ª padaria (comida faltando e a 1ª cheia).
// Confere: ficam prontas e o chão em volta não foi cavado. Mostra quantos ticks de jogo levou.
// Rode só ele: .\gradlew runClientGameTest -Ptests=Builder
public class BuilderClientGameTest implements FabricClientGameTest {

    // Limite de espera (ticks de jogo), com folga para não esperar para sempre.
    private static final int TIMEOUT = 20000;

    @Override
    public void runTest(ClientGameTestContext context) {
        if (!GameTests.shouldRun(getClass())) {
            return;
        }
        try (TestSingleplayerContext world = context.worldBuilder().create()) {
            world.getConnection().waitForChunksRender();
            world.getServer().runCommand(GameTests.SPEED);
            world.getServer().runCommand("time set 1000"); // de dia: os moradores trabalham
            // {tick do começo, prédios que a vila já tem ao nascer (o centro e as 2 casas da vila inicial)}
            long[] start = world.getServer().computeOnServer(server -> {
                ServerLevel level = server.overworld();
                BlockPos pos = new BlockPos(0, level.getHeight(Heightmap.Types.MOTION_BLOCKING, 0, 0), 0);
                BlockState state = ModBlocks.VILLAGE_MARKER.defaultBlockState();
                level.setBlockAndUpdate(pos, state);
                ModBlocks.VILLAGE_MARKER.setPlacedBy(level, pos, state, server.getPlayerList().getPlayers().get(0),
                        ItemStack.EMPTY);
                GameTests.autoBuildFounding(server); // a vila nasce sem construir sozinha: liga e planeja a fundação
                return new long[]{level.getGameTime(), village(server).buildings().size()};
            });
            long startTick = start[0];
            // TRÊS prédios novos, construídos pelo workforce (os da vila inicial já nascem prontos e não contam).
            world.getServer().waitFor(server -> village(server).buildings().size() >= start[1] + 3, TIMEOUT);

            world.getServer().runOnServer(server -> {
                ServerLevel level = server.overworld();
                Village village = village(server);
                System.out.println("[oldworld-test] builder: founding buildings took " + (level.getGameTime() - startTick)
                        + " game ticks | buildings: " + village.buildings().stream().map(Building::blueprintId).toList());
                // O chão em volta do prédio (onde a planta tem ar na camada do chão) não pode ter sido cavado.
                for (Building building : village.buildings()) {
                    ConstructionPlans.Plan plan = ConstructionPlans.get(server, building.blueprintId(), building.rotation()).orElseThrow();
                    BlockPos origin = new BlockPos(building.origin().x(), building.origin().y(), building.origin().z());
                    long dug = plan.keepTerrain().stream().filter(r -> level.getBlockState(origin.offset(r)).isAir()).count();
                    System.out.println("[oldworld-test] builder: " + building.blueprintId() + " kept terrain "
                            + plan.keepTerrain().size() + ", dug " + dug);
                    if (dug > 0) {
                        throw new AssertionError(building.blueprintId() + ": " + dug + " ground blocks were dug");
                    }
                }
            });

            world.getServer().runCommand("tp @p 0 ~20 -14");
            context.waitTicks(20);
            world.getConnection().waitForChunksRender();
            context.takeScreenshot("builder_done");
        }
    }

    private static Village village(net.minecraft.server.MinecraftServer server) {
        return VillageSavedData.get(server).all().getFirst();
    }
}
