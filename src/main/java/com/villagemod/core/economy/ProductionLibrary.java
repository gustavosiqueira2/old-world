package com.villagemod.core.economy;

import java.util.Collection;
import java.util.Collections;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

// Todas as receitas de produção conhecidas. Java puro (igual ao BlueprintLibrary).
// Quem enche é o ProductionLoader, quando o mundo abre e a cada /reload.
public final class ProductionLibrary {
    private ProductionLibrary() {
    }

    // "volatile": o carregamento e quem lê podem estar em threads diferentes.
    private static volatile Map<String, ProductionRecipe> recipes = Map.of();

    public static void replaceAll(Collection<ProductionRecipe> loaded) {
        Map<String, ProductionRecipe> map = new TreeMap<>();
        loaded.forEach(recipe -> map.put(recipe.id(), recipe));
        recipes = Collections.unmodifiableMap(map);
    }

    public static Optional<ProductionRecipe> get(String id) {
        return Optional.ofNullable(recipes.get(id));
    }

    public static Collection<ProductionRecipe> all() {
        return recipes.values();
    }
}
