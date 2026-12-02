package com.oldworld.core.construction;

import org.jspecify.annotations.Nullable;

import java.util.Collection;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;

// Regras de "a vila PODE ter esta planta agora?" (H6.2), para o jogador ver no painel de construção
// o que dá para mandar construir. Java puro.
//
// Hoje só há uma regra: categorias ÚNICAS (o centro da vila; uma vila tem uma praça só).
// Para uma regra nova: devolva um código novo em blockReason e adicione a tradução
// "screen.oldworld.build_menu.blocked.<código>" (o %s é o nome da planta que impede).
public final class BuildRules {
    private BuildRules() {
    }

    // Categorias em que a vila só pode ter UM prédio (pronto ou em obra).
    private static final Set<BuildingCategory> UNIQUE = Set.of(BuildingCategory.CENTER);

    // Por que a vila não pode ter a planta? null = pode.
    //  code       -> o motivo ("center_exists")
    //  blockingId -> a planta da vila que impede (para o texto: "A vila já tem um centro: Praça")
    public record Blocked(String code, String blockingId) {
    }

    // "existing" = as plantas dos prédios prontos E das obras da vila (prédio melhorado conta pela planta atual).
    // "lookup" = acha a planta pelo id (BlueprintLibrary::get).
    public static @Nullable Blocked blockReason(Blueprint blueprint, Collection<String> existing,
                                                Function<String, Optional<Blueprint>> lookup) {
        if (UNIQUE.contains(blueprint.category())) {
            for (String id : existing) {
                Optional<Blueprint> other = lookup.apply(id);
                if (other.isPresent() && other.get().category() == blueprint.category()) {
                    return new Blocked(blueprint.category().id() + "_exists", id);
                }
            }
        }
        return null;
    }
}
