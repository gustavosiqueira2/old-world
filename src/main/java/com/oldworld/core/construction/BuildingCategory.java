package com.oldworld.core.construction;

import java.util.Optional;

// Para que serve um prédio. Java puro.
// A ordem aqui é a ordem de importância quando a vila escolhe o que construir (veja BuildingPlanner):
// primeiro CASA (se faltar cama), depois TRABALHO, por último ENFEITE.
//
// "namePrefix" (H6.1) = a FUNÇÃO no nome da planta, que segue o padrão (cultura)_(função)_(nome):
// "e_house_1" -> casa, "e_fac_bread" -> trabalho, "e_strut_market" -> estrutura.
// null = a categoria ainda não tem função no nome (enfeite: ainda não existe nenhuma planta assim).
public enum BuildingCategory {
    HOUSE("house", "house"),
    WORK("work", "fac"),
    // ESTRUTURAS (ex.: o mercado): no futuro vão dar BUFFS para os outros prédios. Por enquanto só o jogador
    // constrói (pelo menu); o planejador da vila ainda não escolhe nenhuma.
    STRUT("strut", "strut"),
    // ARMAZÉM: onde a vila guarda as coisas (por enquanto só o prédio; o planejador da vila não escolhe).
    STORAGE("storage", "storage"),
    // CENTRO DA VILA: nasce junto com a vila ao colocar o Marco (StarterVillage). Não aparece no menu de
    // construção e o planejador da vila não escolhe (um centro por vila, sempre em volta do marco).
    CENTER("center", "center"),
    DECORATION("decoration", null);

    private final String id;
    private final String namePrefix;

    BuildingCategory(String id, String namePrefix) {
        this.id = id;
        this.namePrefix = namePrefix;
    }

    // A função no nome da planta ("fac" para trabalho), ou null.
    public String namePrefix() {
        return namePrefix;
    }

    // A categoria de uma função do nome: "fac" -> WORK. Vazio se a função não existe.
    public static Optional<BuildingCategory> fromNamePrefix(String prefix) {
        for (BuildingCategory category : values()) {
            if (prefix.equals(category.namePrefix)) {
                return Optional.of(category);
            }
        }
        return Optional.empty();
    }

    // Texto usado no JSON da planta: "category": "house".
    public String id() {
        return id;
    }

    public static Optional<BuildingCategory> fromId(String id) {
        for (BuildingCategory category : values()) {
            if (category.id.equals(id)) {
                return Optional.of(category);
            }
        }
        return Optional.empty();
    }
}
