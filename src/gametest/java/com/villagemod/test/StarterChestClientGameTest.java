package com.villagemod.test;

import com.villagemod.core.village.Village;
import com.villagemod.registry.ModBlocks;
import com.villagemod.world.ConstructionPlans;
import com.villagemod.world.VillageChests;
import com.villagemod.world.VillageSavedData;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

// TESTE AUTOMÁTICO: ao colocar o Marco da Vila, o baú já vem com o material da primeira casa e da padaria.
// O /setblock não chama o setPlacedBy, então o teste coloca o bloco e chama o setPlacedBy na mão,
// com o jogador como "quem colocou" (igual ao jogo faz).
public class StarterChestClientGameTest implements FabricClientGameTest {

    @Override
    public void runTest(ClientGameTestContext context) {
        try (TestSingleplayerContext world = context.worldBuilder().create()) {
            world.getConnection().waitForChunksRender();
            world.getServer().runOnServer(server -> {
                ServerLevel level = server.overworld();
                int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING, 0, 0);
                BlockPos pos = new BlockPos(0, y, 0);
                BlockState state = ModBlocks.VILLAGE_MARKER.defaultBlockState();
                level.setBlockAndUpdate(pos, state);
                ModBlocks.VILLAGE_MARKER.setPlacedBy(level, pos, state, server.getPlayerList().getPlayers().get(0),
                        ItemStack.EMPTY);

                Village village = VillageSavedData.get(server).all().iterator().next();
                Map<Item, Integer> inChest = VillageChests.totals(level, village);
                // Kit = primeira casa + padaria.
                Map<Item, Integer> expected = new HashMap<>();
                for (String id : List.of("villagemod:test_house_1", "villagemod:e_fac_bread")) {
                    ConstructionPlans.totalNeeds(ConstructionPlans.get(server, id).orElseThrow())
                            .forEach((item, n) -> expected.merge(item, n, Integer::sum));
                }
                System.out.println("[villagemod-test] starter chest: " + inChest);
                System.out.println("[villagemod-test] expected:      " + expected);
                if (!inChest.equals(expected)) {
                    throw new AssertionError("starter chest " + inChest + " != " + expected);
                }
            });
            context.waitTicks(10);
            context.takeScreenshot("starter_chest");
        }
    }
}
