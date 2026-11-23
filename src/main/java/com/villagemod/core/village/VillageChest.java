package com.villagemod.core.village;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

// Um baú da vila: onde ele está e uma CÓPIA do que tem dentro. Java puro.
//
// Os itens de verdade continuam no baú (o jogador pode pegar quando quiser). A vila só guarda
// uma "foto" do conteúdo, atualizada quando o baú está carregado. Assim a vila sabe o que tem
// mesmo quando está longe do jogador e o baú não está carregado.
// Os itens são guardados pelo id em texto ("minecraft:oak_log"), para o core não depender do Minecraft.
public class VillageChest {
    private final BlockCoord pos;
    private Map<String, Integer> items;

    public VillageChest(BlockCoord pos, Map<String, Integer> items) {
        this.pos = pos;
        this.items = new LinkedHashMap<>(items);
    }

    public BlockCoord pos() {
        return pos;
    }

    public Map<String, Integer> items() {
        return Collections.unmodifiableMap(items);
    }

    // Troca a foto do conteúdo. Devolve true se mudou alguma coisa (para só salvar quando precisa).
    public boolean updateItems(Map<String, Integer> newItems) {
        if (items.equals(newItems)) {
            return false;
        }
        items = new LinkedHashMap<>(newItems);
        return true;
    }
}
