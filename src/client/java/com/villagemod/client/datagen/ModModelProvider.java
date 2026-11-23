package com.villagemod.client.datagen;

import com.villagemod.registry.ModBlocks;
import com.villagemod.registry.ModItems;
import net.fabricmc.fabric.api.client.datagen.v1.provider.FabricModelProvider;
import net.fabricmc.fabric.api.datagen.v1.FabricPackOutput;
import net.minecraft.client.data.models.BlockModelGenerators;
import net.minecraft.client.data.models.ItemModelGenerators;
import net.minecraft.client.data.models.model.ModelTemplates;
import net.minecraft.client.data.models.model.TexturedModel;

// Gera os arquivos visuais: blockstate, modelo do bloco e client item (o modelo do item no inventário).
public class ModModelProvider extends FabricModelProvider {
    public ModModelProvider(FabricPackOutput output) {
        super(output);
    }

    @Override
    public void generateBlockStateModels(BlockModelGenerators blocks) {
        // "Cubo trivial" = o mesmo desenho nos 6 lados (modelo cube_all).
        // A textura usada é textures/block/<nome do bloco>.png.
        // Isso também cria o item do bloco, então não precisa fazer nada em generateItemModels.
        blocks.createTrivialCube(ModBlocks.RUBY_BLOCK);
        blocks.createTrivialCube(ModBlocks.RUBY_BRICKS);
        blocks.createTrivialCube(ModBlocks.VILLAGE_MARKER);
        // Bloco com frente, igual à fornalha (modelo "orientable"): usa as texturas
        // bread_oven_front, bread_oven_side e bread_oven_top, e gira conforme o FACING.
        blocks.createHorizontallyRotatedBlock(ModBlocks.BREAD_OVEN, TexturedModel.ORIENTABLE_ONLY_TOP);
    }

    @Override
    public void generateItemModels(ItemModelGenerators items) {
        // Itens que não são blocos. FLAT_ITEM = item "chato", desenhado como uma figura 2D
        // (igual a diamante, carvão etc.). A textura usada é textures/item/<nome do item>.png.
        items.generateFlatItem(ModItems.COPPER_COIN, ModelTemplates.FLAT_ITEM);
        items.generateFlatItem(ModItems.SILVER_COIN, ModelTemplates.FLAT_ITEM);
        items.generateFlatItem(ModItems.GOLD_COIN, ModelTemplates.FLAT_ITEM);
        items.generateFlatItem(ModItems.SETTLER_SPAWN_EGG, ModelTemplates.FLAT_ITEM);
        // FLAT_HANDHELD_ITEM: segurado como ferramenta (inclinado na mão), igual a um graveto.
        items.generateFlatItem(ModItems.BED_ASSIGNER, ModelTemplates.FLAT_HANDHELD_ITEM);
        items.generateFlatItem(ModItems.CHEST_MARKER, ModelTemplates.FLAT_HANDHELD_ITEM);
    }
}
