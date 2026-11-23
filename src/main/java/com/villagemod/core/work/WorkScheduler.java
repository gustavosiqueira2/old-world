package com.villagemod.core.work;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiPredicate;

// O DISTRIBUIDOR de tarefas: decide quem vai trabalhar em quê. Java puro (dá para testar sem o jogo).
//
// Regras, nesta ordem:
//  1) Tarefas de prioridade MAIOR escolhem primeiro (empate: a mais antiga primeiro).
//  2) Para preencher as vagas de uma tarefa, prefere:
//       a) quem JÁ estava nela (para ninguém largar o serviço no meio à toa);
//       b) quem estava LIVRE;
//       c) quem estava numa tarefa de prioridade MENOR (é "puxado" para a mais urgente).
//  3) Só entra quem PODE fazer aquela tarefa (canDo). Hoje todo adulto pode tudo; no futuro,
//     dá para ter profissões e preferências por morador (como no Oxygen Not Included).
public final class WorkScheduler {
    private WorkScheduler() {
    }

    // tasks    -> o quadro de tarefas da vila
    // workers  -> os moradores disponíveis agora (acordados, carregados, adultos...)
    // previous -> a distribuição anterior {morador: chave da tarefa}
    // canDo    -> o morador pode fazer essa tarefa?
    // Devolve a nova distribuição {morador: chave da tarefa}. Quem não aparece fica livre.
    public static Map<UUID, String> assign(List<WorkTask> tasks, List<UUID> workers,
                                           Map<UUID, String> previous, BiPredicate<UUID, WorkTask> canDo) {
        List<WorkTask> ordered = new ArrayList<>(tasks);
        ordered.sort(Comparator.comparingInt(WorkTask::priority).reversed().thenComparingInt(WorkTask::order));

        // Prioridade da tarefa anterior de cada morador (ou -1 se ele estava livre / a tarefa sumiu).
        Map<String, Integer> priorityByKey = new HashMap<>();
        tasks.forEach(task -> priorityByKey.put(task.key(), task.priority()));

        Map<UUID, String> result = new LinkedHashMap<>();
        for (WorkTask task : ordered) {
            int free = task.maxWorkers();
            // a) quem já estava nesta tarefa
            for (UUID worker : workers) {
                if (free > 0 && !result.containsKey(worker) && task.key().equals(previous.get(worker))
                        && canDo.test(worker, task)) {
                    result.put(worker, task.key());
                    free--;
                }
            }
            // b) quem estava livre
            for (UUID worker : workers) {
                if (free > 0 && !result.containsKey(worker) && previousPriority(worker, previous, priorityByKey) < 0
                        && canDo.test(worker, task)) {
                    result.put(worker, task.key());
                    free--;
                }
            }
            // c) quem estava numa tarefa menos urgente
            for (UUID worker : workers) {
                if (free > 0 && !result.containsKey(worker)
                        && previousPriority(worker, previous, priorityByKey) < task.priority()
                        && canDo.test(worker, task)) {
                    result.put(worker, task.key());
                    free--;
                }
            }
        }
        // Sobrou alguém que estava numa tarefa que ainda existe, mas não foi encaixado acima
        // (ex.: a tarefa dele tinha vaga, mas canDo mudou)? Fica livre: não aparece no resultado.
        return result;
    }

    private static int previousPriority(UUID worker, Map<UUID, String> previous, Map<String, Integer> priorityByKey) {
        String key = previous.get(worker);
        return key == null ? -1 : priorityByKey.getOrDefault(key, -1);
    }
}
