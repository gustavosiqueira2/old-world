package com.villagemod.test;

import com.villagemod.client.view.IsometricViewScreen;
import com.villagemod.content.entity.SettlerEntity;
import com.villagemod.core.construction.Building;
import com.villagemod.core.construction.Workplace;
import com.villagemod.core.village.BlockCoord;
import com.villagemod.core.village.SettlerKind;
import com.villagemod.core.village.Village;
import com.villagemod.network.OpenVillageViewPayload;
import com.villagemod.registry.ModEntities;
import com.villagemod.registry.ModBlocks;
import com.villagemod.world.Workplaces;
import com.villagemod.world.VillageSavedData;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.UUID;

// TESTE AUTOMÁTICO (H5.2): a padaria com 1 vaga.
// Vila com 1 morador adulto, 1 baú vazio e a padaria já pronta (/village build).
// Confere: o morador ganha a vaga, anda até a frente do Forno de Pão, fica com o pão na mão,
// o 1º pão sai no baú da vila, e a conta de um dia de trabalho dá 4 pães.
public class WorkplaceClientGameTest implements FabricClientGameTest {

    private static final int BAKERY_X = 6;
    private static final int BAKERY_Z = 6;

    @Override
    public void runTest(ClientGameTestContext context) {
        try (TestSingleplayerContext world = context.worldBuilder().create()) {
            world.getConnection().waitForChunksRender();
            world.getServer().runCommand("tick rate 200"); // regra do projeto: testes sempre acelerados
            int y = world.getServer().computeOnServer(server ->
                    server.overworld().getHeight(Heightmap.Types.MOTION_BLOCKING, 0, 0));
            BlockPos chestPos = new BlockPos(-3, y, 0);

            world.getServer().runCommand("time set 1000");
            UUID[] settlerId = new UUID[1];
            int villageId = world.getServer().computeOnServer(server -> {
                ServerLevel level = server.overworld();
                VillageSavedData villages = VillageSavedData.get(server);
                Village village = villages.found("Padaria", "minecraft:overworld", 0, y, 0);
                villages.setAutoBuild(village, false);
                SettlerEntity settler = ModEntities.SETTLER.spawn(level, s -> s.joinVillage(village),
                        new BlockPos(2, y, -3), EntitySpawnReason.MOB_SUMMONED, false, false);
                settler.assignKind(SettlerKind.MAN); // homem, com nome de homem
                villages.addResident(village, settler.getUUID(), SettlerKind.MAN.id());
                settlerId[0] = settler.getUUID();

                level.setBlockAndUpdate(chestPos, Blocks.CHEST.defaultBlockState());
                villages.addChest(village, new BlockCoord(chestPos.getX(), chestPos.getY(), chestPos.getZ()));
                return village.id();
            });

            // y + 1: a planta tem y_offset -1 (o piso desce um bloco), então o canto fica em y.
            world.getServer().runCommand("village build villagemod:e_fac_bread " + BAKERY_X + " " + (y + 1) + " " + BAKERY_Z);
            world.getServer().runCommand("tp @a " + (BAKERY_X + 4) + " " + (y + 8) + " " + (BAKERY_Z - 10) + " 0 30");
            world.getConnection().waitForChunksRender();

            // 1) Ele ganha a vaga e chega ao posto.
            world.getServer().waitFor(server -> settler(server, settlerId[0]) instanceof SettlerEntity s
                    && s.isAtWorkstation(), 1200);
            world.getServer().runOnServer(server -> {
                Village village = VillageSavedData.get(server).findById(villageId).orElseThrow();
                Building bakery = village.buildings().getFirst();
                SettlerEntity settler = (SettlerEntity) settler(server, settlerId[0]);
                System.out.println("[villagemod-test] baker task: " + village.taskOf(settlerId[0])
                        + " at " + settler.blockPosition() + " holding " + settler.getMainHandItem());
                check(bakery.workKey().equals(village.taskOf(settlerId[0])), "settler should work at the bakery");
                check(settler.getMainHandItem().is(Items.BREAD), "baker should hold bread");
                // Do lado do forno de verdade (não do lado de fora da parede).
                BlockPos oven = Workplaces.postOf(server, bakery, Workplaces.of(bakery).orElseThrow());
                double dx = settler.getX() - (oven.getX() + 0.5);
                double dz = settler.getZ() - (oven.getZ() + 0.5);
                System.out.println("[villagemod-test] oven at " + oven + " (" + server.overworld().getBlockState(oven)
                        + "), horizontal distance " + Math.sqrt(dx * dx + dz * dz));
                check(server.overworld().getBlockState(oven).is(ModBlocks.BREAD_OVEN), "post should be the bread oven");
                check(dx * dx + dz * dz <= 2.0 * 2.0, "baker should stand next to the oven");
                // Dentro da padaria: em pé no chão de dentro (o forno fica num pedestal, 1 bloco acima).
                check(settler.getBlockY() == oven.getY() - 1, "baker should stand on the floor inside the bakery");
            });

            // Print da visão com os painéis Tarefas e Moradores ("Padeiro (Padaria)").
            OpenVillageViewPayload view = new OpenVillageViewPayload(villageId, "Padaria", 0, y, 0, 32);
            context.setScreen(() -> new IsometricViewScreen(view));
            context.waitTicks(5);
            context.runOnClient(client -> {
                IsometricViewScreen screen = (IsometricViewScreen) client.gui.screen();
                screen.toggleTasks();
                screen.toggleResidents();
            });
            context.waitTicks(60);
            context.takeScreenshot("bakery_working");
            context.setScreen(() -> null);
            context.waitTicks(5);

            // 2) O 1º pão sai de verdade, com o padeiro no posto. Nos testes do CLIENTE o servidor anda
            //    junto com o cliente, 1 tick por vez: /tick rate e /tick sprint não aceleram (2250 ticks
            //    levavam 2 minutos). Por isso o relógio do forno é adiantado até faltar só 100 ticks.
            int perItem = world.getServer().computeOnServer(server -> {
                Village village = VillageSavedData.get(server).findById(villageId).orElseThrow();
                Building bakery = village.buildings().getFirst();
                int ticks = Workplaces.of(bakery).orElseThrow().ticksPerItem();
                VillageSavedData.get(server).setWorkProgress(village, bakery, ticks - 100);
                return ticks;
            });
            world.getServer().waitFor(server -> bread(server, chestPos) >= 1, 400);

            // 3) A conta do dia: o resto do dia de trabalho (9000 - 1 pão) com o padeiro no posto
            //    rende mais 3 pães. Chama a produção direto, de uma vez, em vez de esperar.
            world.getServer().runOnServer(server -> {
                Village village = VillageSavedData.get(server).findById(villageId).orElseThrow();
                SettlerEntity settler = (SettlerEntity) settler(server, settlerId[0]);
                settler.setAtWorkstation(true);
                Workplaces.tick(server.overworld(), village, Workplace.PRODUCTIVE_TICKS_PER_DAY - perItem);
                System.out.println("[villagemod-test] bread in chest after a work day: " + bread(server, chestPos));
                check(bread(server, chestPos) == 4, "the bakery should make 4 breads a day, got " + bread(server, chestPos));
            });
        }
    }

    private static Object settler(MinecraftServer server, UUID id) {
        return server.overworld().getEntity(id);
    }

    private static int bread(MinecraftServer server, BlockPos chestPos) {
        Container chest = (Container) server.overworld().getBlockEntity(chestPos);
        int total = 0;
        for (int slot = 0; slot < chest.getContainerSize(); slot++) {
            ItemStack stack = chest.getItem(slot);
            if (stack.is(Items.BREAD)) {
                total += stack.getCount();
            }
        }
        return total;
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
