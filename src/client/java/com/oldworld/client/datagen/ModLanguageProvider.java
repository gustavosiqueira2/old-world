package com.oldworld.client.datagen;

import com.oldworld.registry.ModBlocks;
import com.oldworld.registry.ModCreativeTabs;
import com.oldworld.registry.ModItems;
import com.oldworld.registry.ModEntities;
import net.fabricmc.fabric.api.datagen.v1.FabricPackOutput;
import net.fabricmc.fabric.api.datagen.v1.provider.FabricLanguageProvider;
import net.minecraft.core.HolderLookup;

import java.util.concurrent.CompletableFuture;

// Gera os arquivos de tradução. Cada idioma é uma classe pequena aqui dentro.
// Regra do projeto: toda tradução nova entra nos DOIS idiomas.
public final class ModLanguageProvider {
    private ModLanguageProvider() {
    }

    // en_us.json (inglês, o idioma padrão do jogo)
    public static class English extends FabricLanguageProvider {
        public English(FabricPackOutput output, CompletableFuture<HolderLookup.Provider> registries) {
            super(output, "en_us", registries);
        }

        @Override
        public void generateTranslations(HolderLookup.Provider registries, TranslationBuilder translations) {
            translations.addCreativeModeTab(ModCreativeTabs.MAIN_TAB_KEY, "Old World");
            translations.add(ModItems.COPPER_COIN, "Copper Coin");
            translations.add(ModItems.SILVER_COIN, "Silver Coin");
            translations.add(ModItems.GOLD_COIN, "Gold Coin");
            translations.add(ModBlocks.VILLAGE_MARKER, "Village Marker");
            translations.add(ModBlocks.BREAD_OVEN, "Bread Oven");
            translations.add(ModBlocks.FRONT_MARKER, "Front Marker");

            // %s é trocado pelo valor que o código passa (o nome da vila, as coordenadas).
            translations.add("message.oldworld.village_founded", "The village of %s has been founded!");
            translations.add("message.oldworld.village_info", "Village of %s, at %s");
            translations.add("message.oldworld.village_unknown", "This marker has no village registered. Break it and place it again to found one.");
            translations.add("command.oldworld.village.list.empty", "There are no villages in this world.");
            translations.add("command.oldworld.village.list.header", "Villages (%s):");
            translations.add("command.oldworld.village.list.entry", "#%s %s - %s at %s, %s, %s (radius %s, workforce %s)");
            translations.add("command.oldworld.village.debug.on", "Village debug ON: showing village borders.");
            translations.add("command.oldworld.village.debug.off", "Village debug OFF.");
            translations.add("screen.oldworld.village_view.hint", "ESC: back  |  WASD: move  |  Q/E: rotate  |  Mouse wheel: zoom");
            translations.add("screen.oldworld.village_view.inventory", "Village inventory");
            translations.add("screen.oldworld.village_view.loading", "Loading...");
            translations.add("screen.oldworld.village_view.inventory_empty", "The village chests are empty.");
            translations.add("screen.oldworld.village_view.inventory_more", "+%s more kinds of items");
            translations.add("screen.oldworld.village_view.item_tooltip", "%s (%s)");
            translations.add("screen.oldworld.village_view.tasks", "Tasks (%s)");
            translations.add("screen.oldworld.village_view.tasks_button", "Tasks");
            translations.add("screen.oldworld.village_view.tasks_empty", "No tasks.");
            translations.add("screen.oldworld.village_view.tasks_more", "+%s more tasks");
            translations.add("screen.oldworld.village_view.worker", "Workforce %s - %s");
            translations.add("screen.oldworld.village_view.no_worker", "Waiting for free workforce");
            translations.add("screen.oldworld.village_view.task_blocked", "Paused: missing materials");
            translations.add("screen.oldworld.village_view.task_queued", "Waiting for all materials to start");
            translations.add("screen.oldworld.village_view.priority_tooltip", "Priority %s (click: +1, right-click: -1)");
            // H5.1 necessidades
            translations.add("screen.oldworld.village_view.needs", "Needs");
            translations.add("screen.oldworld.village_view.needs_button", "Needs");
            translations.add("screen.oldworld.village_view.need_supply", "Stock: %s (%s)");
            translations.add("need.oldworld.food", "Food");
            translations.add("need_status.oldworld.ok", "OK");
            translations.add("need_status.oldworld.low", "Low");
            translations.add("need_status.oldworld.missing", "Missing");
            translations.add("need_days.oldworld.many", "enough for %s days");
            translations.add("need_days.oldworld.one", "enough for 1 day");
            translations.add("need_days.oldworld.less", "less than 1 day");
            translations.add("need_days.oldworld.none", "nobody to feed");
            translations.add("message.oldworld.village_hungry", "%s: %s of %s workforce had nothing to eat today.");
            translations.add("command.oldworld.village.info.need", "  %s: %s (stock %s, %s)");
            translations.add("tag.item.oldworld.village_food", "Village Food");
            translations.add("task.oldworld.build", "Building: %s");
            translations.add("screen.oldworld.village_view.phase_clearing", "clearing the ground");
            translations.add("screen.oldworld.village_view.phase_building", "building");
            translations.add("screen.oldworld.village_view.phase_working", "working");
            translations.add("screen.oldworld.village_view.phase_full", "chests full");
            translations.add("screen.oldworld.village_view.phase_stock_full", "stock full");
            translations.add("screen.oldworld.village_view.phase_no_input", "missing ingredients");
            translations.add("task.oldworld.work", "%s (%s)");
            translations.add("profession.oldworld.baker", "Baker");
            translations.add("profession.oldworld.farmer", "Farmer");
            translations.add("profession.oldworld.miner", "Miner");
            translations.add("screen.oldworld.village_view.missing", "Missing: %sx %s");
            translations.add("screen.oldworld.village_view.missing_more", "%s (+%s)");
            // Atalho de teclado
            translations.add("key.category.oldworld.main", "Old World");
            translations.add("key.oldworld.open_village_view", "Open village view");
            translations.add("message.oldworld.not_in_village", "You are not inside any village");
            // Estoque da vila (H3.3)
            translations.add(ModItems.CHEST_MARKER, "Chest Marker (test)");
            // NPC e conversa
            translations.add(ModEntities.NPC, "NPC");
            translations.add(ModItems.NPC_SPAWN_EGG, "NPC Spawn Egg");
            translations.add("screen.oldworld.dialogue", "Conversation");
            translations.add("screen.oldworld.dialogue.page", "%s/%s");
            translations.add("screen.oldworld.dialogue.next", "Enter or click: continue");
            translations.add("screen.oldworld.dialogue.end", "Click, ESC or X: leave");
            translations.add("dialogue.oldworld.test.1", "Hello, traveler! It is not every day we see a new face around here.");
            translations.add("dialogue.oldworld.test.2", "The village is still small, but the workers say there will be a new bakery soon.");
            translations.add("dialogue.oldworld.test.3", "Come back later. I will have more to tell you.");
            translations.add("message.oldworld.chest_marked", "This chest now belongs to %s. Its contents count as the village stock.");
            translations.add("message.oldworld.chest_unmarked", "This chest no longer belongs to %s.");
            translations.add("message.oldworld.chest_outside_village", "This chest is not inside any village.");
            translations.add("command.oldworld.village.info.header", "#%s %s - workforce %s, %s chests.");
            translations.add("command.oldworld.village.info.buildings", "Buildings:");
            translations.add("command.oldworld.village.info.building", "  %s at %s, %s, %s");
            translations.add("command.oldworld.village.info.chests", "In the chests:");
            translations.add("command.oldworld.village.info.item", "  %sx %s");
            translations.add("command.oldworld.village.info.empty", "  (the chests are empty)");
            translations.add("command.oldworld.village.info.resource", "  = %s: %s");
            translations.add("command.oldworld.village.info.not_in_village", "You are not inside a village. Use /village info <id>.");
            translations.add("command.oldworld.village.info.not_found", "There is no village #%s.");
            translations.add("resource.oldworld.wood", "Wood");
            translations.add("resource.oldworld.stone", "Stone");
            translations.add("resource.oldworld.food", "Food");
            translations.add("resource.oldworld.material", "Material");
            translations.add("screen.oldworld.build_menu.cost", "Costs %s building material");
            translations.add("command.oldworld.material", "%s now has %s building material.");
            translations.add("command.oldworld.instantbuild.on", "Instant building ON: every construction is finished as soon as it starts.");
            translations.add("command.oldworld.instantbuild.off", "Instant building OFF: builders build again.");
            translations.add("message.oldworld.construction_instant", "The %s of %s is finished (instant building).");
            // Plantas (H4.1)
            // A casa é um GRUPO de 6 variações (uma sorteada a cada construção): todas se chamam "House".
            translations.add("blueprint.oldworld.e_house", "House");
            for (int i = 1; i <= 6; i++) {
                translations.add("blueprint.oldworld.e_house_" + i, "House");
            }
            translations.add("blueprint.oldworld.e_fac_bread", "Bakery");
            translations.add("blueprint.oldworld.e_strut_market", "Market");
            translations.add("blueprint.oldworld.e_strut_bar", "Bar");
            translations.add("blueprint.oldworld.e_fac_material", "Material Mine");
            translations.add("blueprint.oldworld.e_fac_wheat_main", "Wheat Farm");
            translations.add("blueprint.oldworld.e_fac_wheat_field", "Wheat Field");
            translations.add("screen.oldworld.placement.problem.no_link", "The farm is gone");
            translations.add("screen.oldworld.placement.problem.fields_full", "The farm already has all its fields");
            translations.add("screen.oldworld.placement.problem.not_connected", "Must touch the farm or one of its fields");
            translations.add("command.oldworld.blueprints.empty", "No blueprints loaded.");
            translations.add("command.oldworld.blueprints.header", "Blueprints (%s):");
            translations.add("command.oldworld.blueprints.entry", "  %s (%s) - level %s - cost: %s - %s");
            translations.add("command.oldworld.blueprints.front", "front: %s %s %s");
            translations.add("command.oldworld.blueprints.no_front", "no front");
            translations.add("command.oldworld.blueprints.free", "free");
            translations.add("command.oldworld.blueprints.bad_name",
                    "  ! %s: the name should be (culture)_(function)_(name), with function house, fac, strut or storage");
            translations.add("command.oldworld.blueprints.mismatch",
                    "  ! %s: the name says %s, but the category is %s");
            translations.add("command.oldworld.build.unknown_blueprint", "Unknown blueprint: %s. Use /village blueprints.");
            translations.add("command.oldworld.build.missing_structure", "Structure file not found: %s");
            translations.add("command.oldworld.build.done", "Built %s at %s, %s, %s (size %sx%sx%s).");
            translations.add("command.oldworld.build.failed", "Could not place structure %s (is it empty?).");
            // Obras (H4.2)
            translations.add("command.oldworld.construct.not_in_village", "That position is not inside any village.");
            translations.add("command.oldworld.construct.started", "%s started building a %s at %s, %s, %s.");
            translations.add("command.oldworld.build.registered", "Registered as a building of %s.");
            translations.add("message.oldworld.village_plans_build", "%s decided to build: %s (at %s, %s, %s).");
            translations.add("message.oldworld.village_plans_upgrade", "%s decided to upgrade: %s -> %s.");
            // H5.5: por que a vila escolheu a obra.
            translations.add("reason.oldworld.label", "Reason: %s");
            translations.add("reason.oldworld.need_missing", "%s missing");
            translations.add("reason.oldworld.need_low", "%s low");
            translations.add("reason.oldworld.work", "New workplace");
            translations.add("reason.oldworld.upgrade", "Upgrade");
            translations.add("reason.oldworld.decoration", "Decoration");
            translations.add("reason.oldworld.growth", "Room to grow");
            // Painel de informações da construção clicada (visão isométrica).
            translations.add("building_category.oldworld.house", "House");
            translations.add("building_category.oldworld.work", "Workplace");
            translations.add("building_category.oldworld.strut", "Structure");
            translations.add("screen.oldworld.preview.workers", "Workers: %s · %s");
            translations.add("screen.oldworld.preview.cost", "Cost: %s");
            translations.add("screen.oldworld.preview.road", "Road");
            translations.add("screen.oldworld.preview.road.info", "A straight dirt path that connects the buildings. New buildings line up with it. Hold and drag to make a road; double-click a building to surround it.");
            translations.add("building_category.oldworld.storage", "Storage");
            translations.add("blueprint.oldworld.e_storage_main", "Warehouse");
            translations.add("building_category.oldworld.center", "Village center");
            translations.add("blueprint.oldworld.e_center_main", "Village Center");
            translations.add("key.oldworld.open_settings", "Open mod settings");
            translations.add("screen.oldworld.settings.title", "Old World settings");
            translations.add("screen.oldworld.settings.loading", "Loading...");
            translations.add("screen.oldworld.settings.with_context", "%s (%s)");
            translations.add("settings.oldworld.debug", "Debug mode");
            translations.add("settings.oldworld.debug.info", "Shows the villages (center, radius and name) in the world, only for you. Turns off when you leave the game.\nCommand: /village debug true|false");
            translations.add("settings.oldworld.instant_build", "Instant construction");
            translations.add("settings.oldworld.instant_build.info", "Every construction is finished as soon as it starts (once paid), with no builder. For all villages in this world.\nCommand: /village instantbuild true|false");
            translations.add("settings.oldworld.auto_build", "Village builds on its own");
            translations.add("settings.oldworld.auto_build.info", "The village you are in chooses what to build by itself (houses, workplaces). Off: only what you order.\nCommand: /village autobuild true|false");
            translations.add("settings.oldworld.auto_build.unavailable", "Stand inside a village to change this");
            translations.add("settings.oldworld.clouds_in_city_view", "Clouds on city view");
            translations.add("settings.oldworld.clouds_in_city_view.info", "Shows the clouds in the village view from above (V). Off: the clouds disappear there so they don't cover the village. Only for you, saved in config/oldworld-client.properties.");
            translations.add("screen.oldworld.build_menu.house", "Houses");
            translations.add("screen.oldworld.build_menu.work", "Work");
            translations.add("screen.oldworld.build_menu.strut", "Structures");
            translations.add("screen.oldworld.build_menu.group.build", "Build: roads, houses and warehouse");
            translations.add("screen.oldworld.build_menu.group.work", "Work, production chains and structures");
            translations.add("screen.oldworld.build_menu.empty", "No blueprints.");
            translations.add("screen.oldworld.build_menu.chain.bread", "Bread chain: wheat -> bread");
            translations.add("screen.oldworld.build_menu.more", "+%s");
            translations.add("screen.oldworld.placement.ok", "Click to build here");
            translations.add("screen.oldworld.placement.waiting", "...");
            translations.add("screen.oldworld.placement.hint", "Left click: confirm (hold and drag: several)  |  Right click or ESC: cancel");
            translations.add("screen.oldworld.placement.problem.outside", "Outside the village radius");
            translations.add("screen.oldworld.placement.problem.occupied", "Too close to another building");
            translations.add("screen.oldworld.placement.problem.water", "On water");
            translations.add("screen.oldworld.placement.problem.uneven", "Ground too uneven");
            translations.add("screen.oldworld.placement.problem.too_deep", "Too deep (it would pass the bottom of the world)");
            translations.add("screen.oldworld.placement.problem.unloaded", "Too far away (terrain not loaded)");
            translations.add("screen.oldworld.placement.problem.invalid", "This blueprint cannot be placed");
            translations.add("message.oldworld.placement.accepted", "Construction added: %s");
            translations.add("message.oldworld.placement.accepted_many", "%s constructions added: %s");
            translations.add("screen.oldworld.road.button", "Roads");
            translations.add("screen.oldworld.road.hint", "Hold left and drag: straight road  |  Right click or ESC: exit");
            translations.add("screen.oldworld.road.start", "Hold and drag to make a road");
            translations.add("screen.oldworld.road.length", "Release: road of %s blocks");
            translations.add("screen.oldworld.road.problem.outside", "Outside the village radius");
            translations.add("screen.oldworld.road.problem.occupied", "Over a building or construction");
            translations.add("screen.oldworld.road.problem.unloaded", "Too far away (terrain not loaded)");
            translations.add("screen.oldworld.road.problem.no_type", "No road type (data/*/road)");
            translations.add("message.oldworld.road.placed", "Road built: %s blocks");
            translations.add("screen.oldworld.road.surround", "Double-click to surround buildings");
            translations.add("message.oldworld.road.surrounded", "%s roads built around");
            translations.add("message.oldworld.road.surround_failed", "No room for a road around it");
            translations.add("screen.oldworld.road.size", "Road stretch: %s x %s blocks");
            translations.add("screen.oldworld.road.delete", "Delete road");
            translations.add("message.oldworld.road.deleted", "Road deleted: %s blocks");
            translations.add("screen.oldworld.placement.area", "Release to build %s");
            translations.add("screen.oldworld.placement.area_skipped", "Release to build %s (%s do not fit)");
            translations.add("reason.oldworld.player", "Requested by the player");
            translations.add("screen.oldworld.building.cancel", "Cancel construction");
            translations.add("message.oldworld.construction_cancelled", "Construction cancelled: %s");
            translations.add("message.oldworld.restyled", "%s: style %s of %s");
            translations.add("message.oldworld.cannot_restyle", "Can't change the style of this building now");
            translations.add("screen.oldworld.building.restyle", "Change style");
            translations.add("message.oldworld.cannot_cancel", "%s has already started and cannot be cancelled");
            translations.add("building_category.oldworld.decoration", "Decoration");
            translations.add("screen.oldworld.building.kind", "%s · Level %s");
            translations.add("screen.oldworld.building.state_site", "Under construction");
            translations.add("screen.oldworld.building.state_done", "Finished");
            translations.add("screen.oldworld.building.priority", "Priority: %s");
            translations.add("screen.oldworld.building.phase_clearing", "Clearing the ground");
            translations.add("screen.oldworld.building.phase_building", "Building");
            translations.add("screen.oldworld.building.builder", "Workforce %s (%s)");
            translations.add("screen.oldworld.building.no_builder", "No workforce building right now");
            translations.add("screen.oldworld.building.profession", "Job: %s");
            translations.add("screen.oldworld.building.recipe", "Recipe: %s → %s");
            translations.add("screen.oldworld.building.recipe_free", "Makes: %s");
            translations.add("screen.oldworld.building.cycle", "%s h of work per cycle");
            translations.add("screen.oldworld.building.next_cycle", "Next cycle");
            translations.add("screen.oldworld.building.workers", "Workforce: %s/%s");
            translations.add("screen.oldworld.building.no_workers", "No workforce here right now");
            translations.add("screen.oldworld.building.workforce_given", "Gives +%s workforce to the village");
            translations.add("screen.oldworld.building.workforce_planned", "Will give +%s workforce to the village");
            translations.add("screen.oldworld.preview.workforce", "Workforce: +%s");
            translations.add("screen.oldworld.building.upgrade", "Next level: %s");
            translations.add("screen.oldworld.building.status", "Status: %s");
            // H5.6: saldo de comida.
            translations.add("screen.oldworld.village_view.need_balance_room", "%s per day: room for %s more workforce");
            translations.add("screen.oldworld.village_view.need_balance_full", "%s per day: no room for more workforce");
            translations.add("screen.oldworld.village_view.need_balance_short", "%s per day: not enough food");
            translations.add("command.oldworld.autobuild.on", "%s now chooses and starts its constructions on its own.");
            translations.add("command.oldworld.autobuild.off", "%s no longer starts constructions on its own (queued ones continue).");
            translations.add("command.oldworld.plan.disabled", "Automatic building is off in this village (/village autobuild true).");
            translations.add("command.oldworld.plan.busy", "A construction is waiting for materials; the village plans the next one when it starts.");
            translations.add("command.oldworld.plan.unloaded", "The village center is not loaded.");
            translations.add("command.oldworld.plan.nothing", "The village needs nothing right now (enough beds and nothing to upgrade).");
            translations.add("command.oldworld.plan.no_space", "The village wants to build, but found no free, flat and dry spot.");
            translations.add("command.oldworld.upgrade.no_building", "There is no village building here. Stand inside one (or give its position).");
            translations.add("command.oldworld.upgrade.max_level", "%s is already at the highest level.");
            translations.add("command.oldworld.upgrade.already_queued", "%s is already being upgraded.");
            translations.add("command.oldworld.upgrade.started", "%s will upgrade: %s -> %s.");
            translations.add("message.oldworld.construction_finished", "The %s of %s is finished!");
        }
    }

