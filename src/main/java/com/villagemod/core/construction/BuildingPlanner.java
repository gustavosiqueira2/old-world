package com.villagemod.core.construction;

import org.jspecify.annotations.Nullable;

import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.function.ToIntFunction;

// O "PREFEITO" da vila: decide qual é a próxima obra. Java puro (dá para testar sem o jogo).
// Ele só decide O QUÊ; ONDE (achar um terreno livre) é com o SiteFinder, no mundo.
//
// Regras, nesta ordem:
//  1) FALTA CAMA? (mais moradores que camas nos prédios prontos) -> uma CASA nova de nível 1,
//     a que tem mais camas (empate: ordem alfabética, para ser sempre a mesma).
//  2) Algum prédio de TRABALHO (nível 1) que a vila ainda não tem? -> constrói um.
//     Vem ANTES das melhorias (pedido do usuário): garantir a comida base (a padaria) é mais
//     importante que aumentar a casa (que aumenta a população).
//  3) Dá para MELHORAR algum prédio? -> o de nível mais baixo (empate: o mais antigo).
//  4) Algum prédio de ENFEITE (nível 1) que a vila ainda não tem? -> constrói um.
//  5) Nada disso -> a vila está satisfeita.
public final class BuildingPlanner {
    private BuildingPlanner() {
    }

    // A decisão: a planta e, se for uma melhoria, qual prédio está sendo melhorado.
    public record Decision(Blueprint blueprint, @Nullable Building upgradeOf) {
        public boolean isUpgrade() {
            return upgradeOf != null;
        }
    }

    // residents  -> quantos moradores a vila tem
    // buildings  -> os prédios prontos
    // blueprints -> todas as plantas conhecidas
    // bedsOf     -> quantas camas tem uma planta (o mundo conta isso lendo o .nbt)
    // canUpgrade -> o prédio pode ser melhorado agora? (o mundo confere se há espaço para o nível novo)
    public static Optional<Decision> next(int residents, List<Building> buildings, Collection<Blueprint> blueprints,
                                          ToIntFunction<String> bedsOf, Predicate<Building> canUpgrade) {
        // 1) Camas.
        int beds = buildings.stream().mapToInt(building -> bedsOf.applyAsInt(building.blueprintId())).sum();
        if (residents > beds) {
            Optional<Blueprint> house = blueprints.stream()
                    .filter(b -> b.category() == BuildingCategory.HOUSE && b.level() == 1 && bedsOf.applyAsInt(b.id()) > 0)
                    .max(Comparator.comparingInt((Blueprint b) -> bedsOf.applyAsInt(b.id()))
                            .thenComparing(Blueprint::id, Comparator.reverseOrder()));
            if (house.isPresent()) {
                return house.map(b -> new Decision(b, null));
            }
        }

        // 2) Trabalho: a comida base vem antes de crescer.
        Optional<Blueprint> work = missingLevelOne(BuildingCategory.WORK, buildings, blueprints);
        if (work.isPresent()) {
            return work.map(b -> new Decision(b, null));
        }

        // 3) Melhorias: o prédio de nível mais baixo primeiro (sort é estável: empate = o mais antigo).
        List<Building> byLevel = buildings.stream()
                .sorted(Comparator.comparingInt(building -> BlueprintLibrary.get(building.blueprintId())
                        .map(Blueprint::level).orElse(Integer.MAX_VALUE)))
                .toList();
        for (Building building : byLevel) {
            Optional<Blueprint> next = BlueprintLibrary.get(building.blueprintId())
                    .map(Blueprint::upgrade)
                    .flatMap(upgrade -> BlueprintLibrary.get(upgrade.blueprintId()));
            if (next.isPresent() && canUpgrade.test(building)) {
                return Optional.of(new Decision(next.get(), building));
            }
        }

        // 4) Enfeite.
        return missingLevelOne(BuildingCategory.DECORATION, buildings, blueprints).map(b -> new Decision(b, null));
    }

    // Uma planta de nível 1 desta categoria que a vila ainda não tem (nem em nível maior).
    // Empate: ordem alfabética, para ser sempre a mesma.
    private static Optional<Blueprint> missingLevelOne(BuildingCategory category, List<Building> buildings,
                                                       Collection<Blueprint> blueprints) {
        return blueprints.stream()
                .filter(b -> b.category() == category && b.level() == 1)
                .filter(b -> buildings.stream().noneMatch(building -> sameFamily(building.blueprintId(), b.id())))
                .min(Comparator.comparing(Blueprint::id));
    }

    // O prédio "buildingBlueprint" é a planta "levelOne" ou uma melhoria dela (nível 2, 3...)?
    private static boolean sameFamily(String buildingBlueprint, String levelOne) {
        String current = levelOne;
        // Segue a corrente de melhorias do nível 1 (com limite, caso um JSON aponte em círculo).
        for (int i = 0; i < 16 && current != null; i++) {
            if (current.equals(buildingBlueprint)) {
                return true;
            }
            current = BlueprintLibrary.get(current)
                    .map(Blueprint::upgrade)
                    .map(Blueprint.Upgrade::blueprintId)
                    .orElse(null);
        }
        return false;
    }
}
