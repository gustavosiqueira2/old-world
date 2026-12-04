package com.oldworld.core.village;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.ToIntFunction;

// Os BUFFS de cada casa da vila (pedido do usuário): uma LISTA SEM REPETIDOS por casa.
// Um buff é o TIPO de prédio que alcança a casa (o id do bar, o id do mercado...), não o prédio em si:
// dois bares alcançando a mesma casa dão UM buff "bar" só. Ex.: casa 3 -> {bar, mercado}.
// Java puro: quem descobre quem alcança quem é o VillageBuffs (world), pelas ruas.
public final class HouseBuffs {

    // número da casa (Building.id) -> os buffs dela (Set = sem repetidos; TreeSet = sempre na mesma ordem).
    private final Map<Integer, Set<String>> byHouse = new LinkedHashMap<>();

    // A casa ganha o buff (se já tinha, nada muda).
    public void add(int houseId, String buff) {
        byHouse.computeIfAbsent(houseId, id -> new TreeSet<>()).add(buff);
    }

    // Os buffs de uma casa (vazio se nenhum).
    public Set<String> of(int houseId) {
        return Collections.unmodifiableSet(byHouse.getOrDefault(houseId, Set.of()));
    }

    public Map<Integer, Set<String>> all() {
        return Collections.unmodifiableMap(byHouse);
    }

    // A soma de um efeito em todas as casas: cada buff de cada casa vale "valueOf(buff)".
    // Ex.: felicidade = cada casa com o buff do bar soma 1.
    public int total(ToIntFunction<String> valueOf) {
        int total = 0;
        for (Set<String> buffs : byHouse.values()) {
            for (String buff : buffs) {
                total += valueOf.applyAsInt(buff);
            }
        }
        return total;
    }
}
