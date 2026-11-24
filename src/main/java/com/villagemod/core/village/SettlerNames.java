package com.villagemod.core.village;

import java.util.List;
import java.util.random.RandomGenerator;

// Sorteia nomes de moradores. Java puro, como o VillageNames.
// Por enquanto (pedido do usuário), nomes do Egito antigo.
// No épico 8 cada cultura vai ter as próprias listas, lidas de JSON.
public final class SettlerNames {
    private SettlerNames() {
    }

    private static final List<String> MALE = List.of(
            "Ahmose", "Amenemhat", "Djehuty", "Hori", "Imhotep", "Kha", "Khaemwaset",
            "Menna", "Nakht", "Paneb", "Ramose", "Senenmut", "Sennedjem", "Userhat"
    );

    private static final List<String> FEMALE = List.of(
            "Ahhotep", "Baketamun", "Henuttawy", "Iset", "Merit", "Meritamun", "Mutnofret",
            "Nebet", "Nefertari", "Neferu", "Satiah", "Takhat", "Tiye", "Tuya"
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
