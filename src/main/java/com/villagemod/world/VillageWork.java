package com.villagemod.world;

import com.villagemod.content.entity.SettlerEntity;
import com.villagemod.core.construction.Building;
import com.villagemod.core.construction.ConstructionSite;
import com.villagemod.core.construction.Workplace;
import com.villagemod.core.village.DailySchedule;
import com.villagemod.core.village.SettlerKind;
import com.villagemod.core.village.Village;
import com.villagemod.core.work.TaskType;
import com.villagemod.core.work.WorkScheduler;
import com.villagemod.core.work.WorkTask;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.Item;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// O TRABALHO da vila, no servidor. A cada segundo, para cada vila:
//   0) COMEÇA as obras da fila que já têm 100% do material (veja startReadySites);
//   1) monta o QUADRO DE TAREFAS a partir do estado da vila (hoje: cada obra = uma tarefa de construir);
//   2) vê quais moradores estão DISPONÍVEIS (carregados, adultos, acordados, fora da hora da reunião);
//   3) pede ao distribuidor (WorkScheduler, no core) quem vai para cada tarefa.
// Os moradores só LEEM o resultado (Village.taskOf) e executam (ex.: BuildGoal).
//
// Para um tipo novo de tarefa: gerar as tarefas dele em tasks() e criar o goal que executa.
public final class VillageWork {
    private VillageWork() {
    }

    private static final int INTERVAL = 20; // 1 segundo
    private static final int BED_INTERVAL = 100; // as camas são distribuídas a cada 5 segundos

    public static void initialize() {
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
                        // Camas sem dono procuram um morador sem cama (casa nova, morador novo...).
                        if (server.getTickCount() % BED_INTERVAL == 0) {
                            VillageBeds.assign(level, village);
                        }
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

    // Reparte as tarefas da vila entre os moradores disponíveis. Também chamado na hora em que o
    // jogador muda uma prioridade, para o painel já mostrar a nova distribuição.
    public static void schedule(MinecraftServer server, Village village) {
        ServerLevel level = levelOf(server, village);
        if (level == null) {
            village.setAssignments(Map.of());
            return;
        }
        startReadySites(level, village);
        List<UUID> workers = new ArrayList<>();
        for (UUID resident : village.residents()) {
            if (level.getEntity(resident) instanceof SettlerEntity settler && settler.isAlive() && canWork(level, settler)) {
                workers.add(resident);
            }
        }
        // canDo = sempre true: hoje todo adulto pode fazer qualquer tarefa.
        village.setAssignments(WorkScheduler.assign(tasks(village, level.getGameTime()), workers,
                village.assignments(), (worker, task) -> true));
    }

    // A CONTA DO MATERIAL. Uma obra só começa quando a vila tem 100% do que ela ainda precisa.
    //
    //   estoque     = tudo nos baús da vila + o que os construtores estão carregando
    //   reservado   = o que as obras JÁ COMEÇADAS ainda vão gastar (elas têm a vez)
    //   disponível  = estoque - reservado
    //
    // Cada obra da fila que ainda não começou (na ordem do quadro: prioridade maior primeiro) começa se
    // TUDO o que ela precisa cabe no disponível; aí ela também reserva a parte dela. Ex.: na fundação
    // o baú tem a casa + a padaria: a casa começa e reserva a parte dela, e a padaria, quando entrar na
    // fila, encontra o resto e também começa (com outro construtor).
    // A que não couber fica esperando, com a lista do que falta para o painel.
    // Só faz a conta com as obras carregadas (contar blocos de um pedaço descarregado daria errado).
    public static void startReadySites(ServerLevel level, Village village) {
        List<ConstructionSite> waiting = new ArrayList<>();
        Map<Item, Integer> available = new HashMap<>(VillageChests.totals(level, village));
        for (UUID resident : village.residents()) {
            if (level.getEntity(resident) instanceof SettlerEntity settler) {
                settler.carriedItems().forEach((item, amount) -> available.merge(item, amount, Integer::sum));
            }
        }
        for (ConstructionSite site : village.sites()) {
            Map<Item, Integer> needs = remainingNeeds(level, site);
            if (needs == null) {
                return; // alguma obra está longe (não carregada): deixa para depois
            }
            if (site.started()) {
                needs.forEach((item, amount) -> available.merge(item, -amount, Integer::sum)); // reserva
            } else {
                waiting.add(site);
            }
        }
        // sort é "estável": com a mesma prioridade, mantém a ordem da fila (a mais antiga antes).
        waiting.sort(Comparator.comparingInt(ConstructionSite::priority).reversed());
        VillageSavedData villages = VillageSavedData.get(level.getServer());
        for (ConstructionSite site : waiting) {
            Map<Item, Integer> needs = remainingNeeds(level, site);
            Map<String, Integer> missing = new LinkedHashMap<>();
            needs.forEach((item, amount) -> {
                int lacking = amount - Math.max(0, available.getOrDefault(item, 0));
                if (lacking > 0) {
                    missing.put(BuiltInRegistries.ITEM.getKey(item).toString(), lacking);
                }
            });
            if (missing.isEmpty()) {
                villages.markStarted(site);
                site.setStatus("", Map.of());
                needs.forEach((item, amount) -> available.merge(item, -amount, Integer::sum)); // reserva
            } else {
                site.setStatus("queued", missing); // o painel mostra "Faltam: ..."
            }
        }
    }

    // Tudo o que a obra ainda vai gastar (os blocos que faltam colocar), ou null se ela não está carregada.
    @Nullable
    private static Map<Item, Integer> remainingNeeds(ServerLevel level, ConstructionSite site) {
        if (!level.isLoaded(new BlockPos(site.origin().x(), site.origin().y(), site.origin().z()))) {
            return null;
        }
        return ConstructionPlans.get(level.getServer(), site.blueprintId())
                .map(plan -> ConstructionPlans.upcomingNeeds(level, site, plan, Integer.MAX_VALUE))
                .orElse(Map.of()); // planta sumiu: não precisa de nada (o construtor fica parado)
    }

    // O morador pode trabalhar agora? Crianças não trabalham; ninguém trabalha dormindo
    // nem na hora da reunião no centro (fim de tarde e noite).
    public static boolean canWork(ServerLevel level, SettlerEntity settler) {
        return settler.getKind() != SettlerKind.CHILD
                && !settler.isSleeping()
                && !DailySchedule.isGatheringTime(level.getOverworldClockTime());
    }

    @Nullable
    public static ServerLevel levelOf(MinecraftServer server, Village village) {
        return server.getLevel(ResourceKey.create(Registries.DIMENSION, Identifier.parse(village.dimension())));
    }
}
