package com.villagemod.core.village;

import java.util.List;
import java.util.random.RandomGenerator;

// Sorteia nomes de moradores. Java puro, como o VillageNames.
// Mistura nomes de origem tupi e nomes comuns do Brasil colonial.
// No épico 8 cada cultura vai ter as próprias listas, lidas de JSON.
public final class SettlerNames {
    private SettlerNames() {
    }

    private static final List<String> MALE = List.of(
            "Raoni", "Iberê", "Ubiratã", "Jurandir", "Moacir", "Caíque", "Tibiriçá",
            "Bento", "Joaquim", "Severino", "Sebastião", "Inácio", "Tomé", "Damião"
    );

    private static final List<String> FEMALE = List.of(
            "Iara", "Jaci", "Moema", "Potira", "Maiara", "Inaiá", "Jandira",
            "Luzia", "Benedita", "Rosa", "Joana", "Francisca", "Ana", "Teresa"
    );

    public static String randomName(SettlerKind kind, RandomGenerator random) {
        List<String> names = switch (kind) {
            case MAN -> MALE;
            case WOMAN -> FEMALE;
            // Criança: pode ter nome de menino ou de menina.
            case CHILD -> random.nextBoolean() ? MALE : FEMALE;
        };
        return names.get(random.nextInt(names.size()));
    }
}
