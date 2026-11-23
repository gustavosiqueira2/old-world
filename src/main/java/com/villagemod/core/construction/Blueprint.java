package com.villagemod.core.construction;

import com.villagemod.core.economy.ResourceType;

import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;

// Uma PLANTA de prédio. Java puro.
//
//  id        -> nome da planta, ex.: "villagemod:small_house" (vem do nome do arquivo JSON)
//  structure -> qual arquivo .nbt tem os blocos, ex.: "villagemod:small_house"
//               (fica em data/villagemod/structure/small_house.nbt)
//  level     -> nível do prédio (1 = básico; a H4.4 vai usar níveis 2 e 3 para as melhorias)
//  cost      -> quanto custa construir, em recursos abstratos da vila
//
// O nome que o jogador lê NÃO fica aqui: vem da tradução "blueprint.<namespace>.<nome>"
// (ex.: "blueprint.villagemod.small_house" -> "Casa Pequena"), como todo texto do mod.
public record Blueprint(String id, String structure, int level, Map<ResourceType, Integer> cost) {

    public Blueprint {
        // Construtor "compacto" do record: roda antes de guardar os campos.
        // Faz uma cópia que ninguém consegue alterar depois.
        EnumMap<ResourceType, Integer> copy = new EnumMap<>(ResourceType.class);
        copy.putAll(cost);
        cost = Collections.unmodifiableMap(copy);
    }

    // Chave de tradução do nome: "villagemod:small_house" -> "blueprint.villagemod.small_house".
    public String nameKey() {
        return "blueprint." + id.replace(':', '.');
    }
}
