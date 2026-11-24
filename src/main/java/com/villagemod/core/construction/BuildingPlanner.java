package com.villagemod.core.construction;

import com.villagemod.core.economy.ProductionRecipe;
import com.villagemod.core.need.NeedStatus;
import com.villagemod.core.need.NeedType;
import org.jspecify.annotations.Nullable;

import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import java.util.function.ToIntFunction;

// O "PREFEITO" da vila: decide qual é a próxima obra. Java puro (dá para testar sem o jogo).
// Ele só decide O QUÊ; ONDE (achar um terreno livre) é com o SiteFinder, no mundo.
//
// Regras, nesta ordem:
//  1) FALTA CAMA? (mais moradores que camas nos prédios prontos) -> uma CASA nova de nível 1,
//     a que tem mais camas (empate: ordem alfabética, para ser sempre a mesma).
//  2) NECESSIDADE baixa ou faltando (H5.5)? -> um prédio que atende a ela ("provides" na planta):
//     - a vila não tem nenhum -> constrói um; se ele gasta um insumo que ninguém produz (padaria
//       sem trigo), constrói PRIMEIRO quem produz o insumo (o campo);
//     - a comida já SOBRA por dia (saldo positivo) -> não constrói: o estoque baixo enche sozinho;
//     - não há adulto sobrando para trabalhar num local NOVO (adultos <= locais de trabalho) -> não
//       constrói: o prédio ficaria vazio (pedido do usuário);
//     - ainda tem vaga livre em algum -> não constrói nada (falta gente, não prédio);
//     - todas as vagas cheias e parado por falta de insumo -> mais um produtor do insumo;
//     - todas as vagas cheias -> um segundo prédio igual.
//  3) Algum prédio de TRABALHO (nível 1) que a vila ainda não tem? -> constrói um. Primeiro o que
//     produz um insumo, depois o que gasta. Vem antes das melhorias (pedido do usuário).
//  3b) Algum prédio de CENTRO (nível 1, a praça) que a vila ainda não tem? -> constrói um. Fica depois
//     de todos os outros que já existiam e antes das melhorias (pedido do usuário: antes da casa 2).
//  4) Dá para MELHORAR algum prédio? -> o de nível mais baixo (empate: o mais antigo).
//  5) CRESCER (H5.6): uma casa nova de nível 1, a com mais camas que a comida aguenta.
//  6) Algum prédio de ENFEITE (nível 1) que a vila ainda não tem? -> constrói um.
//  7) Nada disso -> a vila está satisfeita.
//
// Crescer só com comida garantida (H5.6): casa (ou melhoria) que AUMENTA o número de camas só entra
// se o saldo de comida por dia cobrir todas as camas novas, descontando as camas que já estão
// livres (elas também vão receber gente). A regra 1 (falta cama para quem já mora) não olha a comida.
public final class BuildingPlanner {
    private BuildingPlanner() {
    }

    // O MOTIVO de cada decisão (vai para a obra, o painel e o chat mostram):
    //   "beds", "need:food:missing" / "need:food:low", "work", "upgrade", "decoration".
    public static final String REASON_BEDS = "beds";
    public static final String REASON_WORK = "work";
    public static final String REASON_UPGRADE = "upgrade";
    public static final String REASON_DECORATION = "decoration";
    public static final String REASON_CENTER = "center";
    public static final String REASON_GROWTH = "growth";

    public static String needReason(NeedType need, NeedStatus status) {
        return "need:" + need.id() + ":" + status.id();
    }

    // A decisão: a planta, se for uma melhoria, qual prédio está sendo melhorado, e o motivo.
    public record Decision(Blueprint blueprint, @Nullable Building upgradeOf, String reason) {
        public boolean isUpgrade() {
            return upgradeOf != null;
        }
    }

    // Como estão os LOCAIS DE TRABALHO agora. Quem sabe é o mundo (quem está trabalhando, o que
    // falta); o core só pergunta. Uma obra que ainda não terminou responde "false" nas duas.
    public interface WorkplaceStatus {
        // Todas as vagas do local estão ocupadas?
        boolean full(Building building);

        // O local está parado por falta de insumo (ex.: padaria sem trigo)?
        boolean starved(Building building);

        WorkplaceStatus NONE = new WorkplaceStatus() {
            @Override
            public boolean full(Building building) {
                return false;
            }

            @Override
            public boolean starved(Building building) {
                return false;
            }
        };
    }

