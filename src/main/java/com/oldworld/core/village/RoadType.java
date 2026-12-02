package com.oldworld.core.village;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

// Um TIPO DE RUA, lido de data/<ns>/road/<nome>.json (world/RoadLoader). Java puro.
//  id    -> "oldworld:dirt_road" (o nome do arquivo)
//  width -> largura em blocos
//  block -> o bloco que vira o chão da rua ("minecraft:dirt_path")
public record RoadType(String id, int width, String block) {

    // Os tipos carregados (troca inteiro a cada /reload). Ordem alfabética: o primeiro é o padrão.
    private static volatile Map<String, RoadType> types = Map.of();

    public static void setAll(Collection<RoadType> loaded) {
        Map<String, RoadType> map = new TreeMap<>();
        loaded.forEach(type -> map.put(type.id(), type));
        types = map;
    }

    public static Optional<RoadType> get(String id) {
        return Optional.ofNullable(types.get(id));
    }

    public static List<RoadType> all() {
        return List.copyOf(types.values());
    }

    // O tipo usado pelo botão Ruas por enquanto: o primeiro (só existe um).
    public static Optional<RoadType> defaultType() {
        return types.values().stream().findFirst();
    }
}
