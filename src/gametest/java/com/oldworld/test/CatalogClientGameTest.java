package com.oldworld.test;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import com.mojang.blaze3d.platform.InputConstants;
import com.oldworld.client.view.BlueprintCatalog;
import com.oldworld.client.view.PlacementInfoPanel;
import com.oldworld.client.view.RoadMode;
import com.oldworld.client.view.BuildMenu;
import com.oldworld.client.view.IsometricViewScreen;
import com.oldworld.client.view.PlacementMode;
import com.oldworld.core.construction.Blueprint;
import com.oldworld.core.construction.BlueprintLibrary;
import com.oldworld.core.construction.Building;
import com.oldworld.core.construction.BuildingCategory;
import com.oldworld.core.construction.ConstructionSite;
import com.oldworld.core.village.BlockCoord;
import com.oldworld.core.village.Village;
import com.oldworld.network.BlueprintCatalogPayload;
import com.oldworld.network.OpenVillageViewPayload;
import com.oldworld.world.VillageSavedData;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

// TESTE AUTOMÁTICO (H6.1 e H6.2): plantas organizadas por função e o menu de construção.
//  1) toda planta carregada tem o nome no padrão (cultura)_(função)_(nome) combinando com a categoria,
//     e a conferência acusa nomes errados;
//  2) um save ANTIGO (nomes test_house_* e a small_house apagada) carrega com os nomes novos;
//  3) o cliente pede a lista de plantas de nível 1 de uma vila e recebe cada uma na função certa, com tamanho,
//     e material;
//  4) na visão, a barra de construção com GRUPOS: cada grupo mostra os botões das plantas dele (prints),
//     um grupo por vez; ESC fecha o grupo.
// Roda com: .\gradlew runClientGameTest -Ptests=Catalog
public class CatalogClientGameTest implements FabricClientGameTest {

    // Uma vila salva antes da H6.1, no formato do arquivo (JSON em vez de NBT, mas o Codec é o mesmo).
    private static final String OLD_VILLAGE = """
            {"id": 1, "name": "Velha", "dimension": "minecraft:overworld", "x": 0, "y": 64, "z": 0, "radius": 32,
             "sites": [
               {"blueprint": "oldworld:test_house_2", "x": 1, "y": 64, "z": 1},
               {"blueprint": "oldworld:small_house", "x": 20, "y": 64, "z": 20}],
             "buildings": [
               {"blueprint": "oldworld:test_house_1", "x": 6, "y": 64, "z": 1},
               {"blueprint": "oldworld:small_house", "x": 9, "y": 64, "z": 9},
               {"blueprint": "oldworld:e_fac_bread", "x": 30, "y": 64, "z": 30}],
             "workplaces": {
               "work:oldworld:e_fac_bread@30,64,30": {"priority": 7},
               "work:oldworld:small_house@9,64,9": {}}}
            """;

