package com.villagemod.core.economy;

import java.util.Map;

// Uma RECEITA DE PRODUÇÃO (H5.3). Java puro.
// Vem de data/<namespace>/production/<nome>.json (lido pelo ProductionLoader, fora do core).
// Os locais de trabalho apontam para as receitas pelo id ("recipes" no JSON da planta).
//
//  id      -> ex.: "villagemod:bread"
//  inputs  -> o que UM ciclo gasta dos baús da vila, ex.: {"minecraft:wheat": 3}. Vazio = produz do nada.
//  outputs -> o que UM ciclo põe nos baús, ex.: {"minecraft:bread": 1}
//  hours   -> quantas HORAS DE TRABALHO no posto um ciclo leva (1 hora = 1000 ticks, como o relógio
//             do Minecraft). Com 2 trabalhadores no posto, o ciclo anda 2 vezes mais rápido.
public record ProductionRecipe(String id, Map<String, Integer> inputs, Map<String, Integer> outputs, double hours) {

    public static final int TICKS_PER_HOUR = 1000;

    public ProductionRecipe {
        inputs = Map.copyOf(inputs);
        outputs = Map.copyOf(outputs);
    }

    // Ticks de trabalho no posto para completar um ciclo (no mínimo 1).
    public int workTicks() {
        return Math.max(1, (int) Math.round(hours * TICKS_PER_HOUR));
    }
}
