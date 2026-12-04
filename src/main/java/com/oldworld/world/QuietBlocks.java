package com.oldworld.world;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LevelEvent;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;

// Trocar blocos SEM soltar itens no chão (obras, construção instantânea, pincel, ruas).
//
// Por que não basta o setBlock/destroyBlock normal? Ao trocar um bloco, o jogo avisa os VIZINHOS ("o bloco
// ao seu lado mudou"). A outra metade de uma cama ou de uma porta recebe o aviso, vê que perdeu a parceira
// e se QUEBRA sozinha, soltando o item. A flag "não soltar item" (UPDATE_SUPPRESS_DROPS) não passa para os
// vizinhos (o jogo tira ela antes de avisar), então ela não resolve.
// UPDATE_KNOWN_SHAPE = "não avise os vizinhos": nada se quebra sozinho, e quem cuida da outra metade é a
// própria obra (ela limpa e coloca as duas metades).
public final class QuietBlocks {
    private QuietBlocks() {
    }

    // UPDATE_CLIENTS: os jogadores veem a troca. UPDATE_KNOWN_SHAPE: os vizinhos não são avisados.
    public static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;

    public static void set(ServerLevel level, BlockPos pos, BlockState state) {
        level.setBlock(pos, state, FLAGS);
    }

    // Quebra o bloco com partículas e som, mas sem soltar item (nem fazer a vizinhança se quebrar).
    // Bloco com água dentro (ex.: escada na água) deixa a água no lugar, como o destroyBlock do jogo.
    // Bloco de DUAS metades em pé (porta, grama alta, flor alta): a outra metade sai junto (sem o aviso aos
    // vizinhos, ela ficaria flutuando).
    public static void breakBlock(ServerLevel level, BlockPos pos) {
        BlockState old = level.getBlockState(pos);
        if (old.isAir()) {
            return;
        }
        level.levelEvent(LevelEvent.PARTICLES_AND_SOUND_DESTROY_BLOCK, pos, Block.getId(old));
        set(level, pos, old.getFluidState().createLegacyBlock());
        if (old.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)) {
            BlockPos other = old.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.LOWER
                    ? pos.above() : pos.below();
            BlockState partner = level.getBlockState(other);
            if (partner.is(old.getBlock())) {
                set(level, other, partner.getFluidState().createLegacyBlock());
            }
        }
    }
}
