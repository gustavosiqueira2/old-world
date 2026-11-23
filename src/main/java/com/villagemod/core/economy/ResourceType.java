package com.villagemod.core.economy;

import java.util.Locale;
import java.util.Optional;

// Os recursos ABSTRATOS da vila. Java puro.
// "Abstrato" quer dizer: a vila não guarda itens de verdade (10 troncos de carvalho, 3 de bétula...),
// guarda só números ("40 de madeira"). Assim dá para fazer contas com a vila mesmo quando ela
// está longe do jogador e nenhum bloco dela está carregado (épico 7).
public enum ResourceType {
    WOOD,
    STONE,
    FOOD;

    // Nome em minúsculas, usado para salvar e nas chaves de tradução ("resource.villagemod.wood").
    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static Optional<ResourceType> fromId(String id) {
        for (ResourceType type : values()) {
            if (type.id().equals(id)) {
                return Optional.of(type);
            }
        }
        return Optional.empty();
    }
}
