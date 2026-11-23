package com.villagemod.client.datagen;

import com.villagemod.registry.ModBlocks;
import net.fabricmc.fabric.api.datagen.v1.FabricPackOutput;
import net.fabricmc.fabric.api.datagen.v1.provider.FabricBlockLootSubProvider;
import net.minecraft.core.HolderLookup;

import java.util.concurrent.CompletableFuture;

// Gera as loot tables: o que cada bloco dropa ao ser quebrado.
public class ModBlockLootProvider extends FabricBlockLootSubProvider {
    public ModBlockLootProvider(FabricPackOutput output, CompletableFuture<HolderLookup.Provider> registries) {
        super(output, registries);
    }

    @Override
    public void generate() {
        // dropSelf: o bloco dropa ele mesmo. Vem com a condição "sobrevive à explosão",
        // igual aos blocos comuns do jogo.
        dropSelf(ModBlocks.RUBY_BLOCK);
        dropSelf(ModBlocks.RUBY_BRICKS);
        dropSelf(ModBlocks.VILLAGE_MARKER);
        dropSelf(ModBlocks.BREAD_OVEN);
    }
}
