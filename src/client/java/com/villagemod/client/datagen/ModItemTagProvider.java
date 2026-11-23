package com.villagemod.client.datagen;

import com.villagemod.registry.ModTags;
import net.fabricmc.fabric.api.datagen.v1.FabricPackOutput;
import net.fabricmc.fabric.api.datagen.v1.provider.FabricTagsProvider;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

import java.util.concurrent.CompletableFuture;

// Gera as TAGS de itens do mod (data/villagemod/tags/item/*.json).
public class ModItemTagProvider extends FabricTagsProvider.ItemTagsProvider {
    public ModItemTagProvider(FabricPackOutput output, CompletableFuture<HolderLookup.Provider> registries) {
        super(output, registries);
    }

    @Override
    protected void addTags(HolderLookup.Provider registries) {
        // Comidas que a vila come (1 item = 1 refeição de 1 morador).
        builder(ModTags.VILLAGE_FOOD).add(
                key(Items.BREAD),
                key(Items.BAKED_POTATO),
                key(Items.APPLE),
                key(Items.CARROT),
                key(Items.BEETROOT),
                key(Items.MELON_SLICE),
                key(Items.SWEET_BERRIES),
                key(Items.GLOW_BERRIES),
                key(Items.COOKIE),
                key(Items.PUMPKIN_PIE),
                key(Items.DRIED_KELP),
                key(Items.COOKED_BEEF),
                key(Items.COOKED_PORKCHOP),
                key(Items.COOKED_CHICKEN),
                key(Items.COOKED_MUTTON),
                key(Items.COOKED_RABBIT),
                key(Items.COOKED_COD),
                key(Items.COOKED_SALMON));
    }

    // A tag guarda o ID do item ("minecraft:bread"), não o objeto: converte um no outro.
    private static ResourceKey<Item> key(Item item) {
        return BuiltInRegistries.ITEM.getResourceKey(item).orElseThrow();
    }
}
