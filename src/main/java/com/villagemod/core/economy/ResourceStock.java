package com.villagemod.core.economy;

import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.Map;

// O estoque de uma vila: quanto ela tem de cada recurso. Java puro.
public class ResourceStock {
    // EnumMap: um "dicionário" cujas chaves são os valores de um enum. Rápido e ordenado.
    private final EnumMap<ResourceType, Integer> amounts = new EnumMap<>(ResourceType.class);

    public int get(ResourceType type) {
        return amounts.getOrDefault(type, 0);
    }

    public void add(ResourceType type, int amount) {
        amounts.merge(type, amount, Integer::sum); // soma ao que já tinha (ou começa do zero)
    }

    // Para salvar: {"wood": 12, "stone": 30}. Usa texto nas chaves para o arquivo ser legível
    // e continuar funcionando mesmo se a ordem do enum mudar um dia.
    public Map<String, Integer> toMap() {
        Map<String, Integer> map = new LinkedHashMap<>();
        amounts.forEach((type, amount) -> map.put(type.id(), amount));
        return map;
    }

    // Para carregar. Recursos desconhecidos (de uma versão futura, por exemplo) são ignorados.
    public static ResourceStock fromMap(Map<String, Integer> map) {
        ResourceStock stock = new ResourceStock();
        map.forEach((id, amount) -> ResourceType.fromId(id).ifPresent(type -> stock.add(type, amount)));
        return stock;
    }
}
