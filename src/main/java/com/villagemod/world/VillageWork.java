package com.villagemod.world;

import com.villagemod.content.entity.SettlerEntity;
import com.villagemod.core.construction.ConstructionSite;
import com.villagemod.core.village.DailySchedule;
import com.villagemod.core.village.SettlerKind;
import com.villagemod.core.village.Village;
import com.villagemod.core.work.TaskType;
import com.villagemod.core.work.WorkScheduler;
import com.villagemod.core.work.WorkTask;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// O TRABALHO da vila, no servidor. A cada segundo, para cada vila:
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

    public static void initialize() {
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (server.getTickCount() % INTERVAL == 0) {
                for (Village village : VillageSavedData.get(server).all()) {
                    schedule(server, village);
                }
            }
        });
    }

    // O quadro de tarefas da vila agora. Obras travadas (faltando material) ficam de fora
    // até destravar, para ninguém ficar parado esperando.
    public static List<WorkTask> tasks(Village village, long gameTime) {
        List<WorkTask> tasks = new ArrayList<>();
        List<ConstructionSite> sites = village.sites();
        for (int i = 0; i < sites.size(); i++) {
            ConstructionSite site = sites.get(i);
            if (!site.isBlocked(gameTime)) {
                // 1 trabalhador por obra, por enquanto (dois no mesmo prédio precisariam combinar
                // quem coloca qual bloco; fica para depois).
                tasks.add(new WorkTask(site.taskKey(), TaskType.BUILD, site.priority(), i, 1));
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