    // pt_br.json (português do Brasil)
    public static class Portuguese extends FabricLanguageProvider {
        public Portuguese(FabricPackOutput output, CompletableFuture<HolderLookup.Provider> registries) {
            super(output, "pt_br", registries);
        }

        @Override
        public void generateTranslations(HolderLookup.Provider registries, TranslationBuilder translations) {
            translations.addCreativeModeTab(ModCreativeTabs.MAIN_TAB_KEY, "Mod de Vilas");
            translations.add(ModItems.COPPER_COIN, "Moeda de Cobre");
            translations.add(ModItems.SILVER_COIN, "Moeda de Prata");
            translations.add(ModItems.GOLD_COIN, "Moeda de Ouro");
            translations.add(ModBlocks.VILLAGE_MARKER, "Marco da Vila");
            translations.add(ModBlocks.BREAD_OVEN, "Forno de Pão");
            translations.add(ModBlocks.FRONT_MARKER, "Marcador de Frente");

            translations.add("message.oldworld.village_founded", "A vila de %s foi fundada!");
            translations.add("message.oldworld.village_info", "Vila de %s, em %s");
            translations.add("message.oldworld.village_unknown", "Este marco não tem uma vila registrada. Quebre e coloque de novo para fundar uma.");
            translations.add("command.oldworld.village.list.empty", "Não há vilas neste mundo.");
            translations.add("command.oldworld.village.list.header", "Vilas (%s):");
            translations.add("command.oldworld.village.list.entry", "#%s %s - %s em %s, %s, %s (raio %s, workforce %s)");
            translations.add("command.oldworld.village.debug.on", "Debug de vilas LIGADO: mostrando os limites das vilas.");
            translations.add("command.oldworld.village.debug.off", "Debug de vilas DESLIGADO.");
            translations.add("screen.oldworld.village_view.hint", "ESC: voltar  |  WASD: mover  |  Q/E: girar  |  Roda do mouse: zoom");
            translations.add("screen.oldworld.village_view.inventory", "Inventário da vila");
            translations.add("screen.oldworld.village_view.loading", "Carregando...");
            translations.add("screen.oldworld.village_view.inventory_empty", "Os baús da vila estão vazios.");
            translations.add("screen.oldworld.village_view.inventory_more", "+%s tipos de item");
            translations.add("screen.oldworld.village_view.item_tooltip", "%s (%s)");
            translations.add("screen.oldworld.village_view.tasks", "Tarefas (%s)");
            translations.add("screen.oldworld.village_view.tasks_button", "Tarefas");
            translations.add("screen.oldworld.village_view.tasks_empty", "Nenhuma tarefa.");
            translations.add("screen.oldworld.village_view.tasks_more", "+%s tarefas a mais");
            translations.add("screen.oldworld.village_view.worker", "Workforce %s - %s");
            translations.add("screen.oldworld.village_view.no_worker", "Esperando workforce livre");
            translations.add("screen.oldworld.village_view.task_blocked", "Parada: falta material");
            translations.add("screen.oldworld.village_view.task_queued", "Aguardando todo o material para começar");
            translations.add("screen.oldworld.village_view.priority_tooltip", "Prioridade %s (clique: +1, botão direito: -1)");
            // H5.1 necessidades
            translations.add("screen.oldworld.village_view.needs", "Necessidades");
            translations.add("screen.oldworld.village_view.needs_button", "Necessidades");
            translations.add("screen.oldworld.village_view.need_supply", "Estoque: %s (%s)");
            translations.add("need.oldworld.food", "Comida");
            translations.add("need_status.oldworld.ok", "Ok");
            translations.add("need_status.oldworld.low", "Baixa");
            translations.add("need_status.oldworld.missing", "Faltando");
            translations.add("need_days.oldworld.many", "para %s dias");
            translations.add("need_days.oldworld.one", "para 1 dia");
            translations.add("need_days.oldworld.less", "menos de 1 dia");
            translations.add("need_days.oldworld.none", "ninguém para alimentar");
            translations.add("message.oldworld.village_hungry", "%s: %s de %s de workforce ficaram sem comer hoje.");
            translations.add("command.oldworld.village.info.need", "  %s: %s (estoque %s, %s)");
            translations.add("tag.item.oldworld.village_food", "Comida da Vila");
            translations.add("task.oldworld.build", "Construindo: %s");
            translations.add("screen.oldworld.village_view.phase_clearing", "limpando o terreno");
            translations.add("screen.oldworld.village_view.phase_building", "construindo");
            translations.add("screen.oldworld.village_view.phase_working", "trabalhando");
            translations.add("screen.oldworld.village_view.phase_full", "baús cheios");
            translations.add("screen.oldworld.village_view.phase_stock_full", "estoque cheio");
            translations.add("screen.oldworld.village_view.phase_no_input", "faltando insumos");
            translations.add("task.oldworld.work", "%s (%s)");
            translations.add("profession.oldworld.baker", "Padeiro");
            translations.add("profession.oldworld.farmer", "Fazendeiro");
            translations.add("profession.oldworld.miner", "Minerador");
            translations.add("screen.oldworld.village_view.missing", "Faltam: %sx %s");
            translations.add("screen.oldworld.village_view.missing_more", "%s (+%s)");
            translations.add("key.category.oldworld.main", "Mod de Vilas");
            translations.add("key.oldworld.open_village_view", "Abrir painel da vila");
            translations.add("message.oldworld.not_in_village", "Você não está dentro de nenhuma vila");
            translations.add(ModItems.CHEST_MARKER, "Marcador de Baú (teste)");
            // NPC e conversa
            translations.add(ModEntities.NPC, "NPC");
            translations.add(ModItems.NPC_SPAWN_EGG, "Ovo Gerador de NPC");
            translations.add("screen.oldworld.dialogue", "Conversa");
            translations.add("screen.oldworld.dialogue.page", "%s/%s");
            translations.add("screen.oldworld.dialogue.next", "Enter ou clique: continuar");
            translations.add("screen.oldworld.dialogue.end", "Clique, ESC ou X: sair");
            translations.add("dialogue.oldworld.test.1", "Olá, viajante! Não é todo dia que vemos um rosto novo por aqui.");
            translations.add("dialogue.oldworld.test.2", "A vila ainda é pequena, mas os trabalhadores dizem que logo teremos uma padaria nova.");
            translations.add("dialogue.oldworld.test.3", "Volte mais tarde. Vou ter mais coisas para contar.");
            translations.add("message.oldworld.chest_marked", "Este baú agora é de %s. O que estiver nele conta como estoque da vila.");
            translations.add("message.oldworld.chest_unmarked", "Este baú não é mais de %s.");
            translations.add("message.oldworld.chest_outside_village", "Este baú não está dentro de nenhuma vila.");
            translations.add("command.oldworld.village.info.header", "#%s %s - workforce %s, %s baús.");
            translations.add("command.oldworld.village.info.buildings", "Prédios:");
            translations.add("command.oldworld.village.info.building", "  %s em %s, %s, %s");
            translations.add("command.oldworld.village.info.chests", "Nos baús:");
            translations.add("command.oldworld.village.info.item", "  %sx %s");
            translations.add("command.oldworld.village.info.empty", "  (os baús estão vazios)");
            translations.add("command.oldworld.village.info.resource", "  = %s: %s");
            translations.add("command.oldworld.village.info.not_in_village", "Você não está dentro de uma vila. Use /village info <id>.");
            translations.add("command.oldworld.village.info.not_found", "Não existe a vila #%s.");
            translations.add("resource.oldworld.wood", "Madeira");
            translations.add("resource.oldworld.stone", "Pedra");
            translations.add("resource.oldworld.food", "Comida");
            translations.add("resource.oldworld.material", "Material");
            translations.add("screen.oldworld.build_menu.cost", "Custa %s de material de construção");
            translations.add("command.oldworld.material", "%s agora tem %s de material de construção.");
            translations.add("command.oldworld.instantbuild.on", "Construção instantânea LIGADA: toda obra fica pronta assim que começa.");
            translations.add("command.oldworld.instantbuild.off", "Construção instantânea DESLIGADA: os construtores voltam a construir.");
            translations.add("message.oldworld.construction_instant", "A obra %s de %s ficou pronta (construção instantânea).");
            translations.add("blueprint.oldworld.e_house", "Casa");
            for (int i = 1; i <= 6; i++) {
                translations.add("blueprint.oldworld.e_house_" + i, "Casa");
            }
            translations.add("blueprint.oldworld.e_fac_bread", "Padaria");
            translations.add("blueprint.oldworld.e_strut_market", "Mercado");
            translations.add("blueprint.oldworld.e_strut_bar", "Bar");
            translations.add("blueprint.oldworld.e_fac_material", "Mina de Material");
            translations.add("blueprint.oldworld.e_fac_wheat_main", "Fazenda de Trigo");
            translations.add("blueprint.oldworld.e_fac_wheat_field", "Campo de Trigo");
            translations.add("screen.oldworld.placement.problem.no_link", "A fazenda não existe mais");
            translations.add("screen.oldworld.placement.problem.fields_full", "A fazenda já tem todos os campos");
            translations.add("screen.oldworld.placement.problem.not_connected", "Precisa encostar na fazenda ou num campo dela");
            translations.add("command.oldworld.blueprints.empty", "Nenhuma planta carregada.");
            translations.add("command.oldworld.blueprints.header", "Plantas (%s):");
            translations.add("command.oldworld.blueprints.entry", "  %s (%s) - nível %s - custo: %s - %s");
            translations.add("command.oldworld.blueprints.front", "frente: %s %s %s");
            translations.add("command.oldworld.blueprints.no_front", "sem frente");
            translations.add("command.oldworld.blueprints.free", "grátis");
            translations.add("command.oldworld.blueprints.bad_name",
                    "  ! %s: o nome deveria ser (cultura)_(função)_(nome), com a função house, fac, strut ou storage");
            translations.add("command.oldworld.blueprints.mismatch",
                    "  ! %s: o nome diz %s, mas a categoria é %s");
            translations.add("command.oldworld.build.unknown_blueprint", "Planta desconhecida: %s. Use /village blueprints.");
            translations.add("command.oldworld.build.missing_structure", "Arquivo de estrutura não encontrado: %s");
            translations.add("command.oldworld.build.done", "%s construída em %s, %s, %s (tamanho %sx%sx%s).");
            translations.add("command.oldworld.build.failed", "Não foi possível colocar a estrutura %s (ela está vazia?).");
            translations.add("command.oldworld.construct.not_in_village", "Essa posição não está dentro de nenhuma vila.");
            translations.add("command.oldworld.construct.started", "%s começou a construir: %s, em %s, %s, %s.");
            translations.add("command.oldworld.build.registered", "Registrado como prédio de %s.");
            translations.add("message.oldworld.village_plans_build", "%s decidiu construir: %s (em %s, %s, %s).");
            translations.add("message.oldworld.village_plans_upgrade", "%s decidiu melhorar: %s -> %s.");
            // H5.5: por que a vila escolheu a obra.
            translations.add("reason.oldworld.label", "Motivo: %s");
            translations.add("reason.oldworld.need_missing", "%s faltando");
            translations.add("reason.oldworld.need_low", "%s baixa");
            translations.add("reason.oldworld.work", "Novo local de trabalho");
            translations.add("reason.oldworld.upgrade", "Melhoria");
            translations.add("reason.oldworld.decoration", "Enfeite");
            translations.add("reason.oldworld.growth", "Comida sobrando para crescer");
            // Painel de informações da construção clicada (visão isométrica).
            translations.add("building_category.oldworld.house", "Casa");
            translations.add("building_category.oldworld.work", "Local de trabalho");
            translations.add("building_category.oldworld.strut", "Estrutura");
            translations.add("screen.oldworld.preview.workers", "Vagas: %s · %s");
            translations.add("screen.oldworld.preview.cost", "Custo: %s");
            translations.add("screen.oldworld.preview.road", "Rua");
            translations.add("screen.oldworld.preview.road.info", "Um caminho de terra reto que liga as construções. As construções novas se alinham com ela. Segure e arraste para fazer uma rua; duplo clique numa construção para cercá-la.");
            translations.add("building_category.oldworld.storage", "Armazém");
            translations.add("blueprint.oldworld.e_storage_main", "Armazém");
            translations.add("building_category.oldworld.center", "Centro da vila");
            translations.add("blueprint.oldworld.e_center_main", "Centro da Vila");
            translations.add("key.oldworld.open_settings", "Abrir configurações do mod");
            translations.add("screen.oldworld.settings.title", "Configurações do Mod de Vilas");
            translations.add("screen.oldworld.settings.loading", "Carregando...");
            translations.add("screen.oldworld.settings.with_context", "%s (%s)");
            translations.add("settings.oldworld.debug", "Modo debug");
            translations.add("settings.oldworld.debug.info", "Mostra as vilas (centro, raio e nome) no mundo, só para você. Desliga ao sair do jogo.\nComando: /village debug true|false");
            translations.add("settings.oldworld.instant_build", "Construção instantânea");
            translations.add("settings.oldworld.instant_build.info", "Toda obra fica pronta assim que começa (depois de paga), sem construtor. Vale para todas as vilas deste mundo.\nComando: /village instantbuild true|false");
            translations.add("settings.oldworld.auto_build", "Vila constrói sozinha");
            translations.add("settings.oldworld.auto_build.info", "A vila onde você está escolhe sozinha o que construir (casas, locais de trabalho). Desligado: só o que você pedir.\nComando: /village autobuild true|false");
            translations.add("settings.oldworld.auto_build.unavailable", "Fique dentro de uma vila para mudar");
            translations.add("settings.oldworld.clouds_in_city_view", "Nuvens na visão da vila");
            translations.add("settings.oldworld.clouds_in_city_view.info", "Mostra as nuvens na visão de cima da vila (V). Desligado: as nuvens somem lá para não tapar a vila. Só para você, salvo em config/oldworld-client.properties.");
            translations.add("screen.oldworld.build_menu.house", "Casas");
            translations.add("screen.oldworld.build_menu.work", "Trabalho");
            translations.add("screen.oldworld.build_menu.strut", "Estruturas");
            translations.add("screen.oldworld.build_menu.group.build", "Construir: ruas, casas e armazém");
            translations.add("screen.oldworld.build_menu.group.work", "Trabalho, cadeias de produção e estruturas");
            translations.add("screen.oldworld.build_menu.empty", "Nenhuma planta.");
            translations.add("screen.oldworld.build_menu.chain.bread", "Cadeia do pão: trigo -> pão");
            translations.add("screen.oldworld.build_menu.more", "+%s");
            translations.add("screen.oldworld.placement.ok", "Clique para construir aqui");
            translations.add("screen.oldworld.placement.waiting", "...");
            translations.add("screen.oldworld.placement.hint", "Clique esquerdo: confirmar (segure e arraste: várias)  |  Clique direito ou ESC: cancelar");
            translations.add("screen.oldworld.placement.problem.outside", "Fora do raio da vila");
            translations.add("screen.oldworld.placement.problem.occupied", "Perto demais de outra construção");
            translations.add("screen.oldworld.placement.problem.water", "Na água");
            translations.add("screen.oldworld.placement.problem.uneven", "Chão desnivelado demais");
            translations.add("screen.oldworld.placement.problem.too_deep", "Fundo demais (passaria do fundo do mundo)");
            translations.add("screen.oldworld.placement.problem.unloaded", "Longe demais (terreno não carregado)");
            translations.add("screen.oldworld.placement.problem.invalid", "Esta planta não pode ser colocada");
            translations.add("message.oldworld.placement.accepted", "Obra adicionada: %s");
            translations.add("message.oldworld.placement.accepted_many", "%s obras adicionadas: %s");
            translations.add("screen.oldworld.road.button", "Ruas");
            translations.add("screen.oldworld.road.hint", "Segure o esquerdo e arraste: rua reta  |  Clique direito ou ESC: sair");
            translations.add("screen.oldworld.road.start", "Segure e arraste para fazer uma rua");
            translations.add("screen.oldworld.road.length", "Solte: rua de %s blocos");
            translations.add("screen.oldworld.road.problem.outside", "Fora do raio da vila");
            translations.add("screen.oldworld.road.problem.occupied", "Em cima de uma construção");
            translations.add("screen.oldworld.road.problem.unloaded", "Longe demais (terreno não carregado)");
            translations.add("screen.oldworld.road.problem.no_type", "Nenhum tipo de rua (data/*/road)");
            translations.add("message.oldworld.road.placed", "Rua feita: %s blocos");
            translations.add("screen.oldworld.road.surround", "Duplo clique para cercar construções");
            translations.add("message.oldworld.road.surrounded", "%s ruas feitas em volta");
            translations.add("message.oldworld.road.surround_failed", "Não cabe rua em volta");
            translations.add("screen.oldworld.road.size", "Trecho de rua: %s x %s blocos");
            translations.add("screen.oldworld.road.delete", "Apagar rua");
            translations.add("message.oldworld.road.deleted", "Rua apagada: %s blocos");
            translations.add("screen.oldworld.placement.area", "Solte para construir %s");
            translations.add("screen.oldworld.placement.area_skipped", "Solte para construir %s (%s não cabem)");
            translations.add("reason.oldworld.player", "Pedida pelo jogador");
            translations.add("screen.oldworld.building.cancel", "Cancelar obra");
            translations.add("message.oldworld.construction_cancelled", "Obra cancelada: %s");
            translations.add("message.oldworld.restyled", "%s: estilo %s de %s");
            translations.add("message.oldworld.cannot_restyle", "Não dá para mudar o estilo desta construção agora");
            translations.add("screen.oldworld.building.restyle", "Mudar estilo");
            translations.add("message.oldworld.cannot_cancel", "%s já começou e não pode ser cancelada");
            translations.add("building_category.oldworld.decoration", "Enfeite");
            translations.add("screen.oldworld.building.kind", "%s · Nível %s");
            translations.add("screen.oldworld.building.state_site", "Em construção");
            translations.add("screen.oldworld.building.state_done", "Pronto");
            translations.add("screen.oldworld.building.priority", "Prioridade: %s");
            translations.add("screen.oldworld.building.phase_clearing", "Limpando o terreno");
            translations.add("screen.oldworld.building.phase_building", "Construindo");
            translations.add("screen.oldworld.building.builder", "Workforce %s (%s)");
            translations.add("screen.oldworld.building.no_builder", "Nenhum workforce construindo agora");
            translations.add("screen.oldworld.building.profession", "Profissão: %s");
            translations.add("screen.oldworld.building.recipe", "Receita: %s → %s");
            translations.add("screen.oldworld.building.recipe_free", "Produz: %s");
            translations.add("screen.oldworld.building.cycle", "%s h de trabalho por ciclo");
            translations.add("screen.oldworld.building.next_cycle", "Próximo ciclo");
            translations.add("screen.oldworld.building.workers", "Workforce: %s/%s");
            translations.add("screen.oldworld.building.no_workers", "Nenhum workforce aqui agora");
            translations.add("screen.oldworld.building.workforce_given", "Dá +%s de workforce à vila");
            translations.add("screen.oldworld.building.workforce_planned", "Vai dar +%s de workforce à vila");
            translations.add("screen.oldworld.preview.workforce", "Workforce: +%s");
            translations.add("screen.oldworld.building.upgrade", "Próximo nível: %s");
            translations.add("screen.oldworld.building.status", "Situação: %s");
            // H5.6: saldo de comida.
            translations.add("screen.oldworld.village_view.need_balance_room", "%s por dia: cabem mais %s de workforce");
            translations.add("screen.oldworld.village_view.need_balance_full", "%s por dia: não cabe mais workforce");
            translations.add("screen.oldworld.village_view.need_balance_short", "%s por dia: falta comida");
            translations.add("command.oldworld.autobuild.on", "%s agora escolhe e começa as obras sozinha.");
            translations.add("command.oldworld.autobuild.off", "%s não começa mais obras sozinha (as da fila continuam).");
            translations.add("command.oldworld.plan.disabled", "A construção automática está desligada nesta vila (/village autobuild true).");
            translations.add("command.oldworld.plan.busy", "Uma obra está esperando material; a vila planeja a próxima quando ela começar.");
            translations.add("command.oldworld.plan.unloaded", "O centro da vila não está carregado.");
            translations.add("command.oldworld.plan.nothing", "A vila não precisa de nada agora (camas suficientes e nada para melhorar).");
            translations.add("command.oldworld.plan.no_space", "A vila quer construir, mas não achou um terreno livre, plano e seco.");
            translations.add("command.oldworld.upgrade.no_building", "Não há prédio da vila aqui. Fique dentro de um (ou informe a posição).");
            translations.add("command.oldworld.upgrade.max_level", "%s já está no nível máximo.");
            translations.add("command.oldworld.upgrade.already_queued", "%s já está sendo melhorado.");
            translations.add("command.oldworld.upgrade.started", "%s vai melhorar: %s -> %s.");
            translations.add("message.oldworld.construction_finished", "A obra %s de %s ficou pronta!");
        }
    }
}
