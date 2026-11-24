package com.villagemod.core.construction;

import java.util.Optional;

// Para que serve um prédio. Java puro.
// A ordem aqui é a ordem de importância quando a vila escolhe o que construir (veja BuildingPlanner):
// primeiro CASA (se faltar cama), depois TRABALHO, depois CENTRO (praça), por último ENFEITE.
public enum BuildingCategory {
    HOUSE("house"),
    WORK("work"),
    // Prédios do centro da vila (a praça). Vêm logo depois dos de trabalho e ANTES das melhorias.
    CENTER("center"),
    DECORATION("decoration");

    private final String id;

    BuildingCategory(String id) {
        this.id = id;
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
