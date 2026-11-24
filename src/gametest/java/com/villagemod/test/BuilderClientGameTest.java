package com.villagemod.test;

import com.villagemod.content.entity.SettlerEntity;
import com.villagemod.core.construction.Building;
import com.villagemod.core.village.SettlerKind;
import com.villagemod.core.village.Village;
import com.villagemod.registry.ModBlocks;
import com.villagemod.world.ConstructionPlans;
import com.villagemod.world.VillageSavedData;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.UUID;

// TESTE AUTOMÁTICO (construtor): funda uma vila pelo marco (2 adultos com o kit da casa, do campo, da padaria
// e da praça) e espera os dois construírem as QUATRO obras da fundação.
// Confere: as duas ficam prontas e nenhum construtor se machucou (ficar emparedado ou cair tira vida).
// Mostra quantos ticks de jogo levou, para comparar mudanças no caminho do construtor.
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
            long startTick = world.getServer().computeOnServer(server -> {
                ServerLevel level = server.overworld();
                BlockPos pos = new BlockPos(0, level.getHeight(Heightmap.Types.MOTION_BLOCKING, 0, 0), 0);
                BlockState state = ModBlocks.VILLAGE_MARKER.defaultBlockState();
                level.setBlockAndUpdate(pos, state);
                ModBlocks.VILLAGE_MARKER.setPlacedBy(level, pos, state, server.getPlayerList().getPlayers().get(0),
                        ItemStack.EMPTY);
                return level.getGameTime();
            });

            world.getServer().waitFor(server -> village(server).buildings().size() >= 4, TIMEOUT);

            world.getServer().runOnServer(server -> {
                ServerLevel level = server.overworld();
                Village village = village(server);
                System.out.println("[villagemod-test] builder: founding buildings took " + (level.getGameTime() - startTick)
                        + " game ticks | buildings: " + village.buildings().stream().map(Building::blueprintId).toList());
                // O chão em volta do prédio (onde a planta tem ar na camada do chão) não pode ter sido cavado.
                for (Building building : village.buildings()) {
                    ConstructionPlans.Plan plan = ConstructionPlans.get(server, building.blueprintId()).orElseThrow();
                    BlockPos origin = new BlockPos(building.origin().x(), building.origin().y(), building.origin().z());
                    long dug = plan.keepTerrain().stream().filter(r -> level.getBlockState(origin.offset(r)).isAir()).count();
                    System.out.println("[villagemod-test] builder: " + building.blueprintId() + " kept terrain "
                            + plan.keepTerrain().size() + ", dug " + dug);
                    if (dug > 0) {
                        throw new AssertionError(building.blueprintId() + ": " + dug + " ground blocks were dug");
                    }
                }
                for (UUID id : village.residents()) {
                    if (level.getEntity(id) instanceof SettlerEntity settler) {
                        System.out.println("[villagemod-test] builder: " + settler.getName().getString() + " ("
                                + settler.getKind().id() + ") health " + settler.getHealth() + "/" + settler.getMaxHealth());
                        // Só os construtores (adultos) contam: a criança não trabalha e passeia o teste todo
                        // (com 4 obras ele ficou bem mais longo e ela chegou a perder 1 de vida passeando).
                        if (settler.getHealth() < settler.getMaxHealth() && settler.getKind() != SettlerKind.CHILD) {
                            throw new AssertionError(settler.getName().getString() + " got hurt while building");
                        }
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
