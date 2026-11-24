package com.villagemod.world;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import org.jspecify.annotations.Nullable;

import java.util.Optional;

// Qual ITEM o construtor gasta para colocar cada bloco, e como tratar blocos de DUAS PARTES.
public final class BuildMaterials {
    private BuildMaterials() {
    }

    // Devolve o item necessário, ou vazio se o bloco sai "de graça":
    //  - ar e blocos sem item (ex.: água);
//  - plantações (trigo...), que já vêm plantadas;
    //  - a metade "secundária" de blocos de duas partes (veja isPrimaryHalf): o item é gasto
    //    uma vez só, na metade principal.
    public static Optional<Item> requiredItem(BlockState state) {
        if (state.isAir() || !isPrimaryHalf(state)) {
            return Optional.empty();
        }
        // H5.4 (decisão do usuário): a plantação já vem plantada de graça (não pede sementes),
        // e a terra arada gasta TERRA comum (terra arada não tem item no survival).
        if (state.getBlock() instanceof CropBlock) {
            return Optional.empty();
        }
        if (state.is(Blocks.FARMLAND)) {
            return Optional.of(Items.DIRT);
        }
        // asItem: o item que coloca este bloco (tocha de parede -> tocha, por exemplo).
        Item item = state.getBlock().asItem();
        return item == Items.AIR ? Optional.empty() : Optional.of(item);
    }

    // É a metade PRINCIPAL? A de baixo (porta, flor alta) ou o pé (cama). Blocos de uma parte só
    // também contam como principais.
    public static boolean isPrimaryHalf(BlockState state) {
        if (state.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)) {
            return state.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.LOWER;
        }
        if (state.hasProperty(BlockStateProperties.BED_PART)) {
            return state.getValue(BlockStateProperties.BED_PART) == BedPart.FOOT;
        }
        return true;
    }

    // Onde fica a OUTRA metade de um bloco de duas partes, em relação a esta (ou null se o bloco
    // tem uma parte só):
    //  - porta, flor alta: logo acima (metade de baixo) ou logo abaixo (metade de cima);
    //  - cama: o pé aponta para a cabeceira na direção "facing" da cama.
    @Nullable
    public static BlockPos partnerOffset(BlockState state) {
        if (state.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)) {
            return state.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.LOWER
                    ? BlockPos.ZERO.above() : BlockPos.ZERO.below();
        }
        if (state.hasProperty(BlockStateProperties.BED_PART) && state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
            Direction facing = state.getValue(BlockStateProperties.HORIZONTAL_FACING);
            return state.getValue(BlockStateProperties.BED_PART) == BedPart.FOOT
                    ? BlockPos.ZERO.relative(facing) : BlockPos.ZERO.relative(facing.getOpposite());
        }
        return null;
    }
}
