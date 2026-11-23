package com.villagemod.client.datagen;

import com.villagemod.registry.ModBlocks;
import net.fabricmc.fabric.api.client.datagen.v1.provider.FabricModelProvider;
import net.fabricmc.fabric.api.datagen.v1.FabricPackOutput;
import net.minecraft.client.data.models.BlockModelGenerators;
import net.minecraft.client.data.models.ItemModelGenerators;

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
    }

    @Override
    public void generateItemModels(ItemModelGenerators items) {
        // Itens que não são blocos (as moedas da H1.1, por exemplo) entram aqui.
    }
}
