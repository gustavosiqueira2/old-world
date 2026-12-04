package com.oldworld.world;

import net.minecraft.network.chat.Component;


import com.oldworld.core.construction.Building;
import com.oldworld.core.construction.Blueprint;
import com.oldworld.core.construction.BlueprintLibrary;
import com.oldworld.core.construction.ConstructionSite;
import com.oldworld.core.construction.Workplace;
import com.oldworld.core.village.DailySchedule;
import com.oldworld.core.village.Village;
import com.oldworld.core.work.TaskType;
import com.oldworld.core.work.WorkScheduler;
import com.oldworld.core.work.WorkTask;
import com.oldworld.network.BuildingReachPayload;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

// O TRABALHO da vila, no servidor. A cada segundo, para cada vila:
//   0) COMEÇA as obras da fila que já têm 100% do material (veja startReadySites);
//   1) monta o QUADRO DE TAREFAS a partir do estado da vila (cada obra e cada local de trabalho);
//   2) pede ao distribuidor (WorkScheduler, no core) quanto do WORKFORCE vai para cada tarefa.
// Não há entidades: o resultado (Village.workforceOf) é lido pela produção (Workplaces.tick) e
// pelas obras (SiteBuilder). Na hora da reunião (fim de tarde e noite) ninguém trabalha.
//
// Para um tipo novo de tarefa: gerar as tarefas dele em tasks() e usar o workforceOf dela.
public final class VillageWork {
    private VillageWork() {
    }

    private static final int INTERVAL = 20; // 1 segundo

