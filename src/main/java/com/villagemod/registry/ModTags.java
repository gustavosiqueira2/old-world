package com.villagemod.registry;

import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;

// TAGS do mod: listas de itens com um nome. O CONTEÚDO de cada lista é gerado pelo datagen
// (ModItemTagProvider) em data/villagemod/tags/item/<nome>.json. Um data pack pode aumentar a lista
// sem mexer no código (ex.: comidas de outro mod).
public final class ModTags {
    private ModTags() {
    }

    // O que a vila aceita como REFEIÇÃO (H5.1): cada item = 1 refeição de 1 morador.
    // Só comidas "de verdade": nada que faz mal (carne podre), que deixa tigela, ou caro demais (maçã dourada).
    public static final TagKey<Item> VILLAGE_FOOD = TagKey.create(Registries.ITEM, ModRegistry.id("village_food"));
}
