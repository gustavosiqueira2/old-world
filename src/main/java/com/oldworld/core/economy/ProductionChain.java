package com.oldworld.core.economy;

import java.util.List;
import java.util.Optional;

// Uma CADEIA DE PRODUÇÃO (pedido do usuário): os prédios que, juntos, fazem um produto, na ordem
// em que a coisa é transformada. Ex.: Pão = Fazenda de Trigo (trigo) -> Padaria (pão).
// Java puro. Na barra de construção, a cadeia vira UM botão (o ícone do produto) no grupo Trabalho;
// clicar abre um painel com um botão por etapa, ligados por setas, e cada etapa coloca o prédio dela.
//
//  id    -> nome da cadeia, ex.: "bread" (tradução "screen.oldworld.build_menu.chain.bread")
//  icon  -> o item do botão da cadeia, ex.: "minecraft:bread"
//  steps -> as etapas, da matéria-prima ao produto final
//
// Por enquanto as cadeias ficam escritas aqui (só a do pão). Quando houver várias, dá para mudar para
// JSON em data/, como as plantas.
public record ProductionChain(String id, String icon, List<Step> steps) {

    // Uma etapa: o item que ela produz (o ícone do botão, ex.: trigo) e a planta que constrói.
    public record Step(String icon, String blueprintId) {
    }

    public ProductionChain {
        steps = List.copyOf(steps);
    }

    // Todas as cadeias, na ordem da barra.
    public static final List<ProductionChain> ALL = List.of(
            new ProductionChain("bread", "minecraft:bread", List.of(
                    new Step("minecraft:wheat", "oldworld:e_fac_wheat_main"),
                    new Step("minecraft:bread", "oldworld:e_fac_bread"))));

    // A planta faz parte desta cadeia?
    public boolean contains(String blueprintId) {
        return steps.stream().anyMatch(step -> step.blueprintId().equals(blueprintId));
    }

    // A planta faz parte de ALGUMA cadeia? (então ela só aparece dentro do painel da cadeia)
    public static boolean inAnyChain(String blueprintId) {
        return ALL.stream().anyMatch(chain -> chain.contains(blueprintId));
    }

    public static Optional<ProductionChain> byId(String id) {
        return ALL.stream().filter(chain -> chain.id().equals(id)).findFirst();
    }

    // Chave de tradução do nome: "bread" -> "screen.oldworld.build_menu.chain.bread".
    public String nameKey() {
        return "screen.oldworld.build_menu.chain." + id;
    }
}