    public static void initialize() {
        // O workforce é salvo, mas confere com os prédios ao abrir o mundo e a cada /reload
        // (o "workforce" de uma planta pode ter mudado no JSON).
        ServerLifecycleEvents.SERVER_STARTED.register(VillageWork::recalculateAll);
        ServerLifecycleEvents.END_DATA_PACK_RELOAD.register((server, resources, success) -> recalculateAll(server));
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (server.getTickCount() % INTERVAL == 0) {
                for (Village village : VillageSavedData.get(server).all()) {
                    schedule(server, village);
                    // H5.2: os locais de trabalho produzem (quem está no posto adianta o relógio).
                    // Fica aqui, e não no schedule, porque o schedule também roda quando o jogador
                    // muda uma prioridade, e isso não pode adiantar a produção.
                    ServerLevel level = levelOf(server, village);
                    if (level != null) {
                        Workplaces.tick(level, village, INTERVAL);
                    }
                }
            }
        });
    }

    // O quadro de tarefas da vila agora. Obras que ainda não começaram (esperando 100% do material)
    // e obras travadas (faltou material no meio) ficam de fora, para ninguém ficar parado esperando.
    public static List<WorkTask> tasks(Village village, long gameTime) {
        List<WorkTask> tasks = new ArrayList<>();
        List<ConstructionSite> sites = village.sites();
        for (int i = 0; i < sites.size(); i++) {
            ConstructionSite site = sites.get(i);
            if (site.started() && !site.isBlocked(gameTime)) {
                // 1 trabalhador por obra, por enquanto (dois no mesmo prédio precisariam combinar
                // quem coloca qual bloco; fica para depois).
                tasks.add(new WorkTask(site.taskKey(), TaskType.BUILD, site.priority(), i, 1));
            }
        }
        // H5.2: cada LOCAL DE TRABALHO pronto (padaria...) = 1 tarefa de trabalhar, com "workers" vagas.
        // A ordem continua depois das obras (empate de prioridade: as obras primeiro).
        int order = sites.size();
        for (Building building : village.buildings()) {
            Workplace workplace = Workplaces.of(building).orElse(null);
            if (workplace != null) {
                tasks.add(new WorkTask(building.workKey(), TaskType.WORK, village.workplace(building).priority(),
                        order++, workplace.workers()));
            }
        }
        return tasks;
    }

    // Confere o workforce de todas as vilas com os prédios prontos.
    private static void recalculateAll(MinecraftServer server) {
        VillageSavedData villages = VillageSavedData.get(server);
        villages.all().forEach(villages::recalculateWorkforce);
    }

    // Reparte o WORKFORCE da vila entre as tarefas. Também chamado na hora em que o jogador muda uma
    // prioridade, para o painel já mostrar a nova divisão.
    public static void schedule(MinecraftServer server, Village village) {
        ServerLevel level = levelOf(server, village);
        if (level == null) {
            village.setAssignments(Map.of());
            return;
        }
        startReadySites(level, village);
        if (!isWorkTime(level)) {
            village.setAssignments(Map.of()); // fim de tarde e noite: todo mundo na reunião / dormindo
            return;
        }
        village.setAssignments(WorkScheduler.slotTargets(tasks(village, level.getGameTime()), village.workforce()));
    }

    // As construções que estão com MENOS workforce do que precisam agora (o selo vermelho de "parado"):
    //  - obra já começada e não travada, mas sem ninguém construindo;
    //  - local de trabalho com vaga vazia (ex.: campo com 1 de 2).
    // Lê a divisão que o schedule fez neste segundo (Village.workforceOf). Na hora da reunião e à noite
    // ninguém trabalha DE PROPÓSITO: aí não marca nada, senão a vila inteira ficaria vermelha.
    public static List<BuildingReachPayload.Target> understaffed(MinecraftServer server, Village village) {
        ServerLevel level = levelOf(server, village);
        if (level == null || !isWorkTime(level)) {
            return List.of();
        }
        List<BuildingReachPayload.Target> result = new ArrayList<>();
        long gameTime = level.getGameTime();
        for (ConstructionSite site : village.sites()) {
            if (site.started() && !site.isBlocked(gameTime) && village.workforceOf(site.taskKey()) < 1) {
                result.add(new BuildingReachPayload.Target(site.buildingId(), true));
            }
        }
        for (Building building : village.buildings()) {
            Workplace workplace = Workplaces.of(building).orElse(null);
            if (workplace != null && village.workforceOf(building.workKey()) < workplace.workers()) {
                result.add(new BuildingReachPayload.Target(building.id(), false));
            }
        }
        return result;
    }

    // É hora de trabalhar? (do amanhecer até a reunião no centro)
    public static boolean isWorkTime(ServerLevel level) {
        return !DailySchedule.isGatheringTime(level.getOverworldClockTime());
    }

    // O MATERIAL DE CONSTRUÇÃO. Uma obra só começa quando a vila tem o material dela (Blueprint.material,
    // um número abstrato salvo na vila, sem itens nos baús). Ao começar, a obra PAGA o material na hora;
    // depois os blocos da planta saem de graça.
    //
    // As obras da fila que ainda não começaram são vistas na ordem do quadro (prioridade maior primeiro;
    // com a mesma prioridade, a ordem da fila, onde as do jogador vêm antes). Cada uma começa se o
    // material que sobrou dá; a que não dá fica esperando com "Faltam: N Material" no painel.
    public static void startReadySites(ServerLevel level, Village village) {
        List<ConstructionSite> waiting = new ArrayList<>();
        for (ConstructionSite site : village.sites()) {
            if (!site.started()) {
                waiting.add(site);
            }
        }
        // sort é "estável": com a mesma prioridade, mantém a ordem da fila (a mais antiga antes).
        waiting.sort(Comparator.comparingInt(ConstructionSite::priority).reversed());
        VillageSavedData villages = VillageSavedData.get(level.getServer());
        for (ConstructionSite site : waiting) {
            int cost = materialCost(site);
            if (cost <= village.material()) {
                villages.addMaterial(village, -cost); // paga
                villages.markStarted(site);
                site.setStatus("", Map.of());
            } else {
                site.setStatus("queued", Map.of(ConstructionSite.MISSING_MATERIAL, cost - village.material()));
            }
        }
        // Construção instantânea ligada: toda obra já começada (paga) fica pronta agora.
        if (villages.instantBuild()) {
            for (ConstructionSite site : List.copyOf(village.sites())) {
                if (site.started()) {
                    buildNow(level, villages, village, site);
                }
            }
        }
    }

    // CONSTRUÇÃO INSTANTÂNEA: faz TODOS os passos da obra de uma vez (os mesmos do construtor: limpa o que
    // atrapalha, coloca os blocos, portas e camas com as duas metades) e registra o prédio pronto.
    // Só com a obra carregada (não força carregar o mundo); senão tenta de novo no próximo agendamento.
    public static void buildNow(ServerLevel level, VillageSavedData villages, Village village, ConstructionSite site) {
        BlockPos origin = new BlockPos(site.origin().x(), site.origin().y(), site.origin().z());
        ConstructionPlans.Plan plan = ConstructionPlans.get(level.getServer(), site.blueprintId(), site.rotation()).orElse(null);
        if (plan == null || !level.isLoaded(origin)) {
            return;
        }
        if (!doAllSteps(level, villages, site, plan)) {
            return; // algo impediu (não deveria acontecer): fica para o construtor
        }
        villages.finishConstruction(village, site);
        Component name = BlueprintLibrary.get(site.blueprintId())
                .<Component>map(blueprint -> Component.translatable(blueprint.nameKey()))
                .orElse(Component.literal(site.blueprintId()));
        Component message = Component.translatable("message.oldworld.construction_instant", name, village.name());
        level.players().forEach(player -> player.sendSystemMessage(message));
    }

    // Igual ao buildNow, mas SEM mensagem no chat (a vila inicial, StarterVillage). Devolve false se não deu.
    public static boolean buildQuietly(ServerLevel level, VillageSavedData villages, Village village,
                                       ConstructionSite site) {
        BlockPos origin = new BlockPos(site.origin().x(), site.origin().y(), site.origin().z());
        ConstructionPlans.Plan plan = ConstructionPlans.get(level.getServer(), site.blueprintId(), site.rotation()).orElse(null);
        if (plan == null || !level.isLoaded(origin) || !doAllSteps(level, villages, site, plan)) {
            return false;
        }
        villages.finishConstruction(village, site);
        return true;
    }

    // Faz todos os passos da obra agora. Devolve false se algum não deu (não deveria acontecer).
    private static boolean doAllSteps(ServerLevel level, VillageSavedData villages, ConstructionSite site,
                                      ConstructionPlans.Plan plan) {
        // Limite de segurança: cada passo é feito no máximo uma vez (mais as metades das portas/camas).
        int guard = plan.totalSteps() * 2 + 16;
        ConstructionPlans.Action action = ConstructionPlans.nextAction(level, villages, site, plan);
        while (action != null && guard-- > 0) {
            if (action.clearing()) {
                QuietBlocks.set(level, action.pos(), action.state()); // sem soltar itens (nem a outra metade da cama)
            } else {
                ConstructionPlans.place(level, site, plan, ConstructionPlans.placementGroup(level, site, plan, action));
            }
            action = ConstructionPlans.nextAction(level, villages, site, plan);
        }
        return action == null;
    }

    // O PINCEL: troca o modelo de uma casa PRONTA pelo "next" (outra variação do mesmo grupo), na hora e de graça.
    // Os blocos: os mesmos passos de uma obra instantânea no mesmo lugar e com o mesmo giro (a limpeza tira os
    // blocos do modelo antigo que o novo não tem; os iguais nem são mexidos). A obra é só temporária: não entra
    // na fila e é descartada no fim. Depois, a casa continua a mesma na vila e só muda a planta que ela segue.
    // Só com a casa carregada (não força carregar o mundo). Devolve false se não deu.
    public static boolean restyle(ServerLevel level, VillageSavedData villages, Village village, Building building,
                                  Blueprint next) {
        BlockPos origin = new BlockPos(building.origin().x(), building.origin().y(), building.origin().z());
        ConstructionPlans.Plan plan = ConstructionPlans.get(level.getServer(), next.id(), building.rotation()).orElse(null);
        if (plan == null || !level.isLoaded(origin)) {
            return false;
        }
        // Uma obra "de mentira" (não entra na fila da vila), só para reaproveitar os passos da obra.
        ConstructionSite site = new ConstructionSite(next.id(), building.origin(), 0, WorkTask.DEFAULT_PRIORITY, true,
                "", building.rotation(), null);
        site.setLinkedTo(building.linkedTo());
        if (!doAllSteps(level, villages, site, plan)) {
            return false;
        }
        villages.restyleBuilding(village, building, next.id()); // a MESMA casa, no mesmo lugar da lista
        return true;
    }

    // Quanto material a obra gasta (planta sumida: nada).
    public static int materialCost(ConstructionSite site) {
        return BlueprintLibrary.get(site.blueprintId()).map(Blueprint::material).orElse(0);
    }



    @Nullable
    public static ServerLevel levelOf(MinecraftServer server, Village village) {
        return server.getLevel(ResourceKey.create(Registries.DIMENSION, Identifier.parse(village.dimension())));
    }
}
