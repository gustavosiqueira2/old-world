package com.villagemod.core.construction;

import java.util.Collection;
import java.util.Collections;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

// Todas as plantas conhecidas. Java puro.
// Quem enche esta biblioteca é o BlueprintLoader (fora do core), que lê os JSONs do mod
// quando o mundo abre e a cada /reload.
public final class BlueprintLibrary {
    private BlueprintLibrary() {
    }

    // TreeMap: mantém as plantas em ordem alfabética pelo id (bom para listas e sugestões).
    // "volatile": quem troca a lista (o carregamento) e quem lê (comandos) podem estar em threads diferentes.
    private static volatile Map<String, Blueprint> blueprints = Map.of();

    // Troca TODAS as plantas de uma vez (usado a cada carregamento).
    public static void replaceAll(Collection<Blueprint> loaded) {
        Map<String, Blueprint> map = new TreeMap<>();
        loaded.forEach(blueprint -> map.put(blueprint.id(), blueprint));
        blueprints = Collections.unmodifiableMap(map);
    }

    public static Optional<Blueprint> get(String id) {
        return Optional.ofNullable(blueprints.get(id));
    }

    public static Collection<Blueprint> all() {
        return blueprints.values();
    }
}
