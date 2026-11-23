package com.villagemod.client.datagen;

import com.villagemod.registry.ModBlocks;
import com.villagemod.registry.ModCreativeTabs;
import com.villagemod.registry.ModItems;
import net.fabricmc.fabric.api.datagen.v1.FabricPackOutput;
import net.fabricmc.fabric.api.datagen.v1.provider.FabricLanguageProvider;
import net.minecraft.core.HolderLookup;

import java.util.concurrent.CompletableFuture;

// Gera os arquivos de tradução. Cada idioma é uma classe pequena aqui dentro.
// Regra do projeto: toda tradução nova entra nos DOIS idiomas.
public final class ModLanguageProvider {
    private ModLanguageProvider() {
    }

    // en_us.json (inglês, o idioma padrão do jogo)
    public static class English extends FabricLanguageProvider {
        public English(FabricPackOutput output, CompletableFuture<HolderLookup.Provider> registries) {
            super(output, "en_us", registries);
        }

        @Override
        public void generateTranslations(HolderLookup.Provider registries, TranslationBuilder translations) {
            translations.add(ModBlocks.RUBY_BLOCK, "Ruby Block");
            translations.add(ModBlocks.RUBY_BRICKS, "Ruby Bricks");
            translations.addCreativeModeTab(ModCreativeTabs.MAIN_TAB_KEY, "Village Mod");
            translations.add(ModItems.COPPER_COIN, "Copper Coin");
            translations.add(ModItems.SILVER_COIN, "Silver Coin");
            translations.add(ModItems.GOLD_COIN, "Gold Coin");
        }
    }

    // pt_br.json (português do Brasil)
    public static class Portuguese extends FabricLanguageProvider {
        public Portuguese(FabricPackOutput output, CompletableFuture<HolderLookup.Provider> registries) {
            super(output, "pt_br", registries);
        }

        @Override
        public void generateTranslations(HolderLookup.Provider registries, TranslationBuilder translations) {
            translations.add(ModBlocks.RUBY_BLOCK, "Bloco de Rubi");
            translations.add(ModBlocks.RUBY_BRICKS, "Tijolos de Rubi");
            translations.addCreativeModeTab(ModCreativeTabs.MAIN_TAB_KEY, "Mod de Vilas");
            translations.add(ModItems.COPPER_COIN, "Moeda de Cobre");
            translations.add(ModItems.SILVER_COIN, "Moeda de Prata");
            translations.add(ModItems.GOLD_COIN, "Moeda de Ouro");
        }
    }
}
