package com.villagemod.core.construction;

import java.util.Map;

// O LOCAL DE TRABALHO de uma planta (H5.2). Java puro.
// Vem do campo "workplace" do JSON da planta. Prédio pronto com workplace vira uma tarefa WORK
// no quadro de tarefas, com "workers" vagas.
//
//  workers     -> quantas vagas (moradores trabalhando ao mesmo tempo)
//  workstation -> o bloco que marca o POSTO, ex.: "villagemod:bread_oven". O trabalhador fica
//                 ao lado dele. "" (ou a planta sem esse bloco) = o meio do prédio.
//  profession  -> a profissão de quem ocupa a vaga, ex.: "baker" (tradução "profession.villagemod.baker")
//  tool        -> o item que o trabalhador segura na mão, ex.: "minecraft:bread" ("" = nada)
//  output      -> o que o local produz, ex.: "minecraft:bread" ("" = nada)
//  perDay      -> quantos itens produz num dia de trabalho, com 1 trabalhador no posto o dia todo
//  inputs      -> o que cada item produzido GASTA dos baús da vila (H5.4), ex.: {"minecraft:wheat": 3}
//                 para 1 pão. Vazio = produz do nada (ex.: o campo de trigo).
public record Workplace(int workers, String workstation, String profession, String tool,
                        String output, int perDay, Map<String, Integer> inputs) {

    public Workplace {
        inputs = Map.copyOf(inputs);
    }

    // Quantos ticks de trabalho NO POSTO o dia rende. O dia de trabalho vai do amanhecer (0) até a
    // reunião (11000); descontamos um pouco para o caminho de casa até o posto. Com 9000 e 4 pães
    // por dia, sai 1 pão a cada 2250 ticks de trabalho (menos de 2 minutos reais).
    public static final int PRODUCTIVE_TICKS_PER_DAY = 9000;

    public boolean produces() {
        return !output.isEmpty() && perDay > 0;
    }

    // Ticks de trabalho para produzir 1 item.
    public int ticksPerItem() {
        return Math.max(1, PRODUCTIVE_TICKS_PER_DAY / Math.max(1, perDay));
    }

    // Chave de tradução da profissão: "baker" -> "profession.villagemod.baker".
    public String professionKey() {
        return "profession.villagemod." + profession;
    }
}
