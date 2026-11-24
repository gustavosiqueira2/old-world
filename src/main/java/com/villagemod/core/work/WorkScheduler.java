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
//  1) QUANTAS pessoas cada tarefa recebe (slotTargets): as tarefas de prioridade MAIOR escolhem
//     primeiro (empate: a mais antiga), e em duas rodadas:
//       a) 1 pessoa em cada tarefa;
//       b) depois as vagas EXTRAS (o 2º fazendeiro...).
//     Assim um local com muitas vagas não deixa o outro vazio: com 2 adultos, campo (2 vagas) e
//     padaria (1 vaga) ficam com 1 cada, e não os 2 no campo e ninguém assando o pão (H5.6).
//  2) QUEM vai para cada tarefa, preferindo:
//       a) quem JÁ estava nela (para ninguém largar o serviço no meio à toa);
//       b) quem estava LIVRE;
//       c) quem estava numa tarefa de prioridade MENOR (é "puxado" para a mais urgente);
//       d) qualquer outro que sobrou.
//  3) Só entra quem PODE fazer aquela tarefa (canDo). Hoje todo adulto pode tudo.
public final class WorkScheduler {
    private WorkScheduler() {
    }

    // As tarefas na ordem de atendimento: prioridade maior primeiro, empate = a mais antiga.
    public static List<WorkTask> ordered(List<WorkTask> tasks) {
        List<WorkTask> ordered = new ArrayList<>(tasks);
        ordered.sort(Comparator.comparingInt(WorkTask::priority).reversed().thenComparingInt(WorkTask::order));
        return ordered;
    }

    // Quantas pessoas cada tarefa recebe, com "workers" pessoas no total (regra 1).
    // Também usado para calcular a produção por dia da vila (FoodBalance).
    public static Map<String, Integer> slotTargets(List<WorkTask> tasks, int workers) {
        List<WorkTask> ordered = ordered(tasks);
        Map<String, Integer> targets = new LinkedHashMap<>();
        int left = workers;
        // a) 1 em cada
        for (WorkTask task : ordered) {
            int n = left > 0 && task.maxWorkers() > 0 ? 1 : 0;
            targets.put(task.key(), n);
            left -= n;
        }
        // b) as vagas extras
        for (WorkTask task : ordered) {
            int extra = Math.min(left, task.maxWorkers() - targets.get(task.key()));
            if (extra > 0) {
                targets.merge(task.key(), extra, Integer::sum);
                left -= extra;
            }
        }
        return targets;
    }

    // tasks    -> o quadro de tarefas da vila
    // workers  -> os moradores disponíveis agora (acordados, carregados, adultos...)
    // previous -> a distribuição anterior {morador: chave da tarefa}
    // canDo    -> o morador pode fazer essa tarefa?
    // Devolve a nova distribuição {morador: chave da tarefa}. Quem não aparece fica livre.
    public static Map<UUID, String> assign(List<WorkTask> tasks, List<UUID> workers,
                                           Map<UUID, String> previous, BiPredicate<UUID, WorkTask> canDo) {
        List<WorkTask> ordered = ordered(tasks);
        Map<String, Integer> targets = slotTargets(tasks, workers.size());

        // Prioridade da tarefa anterior de cada morador (ou -1 se ele estava livre / a tarefa sumiu).
        Map<String, Integer> priorityByKey = new HashMap<>();
        tasks.forEach(task -> priorityByKey.put(task.key(), task.priority()));

        Map<UUID, String> result = new LinkedHashMap<>();
        Map<String, Integer> filled = new HashMap<>();
        // a) Primeiro, em TODAS as tarefas, quem já estava nela continua (até o número da tarefa).
        //    Fazer isso antes de puxar gente evita tirar alguém de uma tarefa que precisa dele.
        for (WorkTask task : ordered) {
            for (UUID worker : workers) {
                if (filled.getOrDefault(task.key(), 0) < targets.get(task.key()) && !result.containsKey(worker)
                        && task.key().equals(previous.get(worker)) && canDo.test(worker, task)) {
                    result.put(worker, task.key());
                    filled.merge(task.key(), 1, Integer::sum);
                }
            }
        }
        // b), c), d) Completa as vagas com quem sobrou.
        for (WorkTask task : ordered) {
            fill(task, workers, targets, filled, result, canDo,
                    worker -> previousPriority(worker, previous, priorityByKey) < 0);              // b) livres
            fill(task, workers, targets, filled, result, canDo,
                    worker -> previousPriority(worker, previous, priorityByKey) < task.priority()); // c) menos urgente
            fill(task, workers, targets, filled, result, canDo, worker -> true);                   // d) qualquer um
        }
        return result;
    }

    private static void fill(WorkTask task, List<UUID> workers, Map<String, Integer> targets, Map<String, Integer> filled,
                             Map<UUID, String> result, BiPredicate<UUID, WorkTask> canDo,
                             java.util.function.Predicate<UUID> preferred) {
        for (UUID worker : workers) {
            if (filled.getOrDefault(task.key(), 0) < targets.get(task.key()) && !result.containsKey(worker)
                    && preferred.test(worker) && canDo.test(worker, task)) {
                result.put(worker, task.key());
                filled.merge(task.key(), 1, Integer::sum);
            }
        }
    }

    private static int previousPriority(UUID worker, Map<UUID, String> previous, Map<String, Integer> priorityByKey) {
        String key = previous.get(worker);
        return key == null ? -1 : priorityByKey.getOrDefault(key, -1);
    }
}
