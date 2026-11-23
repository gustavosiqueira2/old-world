package com.villagemod.core.work;

// Os TIPOS de tarefa que uma vila pode ter. Java puro.
//
// Hoje só existe CONSTRUIR. Novos tipos (cortar árvore, plantar, colher, carregar itens entre
// baús, cozinhar...) entram aqui, cada um com quem GERA as tarefas (VillageWork) e com o goal
// do morador que EXECUTA (como o BuildGoal). O distribuidor (WorkScheduler) não muda: ele só
// enxerga tarefas com prioridade e vagas.
public enum TaskType {
    BUILD("build"),
    // H5.2: ocupar uma vaga num local de trabalho (padaria...). Executado pelo WorkGoal.
    WORK("work");

    private final String id;

    TaskType(String id) {
        this.id = id;
    }

    // Texto usado na rede e nas chaves de tradução ("task.villagemod.build").
    public String id() {
        return id;
    }
}