    // Versão sem necessidades (a fundação usa só para saber qual será a primeira casa).
    public static Optional<Decision> next(int residents, List<Building> buildings, Collection<Blueprint> blueprints,
                                          ToIntFunction<String> bedsOf, Predicate<Building> canUpgrade) {
        return next(residents, residents, buildings, blueprints, bedsOf, canUpgrade, Map.of(), WorkplaceStatus.NONE,
                UNLIMITED_FOOD);
    }

    // Saldo de comida "sem limite" (para quem não quer que a comida limite o crescimento).
    public static final int UNLIMITED_FOOD = 1_000_000;

    // Quantos moradores NOVOS a comida ainda aguenta: o saldo menos as camas que já estão livres.
    public static int growthRoom(int foodBalance, int beds, int residents) {
        return foodBalance - Math.max(0, beds - residents);
    }

    // residents  -> quantos moradores a vila tem
    // adults     -> quantos deles são adultos (só adultos trabalham)
    // buildings  -> os prédios prontos (e as obras da fila, como se estivessem prontas)
    // blueprints -> todas as plantas conhecidas
    // bedsOf     -> quantas camas tem uma planta (o mundo conta isso lendo o .nbt)
    // canUpgrade -> o prédio pode ser melhorado agora? (o mundo confere se há espaço para o nível novo)
    // needs      -> o estado de cada necessidade (o que não estiver no mapa conta como ok)
    // workplaces -> vagas cheias / falta de insumo de cada local
    // foodBalance -> saldo de comida por dia (produzido - comido), veja FoodBalance no mundo
    public static Optional<Decision> next(int residents, int adults, List<Building> buildings,
                                          Collection<Blueprint> blueprints,
                                          ToIntFunction<String> bedsOf, Predicate<Building> canUpgrade,
                                          Map<NeedType, NeedStatus> needs, WorkplaceStatus workplaces, int foodBalance) {
        // 1) Camas.
        int beds = buildings.stream().mapToInt(building -> bedsOf.applyAsInt(building.blueprintId())).sum();
        int room = growthRoom(foodBalance, beds, residents);
        if (residents > beds) {
            Optional<Blueprint> house = blueprints.stream()
                    .filter(b -> b.category() == BuildingCategory.HOUSE && b.level() == 1 && bedsOf.applyAsInt(b.id()) > 0)
                    .max(Comparator.comparingInt((Blueprint b) -> bedsOf.applyAsInt(b.id()))
                            .thenComparing(Blueprint::id, Comparator.reverseOrder()));
            if (house.isPresent()) {
                return house.map(b -> new Decision(b, null, REASON_BEDS));
            }
        }

        // 2) Necessidades (a mais grave primeiro: faltando antes de baixa).
        for (NeedStatus status : List.of(NeedStatus.MISSING, NeedStatus.LOW)) {
            for (NeedType need : NeedType.values()) {
                if (needs.getOrDefault(need, NeedStatus.OK) == status) {
                    Optional<Blueprint> forNeed = forNeed(need, buildings, blueprints, workplaces, adults, foodBalance);
                    if (forNeed.isPresent()) {
                        return forNeed.map(b -> new Decision(b, null, needReason(need, status)));
                    }
                }
            }
        }

        // 3) Trabalho: a comida base vem antes de crescer. Quem PRODUZ um insumo vem antes de quem
        //    o GASTA (pedido do usuário): sem trigo não sai pão, então o campo vem antes da padaria.
        Optional<Blueprint> work = missingWork(buildings, blueprints);
        if (work.isPresent()) {
            return work.map(b -> new Decision(b, null, REASON_WORK));
        }

        // 3b) Centro da vila (a praça).
        Optional<Blueprint> center = missingLevelOne(BuildingCategory.CENTER, buildings, blueprints);
        if (center.isPresent()) {
            return center.map(b -> new Decision(b, null, REASON_CENTER));
        }

        // 4) Melhorias: o prédio de nível mais baixo primeiro (sort é estável: empate = o mais antigo).
        List<Building> byLevel = buildings.stream()
                .sorted(Comparator.comparingInt(building -> BlueprintLibrary.get(building.blueprintId())
                        .map(Blueprint::level).orElse(Integer.MAX_VALUE)))
                .toList();
        for (Building building : byLevel) {
            Optional<Blueprint> next = BlueprintLibrary.get(building.blueprintId())
                    .map(Blueprint::upgrade)
                    .flatMap(upgrade -> BlueprintLibrary.get(upgrade.blueprintId()));
            if (next.isEmpty() || !canUpgrade.test(building)) {
                continue;
            }
            // Melhoria que aumenta as camas é crescimento: só se a comida cobrir as camas novas.
            int newBeds = bedsOf.applyAsInt(next.get().id()) - bedsOf.applyAsInt(building.blueprintId());
            if (newBeds > 0 && newBeds > room) {
                continue;
            }
            return Optional.of(new Decision(next.get(), building, REASON_UPGRADE));
        }

        // 5) Crescer: a casa de nível 1 com mais camas que a comida aguenta (empate: ordem alfabética).
        Optional<Blueprint> growth = blueprints.stream()
                .filter(b -> b.category() == BuildingCategory.HOUSE && b.level() == 1)
                .filter(b -> bedsOf.applyAsInt(b.id()) > 0 && bedsOf.applyAsInt(b.id()) <= room)
                .max(Comparator.comparingInt((Blueprint b) -> bedsOf.applyAsInt(b.id()))
                        .thenComparing(Blueprint::id, Comparator.reverseOrder()));
        if (growth.isPresent()) {
            return growth.map(b -> new Decision(b, null, REASON_GROWTH));
        }

        // 6) Enfeite.
        return missingLevelOne(BuildingCategory.DECORATION, buildings, blueprints)
                .map(b -> new Decision(b, null, REASON_DECORATION));
    }

