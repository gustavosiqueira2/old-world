package com.villagemod.test;

import com.villagemod.client.view.IsometricViewScreen;
import com.villagemod.content.entity.SettlerEntity;
import com.villagemod.network.OpenVillageViewPayload;
import com.villagemod.core.village.Village;
import com.villagemod.registry.ModEntities;
import com.villagemod.world.VillageSavedData;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;

// TESTE AUTOMÁTICO (H4.2): o construtor da vila levanta a Casa Pequena bloco a bloco?
// Roda junto com os outros: .\gradlew runClientGameTest
public class ConstructionClientGameTest implements FabricClientGameTest {

    // Onde fica a casa (o canto) em relação ao marco da vila de teste, que fica em (0, y, 0).
    private static final int HOUSE_X = 6;
    private static final int HOUSE_Z = 6;

    @Override
    public void runTest(ClientGameTestContext context) {
        try (TestSingleplayerContext world = context.worldBuilder().create()) {
            world.getConnection().waitForChunksRender();
            int y = world.getServer().computeOnServer(server ->
                    server.overworld().getHeight(Heightmap.Types.MOTION_BLOCKING, 0, 0));

            // Funda uma vila por código (sem o Marco, para o teste ser previsível) com UM morador.
            int villageId = world.getServer().computeOnServer(server -> {
                ServerLevel level = server.overworld();
                VillageSavedData villages = VillageSavedData.get(server);
                Village village = villages.found("Teste", "minecraft:overworld", 0, y, 0);
                SettlerEntity settler = ModEntities.SETTLER.spawn(level, s -> s.joinVillage(village),
                        new BlockPos(2, y, -3), EntitySpawnReason.MOB_SUMMONED, false, false);
                villages.addResident(village, settler.getUUID());
                return village.id();
            });

            // De dia (o construtor só trabalha de dia) e com a obra criada.
            world.getServer().runCommand("time set 1000");
            world.getServer().runCommand("village construct villagemod:small_house " + HOUSE_X + " " + y + " " + HOUSE_Z);
            world.getServer().runCommand("tp @a " + (HOUSE_X + 3) + " " + (y + 6) + " " + (HOUSE_Z - 9) + " 0 30");
            world.getConnection().waitForChunksRender();

            // Deixa trabalhar um pouco e tira um print da obra pela metade.
            context.waitTicks(200);
            context.takeScreenshot("construction_in_progress");

            // Abre a visão isométrica da vila com os dois painéis (inventário e construções).
            OpenVillageViewPayload view = new OpenVillageViewPayload(villageId, "Teste", 0, y, 0, 32);
            context.setScreen(() -> new IsometricViewScreen(view));
            context.waitTicks(5);
            context.runOnClient(client -> {
                IsometricViewScreen screen = (IsometricViewScreen) client.gui.screen();
                screen.toggleInventory();
                screen.toggleSites();
            });
            context.waitTicks(60); // tempo para as respostas do servidor chegarem e a barra andar
            context.takeScreenshot("village_view_panels");
            context.setScreen(() -> null); // fecha a visão (a câmera volta para o jogador)
            context.waitTicks(5);

            // Acelera o tempo do servidor e espera a obra sumir da lista (= terminou).
            world.getServer().runCommand("tick sprint 4000");
            world.getServer().waitFor(server -> VillageSavedData.get(server).findById(villageId)
                    .map(v -> v.sites().isEmpty()).orElse(false), 3000);

            // Confere os blocos da casa, como no teste da H4.1.
            world.getServer().runOnServer(server -> {
                ServerLevel level = server.overworld();
                int nonAir = 0;
                for (BlockPos pos : BlockPos.betweenClosed(HOUSE_X, y, HOUSE_Z, HOUSE_X + 6, y + 4, HOUSE_Z + 6)) {
                    if (!level.getBlockState(pos).isAir()) {
                        nonAir++;
                    }
                }
                System.out.println("[villagemod-test] construction finished, non-air blocks: " + nonAir);
                if (!level.getBlockState(new BlockPos(HOUSE_X, y, HOUSE_Z)).is(Blocks.COBBLESTONE) || nonAir != 171) {
                    throw new AssertionError("House was not built correctly: non-air blocks = " + nonAir);
                }
            });
            world.getConnection().waitForChunksRender();
            context.waitTicks(20);
            context.takeScreenshot("construction_finished");
        }
    }
}
