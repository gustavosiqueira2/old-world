package com.villagemod.core.village;

import java.util.List;
import java.util.random.RandomGenerator;

// Sorteia nomes de vila. Java puro: não usa nada do Fabric nem do Minecraft.
// Os nomes são inspirados em palavras de origem tupi (árvores, frutas e lugares do Brasil).
// No épico 8 cada cultura vai ter a sua própria lista, lida de um arquivo JSON.
public final class VillageNames {
    private VillageNames() {
    }

    private static final List<String> NAMES = List.of(
            "Jatobá", "Buriti", "Araçá", "Ipê", "Itaúna", "Pindorama",
            "Taquara", "Caraíba", "Jacarandá", "Guaraci", "Ibirá", "Juçara",
            "Aratuba", "Itapuã", "Mandacaru", "Cambuí"
    );

    // Recebe o gerador de números aleatórios de quem chama.
    // Assim esta classe não depende do "random" do Minecraft, e dá para testar com um gerador fixo.
    public static String randomName(RandomGenerator random) {
        return NAMES.get(random.nextInt(NAMES.size()));
    }
}
