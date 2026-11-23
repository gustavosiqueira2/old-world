package com.villagemod.core.work;

// Uma TAREFA do quadro de tarefas da vila. Java puro.
//
//  key        -> identifica a tarefa, ex.: "build:villagemod:test_house_1@10,64,-3".
//                É por ela que o morador sabe qual tarefa é a dele.
//  type       -> o tipo (construir, e no futuro outros)
//  priority   -> de 1 (baixa) a 9 (urgente), como no Oxygen Not Included. O jogador escolhe no painel.
//  order      -> desempate entre tarefas com a mesma prioridade: a que foi criada antes vem antes
//  maxWorkers -> quantos moradores podem trabalhar nela ao mesmo tempo
//
// As tarefas NÃO são salvas: são geradas de novo a cada rodada a partir do estado da vila
// (ex.: cada obra na fila vira uma tarefa de construir). O que é salvo é a fonte (a obra, com a
// prioridade dela).
public record WorkTask(String key, TaskType type, int priority, int order, int maxWorkers) {

    public static final int MIN_PRIORITY = 1;
    public static final int MAX_PRIORITY = 9;
    public static final int DEFAULT_PRIORITY = 5;

    public static int clampPriority(int priority) {
        return Math.clamp(priority, MIN_PRIORITY, MAX_PRIORITY);
    }
}
