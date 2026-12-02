package com.oldworld.core.work;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

// O DISTRIBUIDOR de tarefas: reparte o WORKFORCE da vila (um número) entre as tarefas.
// Java puro (dá para testar sem o jogo). Não há pessoas: só "quanto workforce vai para cada tarefa".
//
// Regra (slotTargets): as tarefas de prioridade MAIOR escolhem primeiro (empate: a mais antiga),
// em duas rodadas:
//   a) 1 de workforce em cada tarefa;
//   b) depois as vagas EXTRAS (o 2º fazendeiro...).
// Assim um local com muitas vagas não deixa o outro vazio: com 2 de workforce, campo (2 vagas) e
// padaria (1 vaga) ficam com 1 cada, e não os 2 no campo e ninguém assando o pão (H5.6).
public final class WorkScheduler {
    private WorkScheduler() {
    }

    // As tarefas na ordem de atendimento: prioridade maior primeiro, empate = a mais antiga.
    public static List<WorkTask> ordered(List<WorkTask> tasks) {
        List<WorkTask> ordered = new ArrayList<>(tasks);
        ordered.sort(Comparator.comparingInt(WorkTask::priority).reversed().thenComparingInt(WorkTask::order));
        return ordered;
    }

    // Quanto workforce cada tarefa recebe, com "workers" de workforce no total.
    // Usado a cada segundo pelo VillageWork e para calcular a produção por dia da vila (FoodBalance).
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
}