    @Override
    public void runTest(ClientGameTestContext context) {
        if (!GameTests.shouldRun(getClass())) {
            return;
        }
        try (TestSingleplayerContext world = context.worldBuilder().create()) {
            world.getConnection().waitForChunksRender();
            world.getServer().runCommand(GameTests.SPEED); // regra do projeto: testes sempre acelerados (500 ticks/s)

            // 1) Nomes x categorias. As plantas são lidas pelo servidor, então a conferência roda lá.
            world.getServer().runOnServer(server -> {
                List<String> problems = new ArrayList<>();
                for (Blueprint blueprint : BlueprintLibrary.all()) {
                    if (blueprint.namingProblem() != null) {
                        problems.add(blueprint.id() + "=" + blueprint.namingProblem());
                    }
                }
                System.out.println("[oldworld-test] naming problems: " + problems);
                check(problems.isEmpty(), "every blueprint should follow (culture)_(function)_(name): " + problems);
                // A conferência acusa os erros: nome de casa com categoria de trabalho, e nome fora do padrão.
                check("mismatch".equals(fake("oldworld:e_house_wrong", BuildingCategory.WORK).namingProblem()),
                        "e_house_* with category work should be a mismatch");
                check("bad_name".equals(fake("oldworld:barn", BuildingCategory.WORK).namingProblem()),
                        "a name without culture/function should be bad_name");
                check("bad_name".equals(fake("oldworld:e_shop_bread", BuildingCategory.WORK).namingProblem()),
                        "an unknown function should be bad_name");
            });

            // 2) Migração de um save antigo.
            Village old = VillageSavedData.VILLAGE_CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString(OLD_VILLAGE))
                    .getOrThrow(message -> new AssertionError("old village did not load: " + message));
            List<String> sites = old.sites().stream().map(ConstructionSite::blueprintId).toList();
            List<String> buildings = old.buildings().stream().map(Building::blueprintId).toList();
            List<String> workplaces = List.copyOf(old.workplaces().keySet());
            System.out.println("[oldworld-test] migrated sites " + sites + ", buildings " + buildings
                    + ", workplaces " + workplaces);
            // As casas antigas (test_house -> e_house_simple) foram REMOVIDAS: saem do save; a padaria fica.
            check(sites.isEmpty(), "sites of removed blueprints should be dropped: " + sites);
            check(buildings.equals(List.of("oldworld:e_fac_bread")),
                    "buildings were not migrated: " + buildings);
            // Prédios sem número (save antigo) ganham um ao carregar, e a chave do local de trabalho passa
            // de "work:<planta>@x,y,z" para "work:#<número>", mantendo o estado.
            Building oldBakery = old.buildings().getFirst();
            check(oldBakery.id() > 0 && old.nextBuildingId() > oldBakery.id(),
                    "the old bakery should get an id: " + oldBakery + ", next " + old.nextBuildingId());
            check(workplaces.equals(List.of("work:#" + oldBakery.id())),
                    "workplaces were not migrated: " + workplaces);
            check(old.workplaces().get(oldBakery.workKey()).priority() == 7,
                    "the bakery should keep its priority");

            // 3) A lista de plantas chega no cliente (pedida para uma vila de teste).
            int y = world.getServer().computeOnServer(server ->
                    server.overworld().getHeight(Heightmap.Types.MOTION_BLOCKING, 0, 0));
            int villageId = world.getServer().computeOnServer(server -> {
                VillageSavedData villages = VillageSavedData.get(server);
                Village village = villages.found("Catalogo", "minecraft:overworld", 0, y, 0);
                villages.setAutoBuild(village, false);
                return village.id();
            });
            context.runOnClient(client -> BlueprintCatalog.request(villageId));
            context.waitFor(client -> BlueprintCatalog.received(villageId), 100);
            List<String> houses = ids(BlueprintCatalog.of("house"));
            List<String> work = ids(BlueprintCatalog.of("work"));
            System.out.println("[oldworld-test] catalog: house " + houses + ", work " + work);
            for (BlueprintCatalogPayload.Entry entry : BlueprintCatalog.all()) {
                System.out.println("[oldworld-test]   " + entry.id() + " " + entry.sizeX() + "x" + entry.sizeY() + "x"
                        + entry.sizeZ() + " material " + entry.material());
            }
            // Só plantas de nível 1 (e que não são parte de outra). As 6 casas são UM botão só (o grupo).
            check(houses.equals(List.of("oldworld:e_house")), "houses: " + houses);
            List<String> houseVariants = BlueprintCatalog.of("house").getFirst().variants();
            check(houseVariants.size() == 6, "the house button should have the 6 variants: " + houseVariants);
            check(work.equals(List.of("oldworld:e_fac_bread", "oldworld:e_fac_material", "oldworld:e_fac_wheat_main")),
                    "work: " + work);
            List<String> strut = ids(BlueprintCatalog.of("strut"));
            check(strut.equals(List.of("oldworld:e_strut_bar", "oldworld:e_strut_market")), "strut: " + strut);
            List<String> storage = ids(BlueprintCatalog.of("storage"));
            check(storage.equals(List.of("oldworld:e_storage_main")), "storage: " + storage);
            for (BlueprintCatalogPayload.Entry entry : BlueprintCatalog.all()) {
                check(entry.sizeX() > 0 && entry.sizeY() > 0 && entry.sizeZ() > 0, entry.id() + " has no size");
                // Custo em material de construção (por enquanto todas custam 10).
                check(entry.material() == Blueprint.DEFAULT_MATERIAL, entry.id() + " costs " + entry.material());
            }
            // A praça saiu (pedido do usuário): nenhuma planta da categoria "center" e nenhum botão dela.
            check(BlueprintCatalog.all().stream().noneMatch(entry -> entry.id().equals("oldworld:e_center_main_1")),
                    "the plaza should not be in the catalog anymore");

            // 4) A barra de construção com grupos (prints em build/run/clientGameTest/screenshots).
            OpenVillageViewPayload view = new OpenVillageViewPayload(villageId, "Catalogo", 0, y, 0, 32);
            context.setScreen(() -> new IsometricViewScreen(view));
            context.waitTicks(10);
            // Sem grupo aberto: só os dois botões dos grupos.
            check(context.computeOnClient(client -> BuildMenu.buttonCenter(BuildMenu.ROAD) == null),
                    "no group open: the road button should be hidden");
            GameTests.pointBuildButton(context, BuildMenu.GROUP_BUILD, true);
            context.waitFor(client -> BlueprintCatalog.received(villageId), 100);
            context.waitTicks(5);
            context.takeScreenshot("build_bar_build");
            check(context.computeOnClient(client -> BuildMenu.GROUP_BUILD.equals(BuildMenu.openGroup())
                    && BuildMenu.buttonCenter(BuildMenu.ROAD) != null
                    && BuildMenu.buttonCenter("oldworld:e_house") != null
                    && BuildMenu.buttonCenter("oldworld:e_storage_main") != null
                    && BuildMenu.buttonCenter("oldworld:e_strut_market") == null
                    && BuildMenu.buttonCenter("oldworld:e_fac_bread") == null), "build group: roads, houses and warehouse");
            // O grupo aberto expande ENTRE o martelo e o rosto: martelo < rua < armazém < rosto.
            check(context.computeOnClient(client -> BuildMenu.buttonCenter(BuildMenu.GROUP_BUILD)[0]
                    < BuildMenu.buttonCenter(BuildMenu.ROAD)[0]
                    && BuildMenu.buttonCenter("oldworld:e_storage_main")[0] < BuildMenu.buttonCenter(BuildMenu.GROUP_WORK)[0]),
                    "the build group should expand between the hammer and the face");

            // O outro grupo TROCA (um aberto por vez): trabalho, a cadeia do pão e o mercado.
            // A padaria e a fazenda NÃO aparecem soltas: só dentro da cadeia do pão (depois da mina).
            String breadChain = BuildMenu.CHAIN_PREFIX + "bread";
            GameTests.pointBuildButton(context, BuildMenu.GROUP_WORK, true);
            context.waitTicks(5);
            context.takeScreenshot("build_bar_work");
            check(context.computeOnClient(client -> BuildMenu.GROUP_WORK.equals(BuildMenu.openGroup())
                    && BuildMenu.buttonCenter(BuildMenu.ROAD) == null
                    && BuildMenu.buttonCenter("oldworld:e_fac_bread") == null
                    && BuildMenu.buttonCenter("oldworld:e_fac_wheat_main") == null
                    && BuildMenu.buttonCenter("oldworld:e_fac_material") != null
                    && BuildMenu.buttonCenter(breadChain) != null
                    && BuildMenu.buttonCenter("oldworld:e_strut_market") != null
                    && BuildMenu.buttonCenter("oldworld:e_strut_bar") != null
                    && BuildMenu.buttonCenter("oldworld:e_fac_material")[0] < BuildMenu.buttonCenter(breadChain)[0]
                    // O bar fica ao lado do mercado (as estruturas em ordem de id: bar, mercado).
                    && BuildMenu.buttonCenter("oldworld:e_strut_bar")[0] < BuildMenu.buttonCenter("oldworld:e_strut_market")[0]),
                    "work group: mine, bread chain (after the mine), bar and market");

            // A cadeia do pão: abre o painel ACIMA da barra, com trigo (fazenda) -> pão (padaria).
            GameTests.pointBuildButton(context, breadChain, true);
            check(context.computeOnClient(client -> "bread".equals(BuildMenu.openChain())
                    && BuildMenu.buttonCenter("oldworld:e_fac_wheat_main") != null
                    && BuildMenu.buttonCenter("oldworld:e_fac_bread") != null
                    && BuildMenu.buttonCenter("oldworld:e_fac_wheat_main")[0] < BuildMenu.buttonCenter("oldworld:e_fac_bread")[0]
                    && BuildMenu.buttonCenter("oldworld:e_fac_bread")[1] < BuildMenu.buttonCenter(breadChain)[1]),
                    "the bread chain panel should show wheat -> bread above the bar");
            GameTests.pointBuildButton(context, "oldworld:e_fac_bread", false);
            context.takeScreenshot("build_bar_bread_chain");


            // A padaria pode: clicar começa a posicionar, e clicar nela de novo desiste.
            GameTests.pointBuildButton(context, "oldworld:e_fac_bread", true);
            check(context.computeOnClient(client -> "oldworld:e_fac_bread".equals(PlacementMode.blueprintId())),
                    "clicking the bakery should start placing it");
            // Posicionando: o painel do canto inferior direito mostra as informações (tipo, vagas, custo).
            context.waitFor(client -> PlacementInfoPanel.info("oldworld:e_fac_bread") != null, 100);
            String bakery = context.computeOnClient(client -> {
                var info = PlacementInfoPanel.info("oldworld:e_fac_bread");
                return info.category() + " workers " + info.workers() + " " + info.profession() + " cost " + info.material();
            });
            System.out.println("[oldworld-test] bakery info: " + bakery);
            check(bakery.equals("work workers 1 baker cost 10"), "bakery info: " + bakery);
            context.getInput().setCursorPos(2, 2);
            context.waitTicks(3);
            check(context.computeOnClient(client -> PlacementInfoPanel.area() != null), "the info panel should be drawn");
            context.takeScreenshot("build_info_bakery");
            // Modo rua: o painel mostra o texto da rua.
            GameTests.pointBuildButton(context, BuildMenu.GROUP_BUILD, true);
            GameTests.pointBuildButton(context, BuildMenu.ROAD, true);
            context.getInput().setCursorPos(2, 2);
            context.waitTicks(3);
            check(context.computeOnClient(client -> RoadMode.active() && PlacementInfoPanel.area() != null),
                    "the info panel should show the road");
            context.takeScreenshot("build_info_road");
            GameTests.pointBuildButton(context, BuildMenu.ROAD, true);
            GameTests.pointBuildButton(context, BuildMenu.GROUP_WORK, true);
            GameTests.pointBuildButton(context, breadChain, true); // trocar de grupo fechou a cadeia: abre de novo
            GameTests.pointBuildButton(context, "oldworld:e_fac_bread", true); // trocar de grupo desistiu: começa de novo
            GameTests.pointBuildButton(context, "oldworld:e_fac_bread", true);
            check(context.computeOnClient(client -> !PlacementMode.active()), "clicking it again should stop placing");

            // Clicar de novo no mesmo grupo fecha; e o ESC também fecha (sem sair da visão).
            GameTests.pointBuildButton(context, BuildMenu.GROUP_WORK, true);
            check(context.computeOnClient(client -> BuildMenu.openGroup() == null), "same group should close");
            GameTests.pointBuildButton(context, BuildMenu.GROUP_BUILD, true);
            context.getInput().pressKey(InputConstants.KEY_ESCAPE);
            context.waitTicks(2);
            check(context.computeOnClient(client -> BuildMenu.openGroup() == null
                    && client.gui.screen() instanceof IsometricViewScreen), "ESC should close only the build group");
            context.setScreen(() -> null);
        }
    }

    // Uma planta de mentira, só para testar a conferência do nome.
    private static Blueprint fake(String id, BuildingCategory category) {
        return new Blueprint(id, id, 1, 0, category, Map.of(), null, null, null, false, Blueprint.DEFAULT_MATERIAL);
    }

    private static List<String> ids(List<BlueprintCatalogPayload.Entry> entries) {
        return entries.stream().map(BlueprintCatalogPayload.Entry::id).toList();
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
