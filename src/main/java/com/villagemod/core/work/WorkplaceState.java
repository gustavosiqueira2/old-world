package com.villagemod.core.work;

import java.util.Map;

// O ESTADO de um local de trabalho pronto (H5.2). Java puro.
//
//  priority -> prioridade da tarefa WORK deste local, de 1 a 9 (o jogador muda no painel). Salvo.
//  progress -> ticks de trabalho acumulados para o PRÓXIMO item. Salvo: fechar e abrir o mundo
//              não perde o pão que estava no forno.
//  status   -> o que está acontecendo agora, para o painel: "working" (alguém no posto),
//              "walking" (indo para o posto), "full" (baús cheios), "no_input" (faltam insumos,
//              ex.: trigo para a padaria), "" (ninguém). NÃO é salvo.
//  missing  -> com "no_input": quais insumos faltam para o próximo item ({itemId: quantidade}). NÃO é salvo.
public class WorkplaceState {
    private int priority;
    private int progress;
    private String status = "";
    private Map<String, Integer> missing = Map.of();

    public WorkplaceState(int priority, int progress) {
        this.priority = WorkTask.clampPriority(priority);
        this.progress = Math.max(0, progress);
    }

    public static WorkplaceState createDefault() {
        return new WorkplaceState(WorkTask.DEFAULT_PRIORITY, 0);
    }

    public int priority() {
        return priority;
    }

    public void setPriority(int priority) {
        this.priority = WorkTask.clampPriority(priority);
    }

    public int progress() {
        return progress;
    }

    public void setProgress(int progress) {
        this.progress = Math.max(0, progress);
    }

    public String status() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public Map<String, Integer> missing() {
        return missing;
    }

    public void setMissing(Map<String, Integer> missing) {
        this.missing = Map.copyOf(missing);
    }
}
