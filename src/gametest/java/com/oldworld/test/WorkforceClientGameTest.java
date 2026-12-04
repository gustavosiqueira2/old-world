package com.oldworld.test;

import com.oldworld.client.view.IsometricViewScreen;
import com.oldworld.client.view.ReachMarkers;
import com.oldworld.core.construction.Building;
import com.oldworld.core.construction.ConstructionSite;
import com.oldworld.core.village.Village;
import com.oldworld.network.BuildingReachPayload;
import com.oldworld.network.OpenVillageViewPayload;
import com.oldworld.world.FoodBalance;
import com.oldworld.world.VillageSavedData;
import com.oldworld.world.VillageWork;
import com.oldworld.world.Workplaces;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.List;

// TESTE AUTOMÁTICO (workforce): a mão de obra da vila é um NÚMERO, calculado e salvo no servidor
// (não há mais entidades de morador). Confere:
//  1) vila nova nasce com o workforce do marco (10);
//  2) com 2 de workforce, a fazenda e a padaria recebem 1 cada;
//  3) saldo de comida: o que os locais fazem por dia menos 1 por ponto de workforce;
//  4) com a vila com fome, a produção anda na metade da velocidade;
//  5) uma obra recebe 1 de workforce e anda SOZINHA (SiteBuilder); a casa pronta dá +2 de workforce;
//  6) quem está SEM o workforce que precisa (VillageWork.understaffed): o campo com 1 de 2 vagas; e o
//     workforce USADO (o painel mostra livre/total);
//  7) print do painel da vila com o painel de tarefas e o selo vermelho de "parado" em cima do campo.
// Rode só ele: .\gradlew runClientGameTest -Ptests=Workforce
public class WorkforceClientGameTest implements FabricClientGameTest {

    private static final String HOUSE = "oldworld:e_house_1";
    private static final String BAKERY = "oldworld:e_fac_bread";
    private static final String FIELD = "oldworld:e_fac_wheat_main";
    // Limite de espera da casa (ticks de jogo), com folga.
    private static final int HOUSE_TIMEOUT = 20000;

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
            world.getServer().runCommand("time set 1000"); // de dia: o workforce trabalha

            // 1) Vila nova: o workforce do marco. Depois o teste diminui para 2, para as contas ficarem pequenas.
            int villageId = world.getServer().computeOnServer(server -> {
                VillageSavedData villages = VillageSavedData.get(server);
                Village village = villages.found("Forca", "minecraft:overworld", 0, y, 0);
                villages.setAutoBuild(village, false);
                System.out.println("[oldworld-test] new village workforce: " + village.workforce());
                check(village.workforce() == Village.FOUNDING_WORKFORCE,
                        "a new village should start with " + Village.FOUNDING_WORKFORCE + ", got " + village.workforce());
                villages.setBaseWorkforce(village, 2);
                check(village.workforce() == 2, "base 2 and no buildings should give 2, got " + village.workforce());
                return village.id();
            });

            // 2) Fazenda e padaria prontas: 1 de workforce em cada.
            // y + 1: as plantas têm y_offset -1 (o piso desce um bloco), então o canto fica em y.
            world.getServer().runCommand("village build " + BAKERY + " 6 " + (y + 1) + " 6");
            world.getServer().runCommand("village build " + FIELD + " 6 " + (y + 1) + " -16");
            world.getServer().waitFor(server -> {
                Village village = village(server, villageId);
                return village.buildings().size() == 2
                        && village.workforceOf(building(village, BAKERY).workKey()) == 1
                        && village.workforceOf(building(village, FIELD).workKey()) == 1;
            }, 400);

