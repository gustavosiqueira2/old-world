package com.villagemod.registry;

import net.fabricmc.fabric.api.creativetab.v1.FabricCreativeModeTab;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;

// A aba própria do mod no modo criativo.
public final class ModCreativeTabs {
    private ModCreativeTabs() {
    }

    public static final ResourceKey<CreativeModeTab> MAIN_TAB_KEY =
            ResourceKey.create(Registries.CREATIVE_MODE_TAB, ModRegistry.id("main"));

    public static void initialize() {
        Registry.register(BuiltInRegistries.CREATIVE_MODE_TAB, MAIN_TAB_KEY, FabricCreativeModeTab.builder()
                // Nome da aba: vem da tradução "itemGroup.villagemod.main" (pt_br.json / en_us.json).
                .title(Component.translatable("itemGroup.villagemod.main"))
                // Ícone da aba: o Bloco de Rubi.
                .icon(() -> new ItemStack(ModBlocks.RUBY_BLOCK))
                // O que aparece dentro da aba, nesta ordem. Todo bloco ou item novo entra aqui.
                .displayItems((context, output) -> {
                    output.accept(ModBlocks.RUBY_BLOCK);
                    output.accept(ModBlocks.RUBY_BRICKS);
                    output.accept(ModBlocks.VILLAGE_MARKER);
                    output.accept(ModBlocks.BREAD_OVEN);
                    output.accept(ModItems.COPPER_COIN);
                    output.accept(ModItems.SILVER_COIN);
                    output.accept(ModItems.GOLD_COIN);
                    output.accept(ModItems.SETTLER_SPAWN_EGG);
                    output.accept(ModItems.BED_ASSIGNER);
                    output.accept(ModItems.CHEST_MARKER);
                })
                .build());
    }
}
