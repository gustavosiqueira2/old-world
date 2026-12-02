package com.oldworld.core.work;

// Os TIPOS de tarefa que uma vila pode ter. Java puro.
//
// Novos tipos (cortar árvore, carregar itens entre baús...) entram aqui, cada um com quem GERA as
// tarefas (VillageWork) e com quem usa o workforce delas (como o SiteBuilder e o Workplaces).
// O distribuidor (WorkScheduler) não muda: ele só enxerga tarefas com prioridade e vagas.
public enum TaskType {
    BUILD("build"),
    // H5.2: ocupar uma vaga num local de trabalho (padaria...). A produção anda no Workplaces.tick.
    WORK("work");

    private final String id;

    TaskType(String id) {
        this.id = id;
    }

    // Texto usado na rede e nas chaves de tradução ("task.oldworld.build").
    public String id() {
        return id;
    }
}
