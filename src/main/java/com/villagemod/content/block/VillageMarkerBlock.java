package com.villagemod.content.block;

import com.villagemod.core.village.VillageNames;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import org.jspecify.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

// O Marco da Vila: colocar este bloco funda uma vila.
// É a primeira classe de bloco própria do mod. Ela "estende" Block, ou seja, herda tudo de um
// bloco normal e só muda o que queremos: o que acontece ao colocar, clicar e quebrar.
public class VillageMarkerBlock extends Block {

    // Nome de cada vila, guardado pela posição do marco (dimensão + coordenadas).
    // ATENÇÃO: isto fica só na memória e é apagado ao sair do mundo. É de propósito por enquanto:
    // salvar de verdade no mundo é a H3.1 (SavedData).
    private static final Map<GlobalPos, String> VILLAGE_NAMES = new HashMap<>();

    public VillageMarkerBlock(Properties properties) {
        super(properties);
    }

    // Chamado quando alguém coloca o bloco.
    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);

        // Este método roda nos DOIS lados: no cliente (sua tela) e no servidor (que manda no mundo).
        // Os dados da vila são do servidor, então no cliente não fazemos nada.
        // Se não tivesse esse "if", cada vila sortearia dois nomes diferentes.
        if (!(level instanceof ServerLevel serverLevel)) {
            return;
        }

        String name = VillageNames.randomName(ThreadLocalRandom.current());
        VILLAGE_NAMES.put(GlobalPos.of(level.dimension(), pos), name);

        // Avisa todos os jogadores desta dimensão.
        broadcast(serverLevel, Component.translatable("message.villagemod.village_founded", name));
    }

    // Chamado quando alguém clica com o botão direito no bloco (sem item especial na mão).
    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!level.isClientSide()) {
            String name = VILLAGE_NAMES.get(GlobalPos.of(level.dimension(), pos));
            if (name == null) {
                // Acontece depois de fechar e abrir o jogo, porque o nome não é salvo ainda.
                player.sendSystemMessage(Component.translatable("message.villagemod.village_unknown"));
            } else {
                String coordinates = pos.getX() + ", " + pos.getY() + ", " + pos.getZ();
                player.sendSystemMessage(Component.translatable("message.villagemod.village_info", name, coordinates));
            }
        }
        // SUCCESS: o clique foi "usado" (o braço balança e o jogo não tenta colocar um bloco ali).
        return InteractionResult.SUCCESS;
    }

    // Chamado (só no servidor) quando o bloco some do mundo por qualquer motivo:
    // quebrado por um jogador, explosão, comando /setblock...
    @Override
    protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean movedByPiston) {
        super.affectNeighborsAfterRemoval(state, level, pos, movedByPiston);

        String name = VILLAGE_NAMES.remove(GlobalPos.of(level.dimension(), pos));
        if (name != null) {
            broadcast(level, Component.translatable("message.villagemod.village_abandoned", name));
        }
    }

    // Esquece todas as vilas. Chamado quando o mundo fecha (ver ModBlocks.initialize).
    // Sem isso, a memória continuaria valendo ao abrir OUTRO mundo, porque um campo
    // static dura enquanto o programa (o jogo) estiver aberto, não só enquanto o mundo estiver aberto.
    public static void forgetAllVillages() {
        VILLAGE_NAMES.clear();
    }

    // Manda uma mensagem no chat para todos os jogadores de uma dimensão.
    private static void broadcast(ServerLevel level, Component message) {
        level.players().forEach(player -> player.sendSystemMessage(message));
    }
}
