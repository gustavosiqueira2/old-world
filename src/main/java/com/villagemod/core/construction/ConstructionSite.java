package com.villagemod.core.construction;

import com.villagemod.core.village.BlockCoord;

import java.util.Map;

// Uma OBRA em andamento. Java puro.
//
//  blueprintId -> qual planta está sendo construída ("villagemod:small_house")
//  origin      -> onde fica o canto do prédio (menor x, y, z)
//  progress    -> quantos PASSOS da obra já foram feitos. Os passos são sempre os mesmos e na
//                 mesma ordem (veja ConstructionPlans), então guardar só este número basta para
//                 a obra continuar exatamente de onde parou depois de sair e voltar ao mundo.
public class ConstructionSite {
    private final String blueprintId;
    private final BlockCoord origin;
    private int progress;

    // Situação do construtor nesta obra, para o painel. NÃO é salvo: o construtor recalcula
    // sozinho quando volta a trabalhar.
    //   status  -> "clearing", "fetching", "building", "waiting" (faltando material)
    //   missing -> o que falta nos baús da vila para continuar: {"minecraft:oak_planks": 20}
    private String status = "";
    private Map<String, Integer> missing = Map.of();

    public ConstructionSite(String blueprintId, BlockCoord origin, int progress) {
        this.blueprintId = blueprintId;
        this.origin = origin;
        this.progress = progress;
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