            world.getServer().runOnServer(server -> {
                Village village = village(server, villageId);
                // Prédios de trabalho não dão workforce: continua 2.
                check(village.workforce() == 2, "workplaces should not change the workforce, got " + village.workforce());

                // 3) Saldo de comida: 2 de workforce comem 2 por dia.
                FoodBalance balance = FoodBalance.of(village);
                System.out.println("[oldworld-test] food balance: produced " + balance.producedPerDay()
                        + ", eaten " + balance.eatenPerDay() + " = " + balance.balance());
                check(balance.eatenPerDay() == 2, "2 workforce should eat 2 a day, got " + balance.eatenPerDay());
                check(balance.producedPerDay() > 0, "the farm and the bakery should produce food");

                // 4) Com fome, a produção anda na metade: o relógio da padaria em 1 "segundo" (20 ticks).
                VillageSavedData villages = VillageSavedData.get(server);
                Building bakery = building(village, BAKERY);
                villages.setWorkProgress(village, bakery, 0);
                Workplaces.tick(server.overworld(), village, 20);
                int fed = village.workplace(bakery).progress();
                villages.setWorkProgress(village, bakery, 0);
                village.setHungry(true);
                Workplaces.tick(server.overworld(), village, 20);
                int hungry = village.workplace(bakery).progress();
                village.setHungry(false);
                villages.setWorkProgress(village, bakery, 0);
                System.out.println("[oldworld-test] bakery progress in 20 ticks: fed " + fed + ", hungry " + hungry);
                check(fed == 20 && hungry == 10, "hungry should work at half speed, got " + fed + " / " + hungry);

                // 6) O workforce GASTO e quem está com falta: o campo tem 2 vagas e só 1 de workforce.
                List<BuildingReachPayload.Target> missing = VillageWork.understaffed(server, village);
                System.out.println("[oldworld-test] used workforce " + village.usedWorkforce() + " of "
                        + village.workforce() + ", understaffed " + missing);
                check(village.usedWorkforce() == 2, "both workforce should be working, got " + village.usedWorkforce());
                check(missing.equals(List.of(new BuildingReachPayload.Target(building(village, FIELD).id(), false))),
                        "only the field (1 of 2) should be understaffed, got " + missing);
            });

            // 5) Uma casa: obra com material, 1 de workforce nela, anda sozinha e dá +2 quando fica pronta.
            world.getServer().runCommand("village construct " + HOUSE + " -20 " + (y + 1) + " -20");
            world.getServer().runCommand("execute as @p at @p run village give material 10");
            world.getServer().waitFor(server -> {
                Village village = village(server, villageId);
                return village.sites().stream().anyMatch(site -> village.workforceOf(site.taskKey()) == 1
                        && site.progress() > 0);
            }, 600);
            world.getServer().runOnServer(server -> {
                Village village = village(server, villageId);
                ConstructionSite site = village.sites().getFirst();
                System.out.println("[oldworld-test] house site: workforce " + village.workforceOf(site.taskKey())
                        + ", progress " + site.progress() + " | assignments " + village.assignments());
            });
            world.getServer().runCommand("tp @a -14 " + (y + 10) + " -32 20 35");
            world.getServer().waitFor(server -> village(server, villageId).workforce() == 4, HOUSE_TIMEOUT);
            world.getServer().runOnServer(server -> {
                Village village = village(server, villageId);
                System.out.println("[oldworld-test] after the house: workforce " + village.workforce()
                        + ", buildings " + village.buildings().stream().map(Building::blueprintId).toList());
                check(village.sites().isEmpty(), "the house site should be finished");
                check(village.buildings().stream().anyMatch(b -> b.blueprintId().equals(HOUSE)), "the house should be built");
            });

            // 7) Print: painel da vila e o de tarefas. Tira o workforce do marco (sobra o 2 da casa) para o
            // campo ficar de novo com 1 de 2 e ganhar o selo vermelho de "parado".
            world.getServer().runOnServer(server -> VillageSavedData.get(server).setBaseWorkforce(village(server, villageId), 0));
            world.getServer().runCommand("time set 1000"); // de dia: à noite ninguém trabalha e não há selo
            world.getConnection().waitForChunksRender();
            OpenVillageViewPayload view = new OpenVillageViewPayload(villageId, "Forca", 0, y, 0, 32);
            context.setScreen(() -> new IsometricViewScreen(view));
            context.waitTicks(5);
            context.runOnClient(client -> ((IsometricViewScreen) client.gui.screen()).toggleTasks());
            context.waitTicks(60);
            context.waitFor(client -> ReachMarkers.lastStoppedDrawn() == 1, 200);
            context.takeScreenshot("workforce_panels");
            context.setScreen(() -> null);
            context.waitTicks(5);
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
