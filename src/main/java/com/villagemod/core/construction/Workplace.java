package com.villagemod.core.construction;

import com.villagemod.core.economy.ProductionLibrary;
import com.villagemod.core.economy.ProductionRecipe;

import java.util.List;
import java.util.Optional;

// O LOCAL DE TRABALHO de uma planta (H5.2). Java puro.
// Vem do campo "workplace" do JSON da planta. Prédio pronto com workplace vira uma tarefa WORK
// no quadro de tarefas, com "workers" vagas.
//
//  workers     -> quantas vagas (moradores trabalhando ao mesmo tempo)
//  workstation -> o bloco que marca o POSTO, ex.: "villagemod:bread_oven". O trabalhador fica
//                 ao lado dele. "" (ou a planta sem esse bloco) = o meio do prédio.
//  profession  -> a profissão de quem ocupa a vaga, ex.: "baker" (tradução "profession.villagemod.baker")
//  tool        -> o item que o trabalhador segura na mão, ex.: "minecraft:bread" ("" = nada)
//  recipes     -> as RECEITAS DE PRODUÇÃO do local (H5.3), ex.: ["villagemod:bread"]. Ficam em
//                 data/<ns>/production/. O local tenta na ordem: faz a primeira que tem todos os insumos.
public record Workplace(int workers, String workstation, String profession, String tool, List<String> recipes) {

    public Workplace {
        recipes = List.copyOf(recipes);
    }

    // Quantos ticks de trabalho NO POSTO o dia rende. O dia de trabalho vai do amanhecer (0) até a
    // reunião (11000); descontamos um pouco para o caminho de casa até o posto. São 9 "horas".
    public static final int PRODUCTIVE_TICKS_PER_DAY = 9000;

    // As receitas que existem de verdade (um id com erro de digitação fica de fora).
    public List<ProductionRecipe> loadedRecipes() {
        return recipes.stream().map(ProductionLibrary::get).flatMap(Optional::stream).toList();
    }

    public boolean produces() {
        return !loadedRecipes().isEmpty();
    }

    // Gasta algum insumo? (o campo não gasta; a padaria gasta trigo)
    public boolean needsInputs() {
        return loadedRecipes().stream().anyMatch(recipe -> !recipe.inputs().isEmpty());
    }

    // Chave de tradução da profissão: "baker" -> "profession.villagemod.baker".
    public String professionKey() {
        return "profession.villagemod." + profession;
    }
}
