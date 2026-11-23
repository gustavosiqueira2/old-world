package com.villagemod.world;

import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;

import java.util.Optional;

// Qual ITEM o construtor gasta para colocar cada bloco.
public final class BuildMaterials {
    private BuildMaterials() {
    }

    // Devolve o item necessário, ou vazio se o bloco sai "de graça":
    //  - ar e blocos sem item;
    //  - a metade de CIMA de blocos de dois andares (porta, flor alta): o item é gasto só na de baixo;
    //  - a cabeceira da cama: o item é gasto só no pé.
    public static Optional<Item> requiredItem(BlockState state) {
        if (state.isAir()) {
            return Optional.empty();
        }
        if (state.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)
                && state.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.UPPER) {
            return Optional.empty();
        }
        if (state.hasProperty(BlockStateProperties.BED_PART)
                && state.getValue(BlockStateProperties.BED_PART) == BedPart.HEAD) {
            return Optional.empty();
        }
        // asItem: o item que coloca este bloco (tocha de parede -> tocha, por exemplo).
        Item item = state.getBlock().asItem();
        return item == Items.AIR ? Optional.empty() : Optional.of(item);
    }
}
