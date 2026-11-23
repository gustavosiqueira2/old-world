package com.villagemod.test;

import com.villagemod.client.view.IsometricViewScreen;
import com.villagemod.content.entity.SettlerEntity;
import com.villagemod.core.village.BlockCoord;
import com.villagemod.core.village.SettlerKind;
import com.villagemod.core.village.Village;
import com.villagemod.network.OpenVillageViewPayload;
import com.villagemod.registry.ModEntities;
import com.villagemod.world.VillageChests;
import com.villagemod.world.VillageSavedData;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.Map;

// TESTE AUTOMÁTICO (H4.2 + logística): a obra NÃO COMEÇA sem 100% do material (o painel mostra o que
// falta); quando o material chega, o construtor pega no baú da vila, constrói e termina.
// Roda junto com os outros: .\gradlew runClientGameTest
public class ConstructionClientGameTest implements FabricClientGameTest {

    // Onde fica a casa (o canto) e o baú, em relação ao marco da vila de teste, que fica em (0, y, 0).
    private static final int HOUSE_X = 6;
    private static final int HOUSE_Z = 6;
    private static final BlockPos CHEST_OFFSET = new BlockPos(-3, 0, 0);

    // Tudo o que a Casa Pequena gasta, MENOS as 49 lajes do telhado (que chegam depois).
    // 171 blocos, mas a porta tem 2 blocos e gasta 1 item: 170 itens no total.
    private static final Map<Item, Integer> MATERIALS_WITHOUT_ROOF = Map.of(
            Items.COBBLESTONE, 49,
            Items.OAK_PLANKS, 55,
            Items.OAK_LOG, 12,
            Items.GLASS, 3,
            Items.OAK_DOOR, 1,
            Items.TORCH, 1);
    private static final int ROOF_SLABS = 49;

