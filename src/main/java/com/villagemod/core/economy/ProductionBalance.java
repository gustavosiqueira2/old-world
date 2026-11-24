package com.villagemod.core.economy;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

// QUANTO A VILA PRODUZ POR DIA (H5.6). Java puro.
//
// Cada linha = uma receita com N trabalhadores. Por dia, cada trabalhador faz
// (ticks de trabalho por dia / ticks por ciclo) ciclos. Exemplo com os números de hoje:
//   campo  (0.75 h por trigo, 1 fazendeiro): 9000 / 750  = 12 trigos por dia
//   padaria(2.25 h por pão,   1 padeiro)   : 9000 / 2250 = 4 ciclos, que precisam de 12 trigos
// Uma receita que gasta insumo fica LIMITADA pelo que as outras produzem: com só 6 trigos por dia,
// a padaria faz 2 pães, não 4. Por isso as linhas sem insumo são calculadas primeiro.
public final class ProductionBalance {
    private ProductionBalance() {
    }

    public record Line(ProductionRecipe recipe, int workers) {
    }

    // {item: quanto sobra por dia} (o que foi gasto como insumo já foi descontado).
    public static Map<String, Double> perDay(List<Line> lines, int workTicksPerDay) {
        Map<String, Double> stock = new HashMap<>();
        List<Line> left = new ArrayList<>(lines);
        // Roda em "ondas": cada linha espera os produtores dos insumos dela serem calculados antes.
        // Um insumo que NINGUÉM produz conta como zero. (Limite de ondas, caso um JSON faça um círculo.)
        for (int wave = 0; wave <= lines.size() && !left.isEmpty(); wave++) {
            Set<String> stillToProduce = new HashSet<>();
            left.forEach(line -> stillToProduce.addAll(line.recipe().outputs().keySet()));
            boolean lastWave = wave == lines.size(); // a lambda só aceita variável que não muda
            List<Line> ready = left.stream()
                    .filter(line -> line.recipe().inputs().keySet().stream().noneMatch(stillToProduce::contains)
                            || lastWave)
                    .toList();
            if (ready.isEmpty()) {
                ready = List.of(left.getFirst()); // círculo: calcula um mesmo assim, para não travar
            }
            for (Line line : ready) {
                double cycles = (double) workTicksPerDay / line.recipe().workTicks() * line.workers();
                for (Map.Entry<String, Integer> input : line.recipe().inputs().entrySet()) {
                    cycles = Math.min(cycles, stock.getOrDefault(input.getKey(), 0.0) / input.getValue());
                }
                double done = Math.max(0, cycles);
                line.recipe().inputs().forEach((item, amount) -> stock.merge(item, -done * amount, Double::sum));
                line.recipe().outputs().forEach((item, amount) -> stock.merge(item, done * amount, Double::sum));
            }
            left.removeAll(ready);
        }
        return stock;
    }
}