    // ---- Regra 2: necessidades ----

    // Limite das correntes de insumos (trigo -> farinha -> pão...), caso um JSON faça um círculo.
    private static final int MAX_CHAIN = 4;

    // O que construir para atender a necessidade (vazio = construir não ajuda agora).
    private static Optional<Blueprint> forNeed(NeedType need, List<Building> buildings, Collection<Blueprint> blueprints,
                                               WorkplaceStatus workplaces, int adults, int foodBalance) {
        List<Building> providers = buildings.stream()
                .filter(building -> BlueprintLibrary.get(building.blueprintId())
                        .map(b -> b.provides() == need).orElse(false))
                .toList();
        if (providers.isEmpty()) {
            // Nenhum prédio atende: o de nível 1 que atende (empate: ordem alfabética).
            return blueprints.stream()
                    .filter(b -> b.provides() == need && b.level() == 1)
                    .min(Comparator.comparing(Blueprint::id))
                    .flatMap(target -> withInputs(target, buildings, blueprints, workplaces, 0));
        }
        // A vila já tem quem atende. Construir MAIS UM só ajuda se:
        //  - a comida não está sobrando (com saldo positivo, o estoque "baixo" enche sozinho com o tempo;
        //    ex.: 1 padeiro faz 4 pães, 3 moradores comem 3: +1 por dia);
        if (need == NeedType.FOOD && foodBalance > 0) {
            return Optional.empty();
        }
        //  - e tem um adulto SOBRANDO para trabalhar nele. O distribuidor põe 1 pessoa em cada local
        //    primeiro; com adultos <= locais, o local novo ficaria vazio (ou tiraria alguém de outro).
        if (adults <= workplaceCount(buildings)) {
            return Optional.empty();
        }
        return expand(providers, buildings, blueprints, workplaces, 0);
    }

    // Quantos locais de trabalho a vila tem (prontos e na fila).
    private static int workplaceCount(List<Building> buildings) {
        return (int) buildings.stream()
                .filter(building -> BlueprintLibrary.get(building.blueprintId())
                        .map(b -> b.workplace() != null).orElse(false))
                .count();
    }

    // A vila JÁ TEM locais que fazem a coisa (atendem à necessidade ou produzem o insumo):
    //  - algum com vaga livre -> nada (falta gente);
    //  - algum parado por falta de insumo -> mais um produtor desse insumo;
    //  - senão -> mais um local igual ao primeiro.
    private static Optional<Blueprint> expand(List<Building> existing, List<Building> buildings,
                                              Collection<Blueprint> blueprints, WorkplaceStatus workplaces, int depth) {
        if (existing.stream().anyMatch(building -> !workplaces.full(building))) {
            return Optional.empty();
        }
        for (Building building : existing) {
            if (workplaces.starved(building)) {
                for (String input : inputsOf(building)) {
                    Optional<Blueprint> producer = forItem(input, buildings, blueprints, workplaces, depth + 1);
                    if (producer.isPresent()) {
                        return producer;
                    }
                }
                return Optional.empty(); // o insumo já tem produtor com vaga: falta gente
            }
        }
        return levelOneOf(existing.getFirst(), blueprints)
                .flatMap(target -> withInputs(target, buildings, blueprints, workplaces, depth));
    }