    @Override
    public void runTest(ClientGameTestContext context) {
        try (TestSingleplayerContext world = context.worldBuilder().create()) {
            world.getConnection().waitForChunksRender();
            world.getServer().runCommand("tick rate 200"); // regra do projeto: testes sempre acelerados
            int y = world.getServer().computeOnServer(server ->
                    server.overworld().getHeight(Heightmap.Types.MOTION_BLOCKING, 0, 0));
            BlockPos chestPos = CHEST_OFFSET.offset(0, y, 0);

            // Vila de teste com UM morador e UM baú com o material (sem as lajes do telhado).
            int villageId = world.getServer().computeOnServer(server -> {
                ServerLevel level = server.overworld();
                VillageSavedData villages = VillageSavedData.get(server);
                Village village = villages.found("Teste", "minecraft:overworld", 0, y, 0);
                // Sem construção automática (H4.5): o teste controla quais obras existem.
                villages.setAutoBuild(village, false);
                SettlerEntity settler = ModEntities.SETTLER.spawn(level, s -> s.joinVillage(village),
                        new BlockPos(2, y, -3), EntitySpawnReason.MOB_SUMMONED, false, false);
                // O tipo é sorteado ao nascer: 1 em 3 dá criança, que não trabalha e travava o teste.
                settler.assignKind(SettlerKind.MAN); // homem, com nome de homem
                villages.addResident(village, settler.getUUID(), SettlerKind.MAN.id());

                level.setBlockAndUpdate(chestPos, Blocks.CHEST.defaultBlockState());
                villages.addChest(village, new BlockCoord(chestPos.getX(), chestPos.getY(), chestPos.getZ()));
                Container chest = (Container) level.getBlockEntity(chestPos);
                MATERIALS_WITHOUT_ROOF.forEach((item, count) -> VillageChests.put(chest, item, count));
                return village.id();
            });

            world.getServer().runCommand("time set 1000");
            // y + 1: a planta tem y_offset -1 (o piso desce um bloco), então o canto fica em y.
            world.getServer().runCommand("village construct villagemod:small_house " + HOUSE_X + " " + (y + 1) + " " + HOUSE_Z);
            world.getServer().runCommand("tp @a " + (HOUSE_X + 3) + " " + (y + 6) + " " + (HOUSE_Z - 9) + " 0 30");
            world.getConnection().waitForChunksRender();

            // Logo no começo: painel com a lista completa de materiais (as lajes em vermelho).
            OpenVillageViewPayload startView = new OpenVillageViewPayload(villageId, "Teste", 0, y, 0, 32);
            context.setScreen(() -> new IsometricViewScreen(startView));
            context.waitTicks(5);
            context.runOnClient(client -> {
                IsometricViewScreen screen = (IsometricViewScreen) client.gui.screen();
                screen.toggleTasks();
                screen.toggleMaterials();
            });
            context.waitTicks(40);
            context.takeScreenshot("panel_materials_start");
            context.setScreen(() -> null);
            context.waitTicks(5);

            // Sem as lajes, a obra fica na fila SEM COMEÇAR. Acelera um pouco e confere que nada foi feito.
            world.getServer().waitFor(server -> VillageSavedData.get(server).findById(villageId)
                    .map(v -> !v.sites().isEmpty() && "queued".equals(v.sites().get(0).status())).orElse(false), 100);
            world.getServer().runCommand("tick sprint 600");
            world.getServer().waitFor(server -> !server.tickRateManager().isSprinting(), 3000);
            world.getServer().runOnServer(server -> {
                var site = VillageSavedData.get(server).findById(villageId).orElseThrow().sites().get(0);
                System.out.println("[villagemod-test] queued, started=" + site.started() + " progress=" + site.progress()
                        + " missing: " + site.missing());
                if (site.started() || site.progress() != 0) {
                    throw new AssertionError("Construction started without all materials: progress " + site.progress());
                }
                if (!Integer.valueOf(ROOF_SLABS).equals(site.missing().get("minecraft:oak_slab"))) {
                    throw new AssertionError("Expected 49 oak slabs missing, got " + site.missing());
                }
            });

            // Print do painel de construções mostrando o rosto do construtor e o que falta.
            OpenVillageViewPayload view = new OpenVillageViewPayload(villageId, "Teste", 0, y, 0, 32);
            context.setScreen(() -> new IsometricViewScreen(view));
            context.waitTicks(5);
            context.runOnClient(client -> {
                IsometricViewScreen screen = (IsometricViewScreen) client.gui.screen();
                screen.toggleInventory();
                screen.toggleTasks();
                screen.toggleMaterials(); // abre a lista completa de materiais
            });
            context.waitTicks(40);
            context.takeScreenshot("panel_missing_materials");
            context.setScreen(() -> null);
            context.waitTicks(5);

            // O material do telhado chega: o construtor busca e termina a casa.
            world.getServer().runOnServer(server -> VillageChests.put(
                    (Container) server.overworld().getBlockEntity(chestPos), Items.OAK_SLAB, ROOF_SLABS));
            world.getServer().runCommand("tick sprint 4000");
            world.getServer().waitFor(server -> VillageSavedData.get(server).findById(villageId)
                    .map(v -> v.sites().isEmpty()).orElse(false), 3000);
            world.getServer().runCommand("tick sprint stop");

            // Confere: a casa está completa E o baú ficou vazio (gastou exatamente o que a casa pede).
            world.getServer().runOnServer(server -> {
                ServerLevel level = server.overworld();
                int nonAir = 0;
                for (BlockPos pos : BlockPos.betweenClosed(HOUSE_X, y, HOUSE_Z, HOUSE_X + 6, y + 4, HOUSE_Z + 6)) {
                    if (!level.getBlockState(pos).isAir()) {
                        nonAir++;
                    }
                }
                Container chest = (Container) level.getBlockEntity(chestPos);
                int leftInChest = 0;
                for (int slot = 0; slot < chest.getContainerSize(); slot++) {
                    ItemStack stack = chest.getItem(slot);
                    leftInChest += stack.getCount();
                }
                System.out.println("[villagemod-test] construction finished, non-air blocks: " + nonAir
                        + ", items left in chest: " + leftInChest);
                if (nonAir != 171) {
                    throw new AssertionError("House was not built correctly: non-air blocks = " + nonAir);
                }
                if (leftInChest != 0) {
                    throw new AssertionError("Builder should have used every item, but " + leftInChest + " are left");
                }
            });
            world.getConnection().waitForChunksRender();
            context.waitTicks(20);
            context.takeScreenshot("construction_finished");
        }
    }
}
