package com.villagemod.test;

import com.villagemod.client.view.IsometricViewScreen;
import com.villagemod.content.entity.SettlerEntity;
import com.villagemod.core.construction.Building;
import com.villagemod.core.village.BlockCoord;
import com.villagemod.core.village.DailySchedule;
import com.villagemod.core.village.SettlerKind;
import com.villagemod.core.village.Village;
import com.villagemod.network.OpenVillageViewPayload;
import com.villagemod.registry.ModEntities;
import com.villagemod.world.FoodBalance;
import com.villagemod.world.VillageGrowth;
import com.villagemod.world.VillageNeeds;
import com.villagemod.world.VillageSavedData;
import com.villagemod.world.VillageWork;
import com.villagemod.world.Workplaces;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.List;
import java.util.UUID;

// TESTE AUTOMÁTICO (H5.6, crescer só com comida garantida).
// Vila com 2 adultos + 1 criança, baú vazio, campo de trigo e padaria prontos (o CAMPO registrado
// primeiro, de propósito). Confere:
//  1) o distribuidor põe 1 adulto em cada local (antes, os 2 iam para o campo, que tem 2 vagas);
//  2) saldo de comida: 4 pães por dia - 3 moradores = +1 (print do painel Necessidades);
//  3) sem cama livre ninguém chega; com 2 casas (6 camas) chega 1 morador (o saldo +1 só cobre 1);
//     no mesmo dia não chega outro, e no dia seguinte o saldo é 0 e ninguém chega;
//  4) com fome, o padeiro trabalha na metade da velocidade;
//  5) depois de 3 dias sem comer, o morador vai embora e some do mundo.
public class GrowthClientGameTest implements FabricClientGameTest {

