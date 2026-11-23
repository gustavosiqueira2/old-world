package com.villagemod.core.construction;

import com.villagemod.core.village.BlockCoord;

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
}
