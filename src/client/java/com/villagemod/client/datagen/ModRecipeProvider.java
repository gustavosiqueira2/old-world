package com.villagemod.client.datagen;

import com.villagemod.registry.ModItems;
import com.villagemod.registry.ModRegistry;
import net.fabricmc.fabric.api.datagen.v1.FabricPackOutput;
import net.fabricmc.fabric.api.datagen.v1.provider.FabricRecipeProvider;
import net.minecraft.advancements.Advancement;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.recipes.RecipeCategory;
import net.minecraft.data.recipes.RecipeProvider;
import net.minecraft.data.worldgen.BootstrapContext;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.crafting.Recipe;

import java.util.concurrent.CompletableFuture;

// Gera as receitas da mesa de trabalho.
public class ModRecipeProvider extends FabricRecipeProvider {
    public ModRecipeProvider(FabricPackOutput output, CompletableFuture<HolderLookup.Provider> registries) {
        super(output, registries);
    }

    @Override
    protected RecipeProvider createRecipeProvider(HolderLookup.Provider registries,
                                                  BootstrapContext<Recipe<?>> recipes,
                                                  BootstrapContext<Advancement> advancements) {
        // O Fabric pede um RecipeProvider do Minecraft. Criamos um aqui mesmo ("classe anônima"),
        // porque é dentro dele que ficam os métodos de ajuda: shaped, shapeless, has...
        return new RecipeProvider(recipes, advancements) {
            @Override
            public void buildRecipes() {
                // Troco das moedas: 9 de cobre <-> 1 de prata, 9 de prata <-> 1 de ouro.
                coinExchange(ModItems.COPPER_COIN, ModItems.SILVER_COIN);
                coinExchange(ModItems.SILVER_COIN, ModItems.GOLD_COIN);
            }

            // Cria as duas receitas entre uma moeda pequena e a de valor acima.
            private void coinExchange(Item small, Item big) {
                String smallName = itemName(small);
                String bigName = itemName(big);

                // Receita COM formato (shaped): a mesa inteira 3x3 cheia de moedas pequenas vira 1 grande.
                shaped(RecipeCategory.MISC, big)
                        .pattern("###")
                        .pattern("###")
                        .pattern("###")
                        .define('#', small)
                        // unlockedBy: o livro de receitas mostra esta receita quando o jogador pega a moeda.
                        .unlockedBy("has_" + smallName, has(small))
                        .save(output, recipeKey(bigName + "_from_" + smallName));

                // Receita SEM formato (shapeless): 1 moeda grande em qualquer lugar da mesa vira 9 pequenas.
                shapeless(RecipeCategory.MISC, small, 9)
                        .requires(big)
                        .unlockedBy("has_" + bigName, has(big))
                        .save(output, recipeKey(smallName + "_from_" + bigName));
            }
        };
    }

    // Cada receita precisa de um id próprio. Sem isso, "silver_coin" teria duas receitas
    // com o mesmo id (de cobre para prata e de ouro para prata) e o datagen daria erro.
    private static ResourceKey<Recipe<?>> recipeKey(String name) {
        return ResourceKey.create(Registries.RECIPE, ModRegistry.id(name));
    }

    // Pega o nome do item a partir do id: "villagemod:copper_coin" vira "copper_coin".
    private static String itemName(Item item) {
        return BuiltInRegistries.ITEM.getKey(item).getPath();
    }

    @Override
    public String getName() {
        return "Village Mod Recipes";
    }
}
