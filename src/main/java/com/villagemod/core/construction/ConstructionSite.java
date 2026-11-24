package com.villagemod.core.construction;

import com.villagemod.core.village.BlockCoord;
import com.villagemod.core.work.TaskType;
import com.villagemod.core.work.WorkTask;

import java.util.Map;

// Uma OBRA em andamento. Java puro.
//
//  blueprintId -> qual planta está sendo construída ("villagemod:small_house")
//  origin      -> onde fica o canto do prédio (menor x, y, z)
//  progress    -> quantos PASSOS da obra já foram feitos. Os passos são sempre os mesmos e na
//                 mesma ordem (veja ConstructionPlans), então guardar só este número basta para
//                 a obra continuar exatamente de onde parou depois de sair e voltar ao mundo.
//  priority    -> prioridade da tarefa de construir esta obra, de 1 a 9 (o jogador muda no painel)
//  started     -> a obra já COMEÇOU? Ela só começa quando os baús têm 100% do material que falta
//                 (descontando o que as obras já começadas ainda vão gastar). Veja VillageWork.
//  reason      -> POR QUE a vila escolheu esta obra (H5.5), ex.: "need:food:missing" (veja
//                 BuildingPlanner). "" = obra pedida pelo jogador (comando).
public class ConstructionSite {
    private final String blueprintId;
    private final BlockCoord origin;
    private int progress;
    private int priority;
    private boolean started;
    private final String reason;
    // Faltou material: a obra fica TRAVADA até este momento (tempo do jogo, em ticks) e sai do quadro
    // de tarefas, para o trabalhador ir fazer outra coisa. NÃO é salvo (ao reabrir, tenta de novo).
    private long blockedUntil;

    // Situação do construtor nesta obra, para o painel. NÃO é salvo: o construtor recalcula
    // sozinho quando volta a trabalhar.
    //   status  -> "clearing", "fetching", "building", "waiting" (faltando material)
    //   missing -> o que falta nos baús da vila para continuar: {"minecraft:oak_planks": 20}
    private String status = "";
    private Map<String, Integer> missing = Map.of();

    public ConstructionSite(String blueprintId, BlockCoord origin, int progress, int priority, boolean started,
                            String reason) {
        this.reason = reason;
        this.blueprintId = blueprintId;
        this.origin = origin;
        this.progress = progress;
        this.priority = WorkTask.clampPriority(priority);
        this.started = started;
    }

    public String reason() {
        return reason;
    }

    public boolean started() {
        return started;
    }

    public void markStarted() {
        this.started = true;
    }

    // A chave da TAREFA desta obra: "build:villagemod:small_house@10,64,-3".
    // Não pode haver duas obras da mesma planta no mesmo canto, então a chave é única.
    public String taskKey() {
        return TaskType.BUILD.id() + ":" + blueprintId + "@" + origin.x() + "," + origin.y() + "," + origin.z();
    }

    public int priority() {
        return priority;
    }

    public void setPriority(int priority) {
        this.priority = WorkTask.clampPriority(priority);
    }

    public boolean isBlocked(long gameTime) {
        return gameTime < blockedUntil;
    }

    public void blockUntil(long gameTime) {
        this.blockedUntil = gameTime;
    }

    public String blueprintId() {
        return blueprintId;
    }

    public BlockCoord origin() {
        return origin;
    }

    public int progress() {
        return progress;
    }

    public void setProgress(int progress) {
        this.progress = progress;
    }

    public String status() {
        return status;
    }

    public Map<String, Integer> missing() {
        return missing;
    }

    public void setStatus(String status, Map<String, Integer> missing) {
        this.status = status;
        this.missing = Map.copyOf(missing);
    }
}
