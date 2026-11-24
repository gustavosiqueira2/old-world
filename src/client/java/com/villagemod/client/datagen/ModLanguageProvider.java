package com.villagemod.client.datagen;

import com.villagemod.registry.ModBlocks;
import com.villagemod.registry.ModCreativeTabs;
import com.villagemod.registry.ModEntities;
import com.villagemod.registry.ModItems;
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
            translations.addCreativeModeTab(ModCreativeTabs.MAIN_TAB_KEY, "Village Mod");
            translations.add(ModItems.COPPER_COIN, "Copper Coin");
            translations.add(ModItems.SILVER_COIN, "Silver Coin");
            translations.add(ModItems.GOLD_COIN, "Gold Coin");
            translations.add(ModBlocks.VILLAGE_MARKER, "Village Marker");
            translations.add(ModBlocks.BREAD_OVEN, "Bread Oven");
            translations.add(ModBlocks.FRONT_MARKER, "Front Marker");
            translations.add(ModEntities.SETTLER, "Settler");
            translations.add(ModItems.SETTLER_SPAWN_EGG, "Settler Spawn Egg");
            translations.add(ModItems.BED_ASSIGNER, "Bed Assigner (test)");
            translations.add("message.villagemod.bed_selected", "Bed selected. Now click on a settler.");
            translations.add("message.villagemod.bed_none_selected", "No bed selected. Sneak and click on a bed first.");
            translations.add("message.villagemod.bed_assigned", "%s now sleeps in this bed.");

            // Conversa do morador (H2.3). As quantidades precisam bater com SettlerDialogue.Topic.
            translations.add("message.villagemod.settler_says", "%s: \"%s\"");
            translations.add("dialogue.villagemod.work.1", "The fields won't plant themselves.");
            translations.add("dialogue.villagemod.work.2", "My hands are sore, but the work is honest.");
            translations.add("dialogue.villagemod.work.3", "We need more wood before the cold nights.");
            translations.add("dialogue.villagemod.work.4", "One day this place will have a proper workshop.");
            translations.add("dialogue.villagemod.work.5", "I could use a better tool, if you have one to spare.");
            translations.add("dialogue.villagemod.life.1", "Have you eaten today? Nobody leaves here hungry.");
            translations.add("dialogue.villagemod.life.2", "My grandmother used to tell stories under this same sky.");
            translations.add("dialogue.villagemod.life.3", "It's quiet today. I like quiet.");
            translations.add("dialogue.villagemod.life.4", "They say there are strange creatures out at night.");
            translations.add("dialogue.villagemod.life.5", "A stranger! Welcome, traveler.");
            translations.add("dialogue.villagemod.weather.clear.1", "What a beautiful day.");
            translations.add("dialogue.villagemod.weather.clear.2", "With this sun, the harvest will be good.");
            translations.add("dialogue.villagemod.weather.clear.3", "Not a single cloud. Good for drying clothes.");
            translations.add("dialogue.villagemod.weather.rain.1", "This rain is good for the crops.");
            translations.add("dialogue.villagemod.weather.rain.2", "Ugh, I'm soaked to the bone.");
            translations.add("dialogue.villagemod.weather.rain.3", "Better stay under a roof until this passes.");
            translations.add("dialogue.villagemod.weather.rain.4", "I hope the river doesn't flood again.");
            // %s é trocado pelo valor que o código passa (o nome da vila, as coordenadas).
            translations.add("message.villagemod.village_founded", "The village of %s has been founded!");
            translations.add("message.villagemod.village_info", "Village of %s, at %s");
            translations.add("message.villagemod.village_abandoned", "The village of %s has been abandoned");
            translations.add("message.villagemod.village_unknown", "This marker has no village registered. Break it and place it again to found one.");
            translations.add("command.villagemod.village.list.empty", "There are no villages in this world.");
            translations.add("command.villagemod.village.list.header", "Villages (%s):");
            translations.add("command.villagemod.village.list.entry", "#%s %s - %s at %s, %s, %s (radius %s, %s settlers)");
            translations.add("message.villagemod.settler_died", "%s, a settler of %s, has died.");
            translations.add("command.villagemod.village.debug.on", "Village debug ON: showing village borders.");
            translations.add("command.villagemod.village.debug.off", "Village debug OFF.");
            translations.add("screen.villagemod.village_view.hint", "ESC: back  |  Hold arrows or A/D: rotate  |  Mouse wheel: zoom");
            translations.add("screen.villagemod.village_view.inventory", "Village inventory");
            translations.add("screen.villagemod.village_view.loading", "Loading...");
            translations.add("screen.villagemod.village_view.inventory_empty", "The village chests are empty.");
            translations.add("screen.villagemod.village_view.inventory_more", "+%s more kinds of items");
            translations.add("screen.villagemod.village_view.item_tooltip", "%s (%s)");
            translations.add("screen.villagemod.village_view.tasks", "Tasks (%s)");
            translations.add("screen.villagemod.village_view.tasks_button", "Tasks");
            translations.add("screen.villagemod.village_view.tasks_empty", "No tasks.");
            translations.add("screen.villagemod.village_view.tasks_more", "+%s more tasks");
            translations.add("screen.villagemod.village_view.worker", "%s - %s");
            translations.add("screen.villagemod.village_view.no_worker", "Waiting for a free worker");
            translations.add("screen.villagemod.village_view.task_blocked", "Paused: missing materials");
            translations.add("screen.villagemod.village_view.task_queued", "Waiting for all materials to start");
            translations.add("screen.villagemod.village_view.priority_tooltip", "Priority %s (click: +1, right-click: -1)");
            translations.add("screen.villagemod.village_view.residents", "Residents (%s)");
            translations.add("screen.villagemod.village_view.residents_button", "Residents");
            // H5.1 necessidades
            translations.add("screen.villagemod.village_view.needs", "Needs");
            translations.add("screen.villagemod.village_view.needs_button", "Needs");
            translations.add("screen.villagemod.village_view.need_supply", "Stock: %s (%s)");
            translations.add("screen.villagemod.village_view.hungry", "Hungry");
            translations.add("need.villagemod.food", "Food");
            translations.add("need_status.villagemod.ok", "OK");
            translations.add("need_status.villagemod.low", "Low");
            translations.add("need_status.villagemod.missing", "Missing");
            translations.add("need_days.villagemod.many", "enough for %s days");
            translations.add("need_days.villagemod.one", "enough for 1 day");
            translations.add("need_days.villagemod.less", "less than 1 day");
            translations.add("need_days.villagemod.none", "nobody to feed");
            translations.add("message.villagemod.village_hungry", "%s: %s of %s residents had nothing to eat today.");
            translations.add("command.villagemod.village.info.need", "  %s: %s (stock %s, %s)");
            translations.add("tag.item.villagemod.village_food", "Village Food");
            translations.add("screen.villagemod.village_view.residents_empty", "No residents.");
            translations.add("screen.villagemod.village_view.residents_more", "+%s more");
            translations.add("screen.villagemod.village_view.resident_away", "(far away)");
            translations.add("screen.villagemod.village_view.activity.idle", "Idle");
            translations.add("screen.villagemod.village_view.activity.sleeping", "Sleeping");
            translations.add("screen.villagemod.village_view.activity.gathering", "At the evening gathering");
            translations.add("screen.villagemod.village_view.activity.child", "Child (does not work)");
            translations.add("screen.villagemod.village_view.activity.away", "Out of range");
            translations.add("task.villagemod.build", "Building: %s");
            translations.add("screen.villagemod.village_view.phase_clearing", "clearing the ground");
            translations.add("screen.villagemod.village_view.phase_building", "building");
            translations.add("screen.villagemod.village_view.phase_fetching", "fetching materials");
            translations.add("screen.villagemod.village_view.phase_waiting", "missing materials");
            translations.add("screen.villagemod.village_view.phase_working", "working");
            translations.add("screen.villagemod.village_view.phase_walking", "going to the workstation");
            translations.add("screen.villagemod.village_view.phase_full", "chests full");
            translations.add("screen.villagemod.village_view.phase_no_input", "missing ingredients");
            translations.add("task.villagemod.work", "%s (%s)");
            translations.add("profession.villagemod.baker", "Baker");
            translations.add("profession.villagemod.farmer", "Farmer");
            translations.add("screen.villagemod.village_view.missing", "Missing: %sx %s");
            translations.add("screen.villagemod.village_view.missing_more", "%s (+%s)");
            translations.add("screen.villagemod.village_view.materials_closed", "[+] Materials (%s)");
            translations.add("screen.villagemod.village_view.materials_open", "[-] Materials (%s)");
            translations.add("screen.villagemod.village_view.materials_more", "+%s more items");
            // Atalho de teclado
            translations.add("key.category.villagemod.main", "Village Mod");
            translations.add("key.villagemod.open_village_view", "Open village view");
            translations.add("message.villagemod.not_in_village", "You are not inside any village");
            // Estoque da vila (H3.3)
            translations.add(ModItems.CHEST_MARKER, "Chest Marker (test)");
            translations.add("message.villagemod.chest_marked", "This chest now belongs to %s. Its contents count as the village stock.");
            translations.add("message.villagemod.chest_unmarked", "This chest no longer belongs to %s.");
            translations.add("message.villagemod.chest_outside_village", "This chest is not inside any village.");
            translations.add("command.villagemod.village.info.header", "#%s %s - %s settlers, %s chests.");
            translations.add("command.villagemod.village.info.buildings", "Buildings:");
            translations.add("command.villagemod.village.info.building", "  %s at %s, %s, %s");
            translations.add("command.villagemod.village.info.chests", "In the chests:");
            translations.add("command.villagemod.village.info.item", "  %sx %s");
            translations.add("command.villagemod.village.info.empty", "  (the chests are empty)");
            translations.add("command.villagemod.village.info.resource", "  = %s: %s");
            translations.add("command.villagemod.village.info.not_in_village", "You are not inside a village. Use /village info <id>.");
            translations.add("command.villagemod.village.info.not_found", "There is no village #%s.");
            translations.add("resource.villagemod.wood", "Wood");
            translations.add("resource.villagemod.stone", "Stone");
            translations.add("resource.villagemod.food", "Food");
            // Plantas (H4.1)
            translations.add("blueprint.villagemod.small_house", "Small House");
            translations.add("blueprint.villagemod.test_house_1", "Test House (level 1)");
            translations.add("blueprint.villagemod.test_house_2", "Test House (level 2)");
            translations.add("blueprint.villagemod.e_fac_bread", "Bakery");
            translations.add("blueprint.villagemod.e_fac_wheat", "Wheat Field");
            translations.add("blueprint.villagemod.e_center_main_1", "Plaza");
            translations.add("command.villagemod.blueprints.empty", "No blueprints loaded.");
            translations.add("command.villagemod.blueprints.header", "Blueprints (%s):");
            translations.add("command.villagemod.blueprints.entry", "  %s (%s) - level %s - cost: %s - %s");
            translations.add("command.villagemod.blueprints.front", "front: %s %s %s");
            translations.add("command.villagemod.blueprints.no_front", "no front");
            translations.add("command.villagemod.blueprints.free", "free");
            translations.add("command.villagemod.build.unknown_blueprint", "Unknown blueprint: %s. Use /village blueprints.");
            translations.add("command.villagemod.build.missing_structure", "Structure file not found: %s");
            translations.add("command.villagemod.build.done", "Built %s at %s, %s, %s (size %sx%sx%s).");
            translations.add("command.villagemod.build.failed", "Could not place structure %s (is it empty?).");
            // Obras (H4.2)
            translations.add("command.villagemod.construct.not_in_village", "That position is not inside any village.");
            translations.add("command.villagemod.construct.started", "%s started building a %s at %s, %s, %s.");
            translations.add("command.villagemod.build.registered", "Registered as a building of %s.");
            translations.add("message.villagemod.village_plans_build", "%s decided to build: %s (at %s, %s, %s).");
            translations.add("message.villagemod.village_plans_upgrade", "%s decided to upgrade: %s -> %s.");
            // H5.5: por que a vila escolheu a obra.
            translations.add("reason.villagemod.label", "Reason: %s");
            translations.add("reason.villagemod.beds", "Not enough beds");
            translations.add("reason.villagemod.need_missing", "%s missing");
            translations.add("reason.villagemod.need_low", "%s low");
            translations.add("reason.villagemod.work", "New workplace");
            translations.add("reason.villagemod.upgrade", "Upgrade");
            translations.add("reason.villagemod.decoration", "Decoration");
            translations.add("reason.villagemod.center", "Village center");
            translations.add("reason.villagemod.growth", "Room to grow");
            // Painel de informações da construção clicada (visão isométrica).
            translations.add("building_category.villagemod.house", "House");
            translations.add("building_category.villagemod.work", "Workplace");
            translations.add("building_category.villagemod.decoration", "Decoration");
            translations.add("screen.villagemod.building.kind", "%s · Level %s");
            translations.add("screen.villagemod.building.state_site", "Under construction");
            translations.add("screen.villagemod.building.state_done", "Finished");
            translations.add("screen.villagemod.building.priority", "Priority: %s");
            translations.add("screen.villagemod.building.phase_clearing", "Clearing the ground");
            translations.add("screen.villagemod.building.phase_building", "Building");
            translations.add("screen.villagemod.building.builder", "Builder (%s):");
            translations.add("screen.villagemod.building.no_builder", "No builder right now");
            translations.add("screen.villagemod.building.materials", "Materials left (have/need):");
            translations.add("screen.villagemod.building.profession", "Job: %s");
            translations.add("screen.villagemod.building.recipe", "Recipe: %s → %s");
            translations.add("screen.villagemod.building.recipe_free", "Makes: %s");
            translations.add("screen.villagemod.building.cycle", "%s h of work per cycle");
            translations.add("screen.villagemod.building.next_cycle", "Next cycle");
            translations.add("screen.villagemod.building.workers", "Workers: %s/%s");
            translations.add("screen.villagemod.building.no_workers", "Nobody working right now");
            translations.add("screen.villagemod.building.beds", "Beds: %s/%s taken");
            translations.add("screen.villagemod.building.upgrade", "Next level: %s");
            translations.add("screen.villagemod.building.status", "Status: %s");
            // H5.6: saldo de comida, chegada e partida de moradores.
            translations.add("screen.villagemod.village_view.need_balance_room", "%s per day: room for %s more");
            translations.add("screen.villagemod.village_view.need_balance_full", "%s per day: no room for more");
            translations.add("screen.villagemod.village_view.need_balance_short", "%s per day: not enough food");
            translations.add("message.villagemod.settler_arrived", "%s has moved to %s.");
            translations.add("message.villagemod.settler_left_hungry", "%s left %s after %s days without food.");
            translations.add("message.villagemod.someone", "A resident");
            translations.add("command.villagemod.autobuild.on", "%s now chooses and starts its constructions on its own.");
            translations.add("command.villagemod.autobuild.off", "%s no longer starts constructions on its own (queued ones continue).");
            translations.add("command.villagemod.plan.disabled", "Automatic building is off in this village (/village autobuild true).");
            translations.add("command.villagemod.plan.busy", "A construction is waiting for materials; the village plans the next one when it starts.");
            translations.add("command.villagemod.plan.unloaded", "The village center is not loaded.");
            translations.add("command.villagemod.plan.nothing", "The village needs nothing right now (enough beds and nothing to upgrade).");
            translations.add("command.villagemod.plan.no_space", "The village wants to build, but found no free, flat and dry spot.");
            translations.add("command.villagemod.upgrade.no_building", "There is no village building here. Stand inside one (or give its position).");
            translations.add("command.villagemod.upgrade.max_level", "%s is already at the highest level.");
            translations.add("command.villagemod.upgrade.already_queued", "%s is already being upgraded.");
            translations.add("command.villagemod.upgrade.started", "%s will upgrade: %s -> %s.");
            translations.add("message.villagemod.construction_finished", "The %s of %s is finished! Built by %s.");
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
            translations.add(ModEntities.SETTLER, "Morador");
            translations.add(ModItems.SETTLER_SPAWN_EGG, "Ovo Gerador de Morador");
            translations.add(ModItems.BED_ASSIGNER, "Marcador de Cama (teste)");
            translations.add("message.villagemod.bed_selected", "Cama marcada. Agora clique num morador.");
            translations.add("message.villagemod.bed_none_selected", "Nenhuma cama marcada. Agache e clique numa cama primeiro.");
            translations.add("message.villagemod.bed_assigned", "%s agora dorme nesta cama.");

            translations.add("message.villagemod.settler_says", "%s: \"%s\"");
            translations.add("dialogue.villagemod.work.1", "A roça não se planta sozinha.");
            translations.add("dialogue.villagemod.work.2", "Minhas mãos doem, mas o trabalho é honesto.");
            translations.add("dialogue.villagemod.work.3", "Precisamos de mais lenha antes das noites frias.");
            translations.add("dialogue.villagemod.work.4", "Um dia este lugar vai ter uma oficina de verdade.");
            translations.add("dialogue.villagemod.work.5", "Uma ferramenta melhor viria bem, se você tiver uma sobrando.");
            translations.add("dialogue.villagemod.life.1", "Já comeu hoje? Aqui ninguém sai com fome.");
            translations.add("dialogue.villagemod.life.2", "Minha avó contava histórias debaixo deste mesmo céu.");
            translations.add("dialogue.villagemod.life.3", "Hoje está calmo. Eu gosto de calma.");
            translations.add("dialogue.villagemod.life.4", "Dizem que aparecem criaturas estranhas à noite.");
            translations.add("dialogue.villagemod.life.5", "Um forasteiro! Seja bem-vindo, viajante.");
            translations.add("dialogue.villagemod.weather.clear.1", "Que dia bonito.");
            translations.add("dialogue.villagemod.weather.clear.2", "Com esse sol, a colheita vai ser boa.");
            translations.add("dialogue.villagemod.weather.clear.3", "Nem uma nuvem. Bom para secar roupa.");
            translations.add("dialogue.villagemod.weather.rain.1", "Essa chuva é boa para a plantação.");
            translations.add("dialogue.villagemod.weather.rain.2", "Ai, estou encharcado até os ossos.");
            translations.add("dialogue.villagemod.weather.rain.3", "Melhor ficar debaixo de um teto até passar.");
            translations.add("dialogue.villagemod.weather.rain.4", "Tomara que o rio não transborde de novo.");
            translations.add("message.villagemod.village_founded", "A vila de %s foi fundada!");
            translations.add("message.villagemod.village_info", "Vila de %s, em %s");
            translations.add("message.villagemod.village_abandoned", "A vila de %s foi abandonada");
            translations.add("message.villagemod.village_unknown", "Este marco não tem uma vila registrada. Quebre e coloque de novo para fundar uma.");
            translations.add("command.villagemod.village.list.empty", "Não há vilas neste mundo.");
            translations.add("command.villagemod.village.list.header", "Vilas (%s):");
            translations.add("command.villagemod.village.list.entry", "#%s %s - %s em %s, %s, %s (raio %s, %s moradores)");
            translations.add("message.villagemod.settler_died", "%s, morador de %s, morreu.");
            translations.add("command.villagemod.village.debug.on", "Debug de vilas LIGADO: mostrando os limites das vilas.");
            translations.add("command.villagemod.village.debug.off", "Debug de vilas DESLIGADO.");
            translations.add("screen.villagemod.village_view.hint", "ESC: voltar  |  Segure as setas ou A/D: girar  |  Roda do mouse: zoom");
            translations.add("screen.villagemod.village_view.inventory", "Inventário da vila");
            translations.add("screen.villagemod.village_view.loading", "Carregando...");
            translations.add("screen.villagemod.village_view.inventory_empty", "Os baús da vila estão vazios.");
            translations.add("screen.villagemod.village_view.inventory_more", "+%s tipos de item");
            translations.add("screen.villagemod.village_view.item_tooltip", "%s (%s)");
            translations.add("screen.villagemod.village_view.tasks", "Tarefas (%s)");
            translations.add("screen.villagemod.village_view.tasks_button", "Tarefas");
            translations.add("screen.villagemod.village_view.tasks_empty", "Nenhuma tarefa.");
            translations.add("screen.villagemod.village_view.tasks_more", "+%s tarefas a mais");
            translations.add("screen.villagemod.village_view.worker", "%s - %s");
            translations.add("screen.villagemod.village_view.no_worker", "Esperando um morador livre");
            translations.add("screen.villagemod.village_view.task_blocked", "Parada: falta material");
            translations.add("screen.villagemod.village_view.task_queued", "Aguardando todo o material para começar");
            translations.add("screen.villagemod.village_view.priority_tooltip", "Prioridade %s (clique: +1, botão direito: -1)");
            translations.add("screen.villagemod.village_view.residents", "Moradores (%s)");
            translations.add("screen.villagemod.village_view.residents_button", "Moradores");
            // H5.1 necessidades
            translations.add("screen.villagemod.village_view.needs", "Necessidades");
            translations.add("screen.villagemod.village_view.needs_button", "Necessidades");
            translations.add("screen.villagemod.village_view.need_supply", "Estoque: %s (%s)");
            translations.add("screen.villagemod.village_view.hungry", "Com fome");
            translations.add("need.villagemod.food", "Comida");
            translations.add("need_status.villagemod.ok", "Ok");
            translations.add("need_status.villagemod.low", "Baixa");
            translations.add("need_status.villagemod.missing", "Faltando");
            translations.add("need_days.villagemod.many", "para %s dias");
            translations.add("need_days.villagemod.one", "para 1 dia");
            translations.add("need_days.villagemod.less", "menos de 1 dia");
            translations.add("need_days.villagemod.none", "ninguém para alimentar");
            translations.add("message.villagemod.village_hungry", "%s: %s de %s moradores ficaram sem comer hoje.");
            translations.add("command.villagemod.village.info.need", "  %s: %s (estoque %s, %s)");
            translations.add("tag.item.villagemod.village_food", "Comida da Vila");
            translations.add("screen.villagemod.village_view.residents_empty", "Nenhum morador.");
            translations.add("screen.villagemod.village_view.residents_more", "+%s a mais");
            translations.add("screen.villagemod.village_view.resident_away", "(longe)");
            translations.add("screen.villagemod.village_view.activity.idle", "Livre");
            translations.add("screen.villagemod.village_view.activity.sleeping", "Dormindo");
            translations.add("screen.villagemod.village_view.activity.gathering", "Na reunião do fim do dia");
            translations.add("screen.villagemod.village_view.activity.child", "Criança (não trabalha)");
            translations.add("screen.villagemod.village_view.activity.away", "Fora de alcance");
            translations.add("task.villagemod.build", "Construindo: %s");
            translations.add("screen.villagemod.village_view.phase_clearing", "limpando o terreno");
            translations.add("screen.villagemod.village_view.phase_building", "construindo");
            translations.add("screen.villagemod.village_view.phase_fetching", "buscando material");
            translations.add("screen.villagemod.village_view.phase_waiting", "faltando material");
            translations.add("screen.villagemod.village_view.phase_working", "trabalhando");
            translations.add("screen.villagemod.village_view.phase_walking", "indo para o posto");
            translations.add("screen.villagemod.village_view.phase_full", "baús cheios");
            translations.add("screen.villagemod.village_view.phase_no_input", "faltando insumos");
            translations.add("task.villagemod.work", "%s (%s)");
            translations.add("profession.villagemod.baker", "Padeiro");
            translations.add("profession.villagemod.farmer", "Fazendeiro");
            translations.add("screen.villagemod.village_view.missing", "Faltam: %sx %s");
            translations.add("screen.villagemod.village_view.missing_more", "%s (+%s)");
            translations.add("screen.villagemod.village_view.materials_closed", "[+] Materiais (%s)");
            translations.add("screen.villagemod.village_view.materials_open", "[-] Materiais (%s)");
            translations.add("screen.villagemod.village_view.materials_more", "+%s itens a mais");
            translations.add("key.category.villagemod.main", "Mod de Vilas");
            translations.add("key.villagemod.open_village_view", "Abrir painel da vila");
            translations.add("message.villagemod.not_in_village", "Você não está dentro de nenhuma vila");
            translations.add(ModItems.CHEST_MARKER, "Marcador de Baú (teste)");
            translations.add("message.villagemod.chest_marked", "Este baú agora é de %s. O que estiver nele conta como estoque da vila.");
            translations.add("message.villagemod.chest_unmarked", "Este baú não é mais de %s.");
            translations.add("message.villagemod.chest_outside_village", "Este baú não está dentro de nenhuma vila.");
            translations.add("command.villagemod.village.info.header", "#%s %s - %s moradores, %s baús.");
            translations.add("command.villagemod.village.info.buildings", "Prédios:");
            translations.add("command.villagemod.village.info.building", "  %s em %s, %s, %s");
            translations.add("command.villagemod.village.info.chests", "Nos baús:");
            translations.add("command.villagemod.village.info.item", "  %sx %s");
            translations.add("command.villagemod.village.info.empty", "  (os baús estão vazios)");
            translations.add("command.villagemod.village.info.resource", "  = %s: %s");
            translations.add("command.villagemod.village.info.not_in_village", "Você não está dentro de uma vila. Use /village info <id>.");
            translations.add("command.villagemod.village.info.not_found", "Não existe a vila #%s.");
            translations.add("resource.villagemod.wood", "Madeira");
            translations.add("resource.villagemod.stone", "Pedra");
            translations.add("resource.villagemod.food", "Comida");
            translations.add("blueprint.villagemod.small_house", "Casa Pequena");
            translations.add("blueprint.villagemod.test_house_1", "Casa de Teste (nível 1)");
            translations.add("blueprint.villagemod.test_house_2", "Casa de Teste (nível 2)");
            translations.add("blueprint.villagemod.e_fac_bread", "Padaria");
            translations.add("blueprint.villagemod.e_fac_wheat", "Campo de Trigo");
            translations.add("blueprint.villagemod.e_center_main_1", "Praça");
            translations.add("command.villagemod.blueprints.empty", "Nenhuma planta carregada.");
            translations.add("command.villagemod.blueprints.header", "Plantas (%s):");
            translations.add("command.villagemod.blueprints.entry", "  %s (%s) - nível %s - custo: %s - %s");
            translations.add("command.villagemod.blueprints.front", "frente: %s %s %s");
            translations.add("command.villagemod.blueprints.no_front", "sem frente");
            translations.add("command.villagemod.blueprints.free", "grátis");
            translations.add("command.villagemod.build.unknown_blueprint", "Planta desconhecida: %s. Use /village blueprints.");
            translations.add("command.villagemod.build.missing_structure", "Arquivo de estrutura não encontrado: %s");
            translations.add("command.villagemod.build.done", "%s construída em %s, %s, %s (tamanho %sx%sx%s).");
            translations.add("command.villagemod.build.failed", "Não foi possível colocar a estrutura %s (ela está vazia?).");
            translations.add("command.villagemod.construct.not_in_village", "Essa posição não está dentro de nenhuma vila.");
            translations.add("command.villagemod.construct.started", "%s começou a construir: %s, em %s, %s, %s.");
            translations.add("command.villagemod.build.registered", "Registrado como prédio de %s.");
            translations.add("message.villagemod.village_plans_build", "%s decidiu construir: %s (em %s, %s, %s).");
            translations.add("message.villagemod.village_plans_upgrade", "%s decidiu melhorar: %s -> %s.");
            // H5.5: por que a vila escolheu a obra.
            translations.add("reason.villagemod.label", "Motivo: %s");
            translations.add("reason.villagemod.beds", "Faltam camas");
            translations.add("reason.villagemod.need_missing", "%s faltando");
            translations.add("reason.villagemod.need_low", "%s baixa");
            translations.add("reason.villagemod.work", "Novo local de trabalho");
            translations.add("reason.villagemod.upgrade", "Melhoria");
            translations.add("reason.villagemod.decoration", "Enfeite");
            translations.add("reason.villagemod.center", "Centro da vila");
            translations.add("reason.villagemod.growth", "Comida sobrando para crescer");
            // Painel de informações da construção clicada (visão isométrica).
            translations.add("building_category.villagemod.house", "Casa");
            translations.add("building_category.villagemod.work", "Local de trabalho");
            translations.add("building_category.villagemod.decoration", "Enfeite");
            translations.add("screen.villagemod.building.kind", "%s · Nível %s");
            translations.add("screen.villagemod.building.state_site", "Em construção");
            translations.add("screen.villagemod.building.state_done", "Pronto");
            translations.add("screen.villagemod.building.priority", "Prioridade: %s");
            translations.add("screen.villagemod.building.phase_clearing", "Limpando o terreno");
            translations.add("screen.villagemod.building.phase_building", "Construindo");
            translations.add("screen.villagemod.building.builder", "Construtor (%s):");
            translations.add("screen.villagemod.building.no_builder", "Ninguém construindo agora");
            translations.add("screen.villagemod.building.materials", "Materiais que faltam (tem/precisa):");
            translations.add("screen.villagemod.building.profession", "Profissão: %s");
            translations.add("screen.villagemod.building.recipe", "Receita: %s → %s");
            translations.add("screen.villagemod.building.recipe_free", "Produz: %s");
            translations.add("screen.villagemod.building.cycle", "%s h de trabalho por ciclo");
            translations.add("screen.villagemod.building.next_cycle", "Próximo ciclo");
            translations.add("screen.villagemod.building.workers", "Trabalhadores: %s/%s");
            translations.add("screen.villagemod.building.no_workers", "Ninguém trabalhando agora");
            translations.add("screen.villagemod.building.beds", "Camas: %s/%s ocupadas");
            translations.add("screen.villagemod.building.upgrade", "Próximo nível: %s");
            translations.add("screen.villagemod.building.status", "Situação: %s");
            // H5.6: saldo de comida, chegada e partida de moradores.
            translations.add("screen.villagemod.village_view.need_balance_room", "%s por dia: cabem mais %s");
            translations.add("screen.villagemod.village_view.need_balance_full", "%s por dia: não cabe mais ninguém");
            translations.add("screen.villagemod.village_view.need_balance_short", "%s por dia: falta comida");
            translations.add("message.villagemod.settler_arrived", "%s chegou para morar em %s.");
            translations.add("message.villagemod.settler_left_hungry", "%s foi embora de %s: ficou %s dias sem comer.");
            translations.add("message.villagemod.someone", "Um morador");
            translations.add("command.villagemod.autobuild.on", "%s agora escolhe e começa as obras sozinha.");
            translations.add("command.villagemod.autobuild.off", "%s não começa mais obras sozinha (as da fila continuam).");
            translations.add("command.villagemod.plan.disabled", "A construção automática está desligada nesta vila (/village autobuild true).");
            translations.add("command.villagemod.plan.busy", "Uma obra está esperando material; a vila planeja a próxima quando ela começar.");
            translations.add("command.villagemod.plan.unloaded", "O centro da vila não está carregado.");
            translations.add("command.villagemod.plan.nothing", "A vila não precisa de nada agora (camas suficientes e nada para melhorar).");
            translations.add("command.villagemod.plan.no_space", "A vila quer construir, mas não achou um terreno livre, plano e seco.");
            translations.add("command.villagemod.upgrade.no_building", "Não há prédio da vila aqui. Fique dentro de um (ou informe a posição).");
            translations.add("command.villagemod.upgrade.max_level", "%s já está no nível máximo.");
            translations.add("command.villagemod.upgrade.already_queued", "%s já está sendo melhorado.");
            translations.add("command.villagemod.upgrade.started", "%s vai melhorar: %s -> %s.");
            translations.add("message.villagemod.construction_finished", "A obra %s de %s ficou pronta! Construída por %s.");
        }
    }
}
