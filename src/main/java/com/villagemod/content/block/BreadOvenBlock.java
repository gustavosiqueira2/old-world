package com.villagemod.content.block;

import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import org.jspecify.annotations.Nullable;

// Forno de Pão: um bloco de arenito com a boca de uma fornalha.
// Por enquanto é só decorativo. Na H5.2 ele vai ser o POSTO DE TRABALHO da padaria.
//
// Como a fornalha, ele tem FRENTE: estende HorizontalDirectionalBlock, que já traz a
// propriedade FACING (norte/sul/leste/oeste) e sabe girar/espelhar o bloco em estruturas.
public class BreadOvenBlock extends HorizontalDirectionalBlock {

    public BreadOvenBlock(Properties properties) {
        super(properties);
        // Estado padrão: virado para o norte.
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    // Diz ao jogo que este bloco tem a propriedade FACING.
    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    // Ao colocar, a frente fica virada para o jogador (o contrário da direção em que ele olha).
    @Override
    public @Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }
}