    @Override
    public void runTest(ClientGameTestContext context) {
        if (!GameTests.shouldRun(getClass())) {
            return;
        }
        try (TestSingleplayerContext world = context.worldBuilder().create()) {
            world.getConnection().waitForChunksRender();
            world.getServer().runCommand(GameTests.SPEED); // regra do projeto: testes sempre acelerados
            int y = world.getServer().computeOnServer(server ->
                    server.overworld().getHeight(Heightmap.Types.MOTION_BLOCKING, 0, 0));
            world.getServer().runCommand("time set 1000");

            int villageId = world.getServer().computeOnServer(server -> {
                ServerLevel level = server.overworld();
                VillageSavedData villages = VillageSavedData.get(server);
                Village village = villages.found("Crescer", "minecraft:overworld", 0, y, 0);
                villages.setAutoBuild(village, false);
                for (SettlerKind kind : List.of(SettlerKind.MAN, SettlerKind.WOMAN, SettlerKind.CHILD)) {
                    SettlerEntity settler = ModEntities.SETTLER.spawn(level, s -> s.joinVillage(village),
                            new BlockPos(2, y, -3), EntitySpawnReason.MOB_SUMMONED, false, false);
                    settler.assignKind(kind);
                    villages.addResident(village, settler.getUUID(), kind.id());
                }
                BlockPos chestPos = new BlockPos(-3, y, 0);
                level.setBlockAndUpdate(chestPos, Blocks.CHEST.defaultBlockState());
                villages.addChest(village, new BlockCoord(chestPos.getX(), chestPos.getY(), chestPos.getZ()));
                return village.id();
            });
            // y + 1: as plantas têm y_offset -1. O campo PRIMEIRO (era o caso que deixava a padaria vazia).
            world.getServer().runCommand("village build villagemod:e_fac_wheat 6 " + (y + 1) + " -16");
            world.getServer().runCommand("village build villagemod:e_fac_bread 6 " + (y + 1) + " 6");

            // 1) 1 adulto em cada local.
            world.getServer().waitFor(server -> {
                Village village = village(server, villageId);
                return village.buildings().size() == 2
                        && village.workersOf(building(village, "villagemod:e_fac_wheat").workKey()).size() == 1
                        && village.workersOf(building(village, "villagemod:e_fac_bread").workKey()).size() == 1;
            }, 200);

            // 2) Saldo +1 e ninguém chega (não há casa).
            world.getServer().runOnServer(server -> {
                Village village = village(server, villageId);
                FoodBalance balance = FoodBalance.of(village);
                System.out.println("[villagemod-test] food balance: produced " + balance.producedPerDay()
                        + ", eaten " + balance.eatenPerDay() + " -> " + balance.balance());
                check(balance.producedPerDay() == 4 && balance.eatenPerDay() == 3, "expected 4 produced and 3 eaten");
                VillageGrowth.Result result = VillageGrowth.tryArrival(server, village);
                System.out.println("[villagemod-test] arrival without houses: " + result);
                check(result == VillageGrowth.Result.NO_FREE_BED, "nobody should arrive without a free bed");
            });
            OpenVillageViewPayload view = new OpenVillageViewPayload(villageId, "Crescer", 0, y, 0, 32);
            context.setScreen(() -> new IsometricViewScreen(view));
            context.waitTicks(5);
            context.runOnClient(client -> ((IsometricViewScreen) client.gui.screen()).toggleNeeds());
            context.waitTicks(40);
            context.takeScreenshot("growth_balance");
            context.setScreen(() -> null);
            context.waitTicks(5);

            // 3) Duas casas (6 camas, 3 livres): o saldo +1 deixa chegar SÓ 1 (o VillageGrowth roda sozinho).
            world.getServer().runCommand("village build villagemod:test_house_1 -22 " + (y + 1) + " -22");
            world.getServer().runCommand("village build villagemod:test_house_1 -22 " + (y + 1) + " 12");
            world.getServer().waitFor(server -> village(server, villageId).residents().size() == 4, 600);
            world.getServer().runOnServer(server -> {
                Village village = village(server, villageId);
                VillageGrowth.Result sameDay = VillageGrowth.tryArrival(server, village);
                FoodBalance balance = FoodBalance.of(village);
                System.out.println("[villagemod-test] after arrival: residents " + village.residents().size()
                        + ", same day: " + sameDay + ", balance " + balance.balance());
                check(sameDay == VillageGrowth.Result.ALREADY_TODAY, "only one arrival per day");
                check(balance.balance() == 0, "4 breads for 4 residents should leave balance 0");
            });
            world.getServer().runCommand("time add 24000"); // dia seguinte, mesma hora (manhã)
            world.getServer().runOnServer(server -> {
                VillageGrowth.Result nextDay = VillageGrowth.tryArrival(server, village(server, villageId));
                System.out.println("[villagemod-test] next day: " + nextDay);
                check(nextDay == VillageGrowth.Result.NO_FOOD, "no arrival without spare food");
            });

            // 4) O padeiro com fome produz na metade da velocidade.
            world.getServer().runOnServer(server -> {
                ServerLevel level = server.overworld();
                VillageSavedData villages = VillageSavedData.get(server);
                Village village = village(server, villageId);
                VillageWork.schedule(server, village);
                Building bakery = building(village, "villagemod:e_fac_bread");
                UUID bakerId = village.workersOf(bakery.workKey()).getFirst();
                SettlerEntity baker = (SettlerEntity) level.getEntity(bakerId);
                long day = Math.floorDiv(level.getOverworldClockTime(), DailySchedule.TICKS_PER_DAY);

                villages.setWorkProgress(village, bakery, 0);
                baker.setAtWorkstation(true);
                Workplaces.tick(level, village, 20);
                int fed = village.workplace(bakery).progress();

                villages.recordMeal(village, List.of(), List.of(bakerId), day); // ficou sem comer
                villages.setWorkProgress(village, bakery, 0);
                baker.setAtWorkstation(true);
                Workplaces.tick(level, village, 20);
                int hungry = village.workplace(bakery).progress();
                System.out.println("[villagemod-test] bakery progress in 20 ticks: fed " + fed + ", hungry " + hungry
                        + " (baker hungry: " + baker.isHungry() + ")");
                check(fed == 20 && hungry == 10, "hungry baker should work at half speed");
            });

            // 5) Morador 3 dias sem comer vai embora. A criança já está com 2 dias; a refeição (baú sem
            //    comida) dá o 3º. Os outros ficam com 1 ou 2 dias e continuam.
            world.getServer().runOnServer(server -> {
                ServerLevel level = server.overworld();
                VillageSavedData villages = VillageSavedData.get(server);
                Village village = village(server, villageId);
                UUID child = village.residents().stream()
                        .filter(id -> SettlerKind.CHILD.id().equals(village.residentKinds().get(id)))
                        .findFirst().orElseThrow();
                long day = Math.floorDiv(level.getOverworldClockTime(), DailySchedule.TICKS_PER_DAY);
                villages.recordMeal(village, List.of(), List.of(child), day);
                villages.recordMeal(village, List.of(), List.of(child), day);
                int before = village.residents().size();
                VillageNeeds.serveMeal(level, village, day + 1);
                System.out.println("[villagemod-test] after 3rd hungry day: residents " + before + " -> "
                        + village.residents().size() + ", hungry days " + village.hungryDays().values());
                check(!village.residents().contains(child), "the starving child should have left");
                check(village.residents().size() == before - 1, "only the child should leave");
                check(level.getEntity(child) == null || level.getEntity(child).isRemoved(), "the child should be gone from the world");
            });
        }
    }

    private static Village village(MinecraftServer server, int id) {
        return VillageSavedData.get(server).findById(id).orElseThrow();
    }

    private static Building building(Village village, String blueprintId) {
        return village.buildings().stream().filter(b -> b.blueprintId().equals(blueprintId)).findFirst().orElseThrow();
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