    // O que construir para a vila ter (mais) "item": um local que produz o item.
    private static Optional<Blueprint> forItem(String item, List<Building> buildings, Collection<Blueprint> blueprints,
                                               WorkplaceStatus workplaces, int depth) {
        if (depth > MAX_CHAIN) {
            return Optional.empty();
        }
        List<Building> producers = buildings.stream()
                .filter(building -> outputsOf(building.blueprintId()).contains(item))
                .toList();
        if (producers.isEmpty()) {
            return blueprints.stream()
                    .filter(b -> b.level() == 1 && outputsOf(b.id()).contains(item))
                    .min(Comparator.comparing(Blueprint::id))
                    .flatMap(target -> withInputs(target, buildings, blueprints, workplaces, depth));
        }
        return expand(producers, buildings, blueprints, workplaces, depth);
    }

    // Antes de construir "target": se nenhuma receita dele tem os insumos produzidos na vila,
    // constrói primeiro um produtor do insumo que falta (o campo antes da padaria).
    private static Optional<Blueprint> withInputs(Blueprint target, List<Building> buildings,
                                                  Collection<Blueprint> blueprints, WorkplaceStatus workplaces, int depth) {
        Set<String> produced = producedBy(buildings);
        List<ProductionRecipe> recipes = target.workplace() == null ? List.of() : target.workplace().loadedRecipes();
        boolean canWork = recipes.isEmpty()
                || recipes.stream().anyMatch(recipe -> produced.containsAll(recipe.inputs().keySet()));
        if (!canWork) {
            for (String input : recipes.getFirst().inputs().keySet()) {
                if (!produced.contains(input)) {
                    Optional<Blueprint> producer = forItem(input, buildings, blueprints, workplaces, depth + 1);
                    if (producer.isPresent()) {
                        return producer;
                    }
                }
            }
        }
        return Optional.of(target);
    }

    // A planta de nível 1 da "família" do prédio (para construir mais um igual).
    private static Optional<Blueprint> levelOneOf(Building building, Collection<Blueprint> blueprints) {
        return blueprints.stream()
                .filter(b -> b.level() == 1 && sameFamily(building.blueprintId(), b.id()))
                .findFirst();
    }

    // O que as receitas do prédio produzem / gastam.
    private static Set<String> outputsOf(String blueprintId) {
        Set<String> outputs = new HashSet<>();
        BlueprintLibrary.get(blueprintId).map(Blueprint::workplace).ifPresent(workplace -> workplace.loadedRecipes()
                .forEach(recipe -> outputs.addAll(recipe.outputs().keySet())));
        return outputs;
    }

    private static Set<String> inputsOf(Building building) {
        Set<String> inputs = new HashSet<>();
        BlueprintLibrary.get(building.blueprintId()).map(Blueprint::workplace).ifPresent(workplace -> workplace
                .loadedRecipes().forEach(recipe -> inputs.addAll(recipe.inputs().keySet())));
        return inputs;
    }

    // Tudo o que os prédios da vila produzem (ex.: "minecraft:wheat").
    private static Set<String> producedBy(List<Building> buildings) {
        Set<String> produced = new HashSet<>();
        buildings.forEach(building -> produced.addAll(outputsOf(building.blueprintId())));
        return produced;
    }

    // ---- Regras 3 e 5 ----

    // O próximo prédio de TRABALHO (nível 1) que falta. Primeiro os que já podem trabalhar: todos os
    // insumos de alguma receita são produzidos por um prédio que a vila já tem (ou não gastam nada,
    // como o campo). Depois os que ainda dependem de algo que falta. Empate: ordem alfabética.
    private static Optional<Blueprint> missingWork(List<Building> buildings, Collection<Blueprint> blueprints) {
        Set<String> produced = producedBy(buildings);
        Predicate<Blueprint> ready = b -> b.workplace() == null || !b.workplace().produces()
                || b.workplace().loadedRecipes().stream()
                        .anyMatch(recipe -> produced.containsAll(recipe.inputs().keySet()));
        return blueprints.stream()
                .filter(b -> b.category() == BuildingCategory.WORK && b.level() == 1)
                .filter(b -> buildings.stream().noneMatch(building -> sameFamily(building.blueprintId(), b.id())))
                .min(Comparator.comparing((Blueprint b) -> !ready.test(b)) // false (pronto) vem antes
                        .thenComparing(Blueprint::id));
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
