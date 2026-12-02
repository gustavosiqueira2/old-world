package com.oldworld.content.block;

import com.oldworld.core.village.BlockCoord;
import com.oldworld.core.village.Village;
import com.oldworld.core.village.VillageNames;
import com.oldworld.debug.VillageDebug;
import com.oldworld.network.OpenVillageViewPayload;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import com.oldworld.world.VillageSavedData;
import com.oldworld.core.construction.Blueprint;
import com.oldworld.core.construction.BlueprintLibrary;
import com.oldworld.world.VillagePlanner;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.ThreadLocalRandom;

// O Marco da Vila: colocar este bloco funda uma vila.
// É uma classe de bloco própria: ela "estende" Block, ou seja, herda tudo de um bloco
// normal e só muda o que queremos: o que acontece ao colocar, clicar e quebrar.
// As vilas ficam salvas no mundo pelo VillageSavedData (H3.1).
public class VillageMarkerBlock extends Block {

    public VillageMarkerBlock(Properties properties) {
        super(properties);
    }

    // Chamado quando alguém coloca o bloco.
    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);

        // Este método roda nos DOIS lados: no cliente (sua tela) e no servidor (que manda no mundo).
        // Os dados da vila são do servidor, então no cliente não fazemos nada.
        if (!(level instanceof ServerLevel serverLevel)) {
            return;
        }

        // Nome que nenhuma outra vila do mundo tem.
        String name = VillageNames.uniqueName(ThreadLocalRandom.current(),
                villages(serverLevel).all().stream().map(Village::name).toList());
        Village village = villages(serverLevel).found(name, dimensionId(serverLevel), pos.getX(), pos.getY(), pos.getZ());

        // O primeiro baú da vila, em cima do marco, já ligado a ela.
        BlockPos chestPos = placeVillageChest(serverLevel, village, pos, placer);

        // Ninguém nasce: o marco já traz os "iniciantes" como WORKFORCE (Village.FOUNDING_WORKFORCE,
        // posto pelo VillageManager.found).

        // Material inicial: o bastante para as primeiras obras (campo, padaria, praça e mina).
        giveStarterMaterial(serverLevel, village);

        VillageDebug.refresh(serverLevel.getServer()); // atualiza o desenho de quem está com o debug ligado

        // Avisa todos os jogadores desta dimensão.
        broadcast(serverLevel, Component.translatable("message.oldworld.village_founded", name));

        // Se a vila constrói sozinha (desligado por padrão), já escolhe as primeiras obras (sem esperar os
        // 30 segundos do planejador); com o material inicial, elas começam juntas. Desligado, o plan não faz nada.
        VillagePlanner.plan(serverLevel.getServer(), village);
    }

    // Coloca um baú no bloco de cima do marco e liga ele à vila.
    // Se o espaço estiver ocupado (por exemplo, o marco foi colocado embaixo de um teto), não coloca.
    // Devolve a posição do baú, ou null se não deu para colocar.
    @Nullable
    private static BlockPos placeVillageChest(ServerLevel level, Village village, BlockPos marker, @Nullable LivingEntity placer) {
        BlockPos chestPos = marker.above();
        if (!level.getBlockState(chestPos).canBeReplaced()) {
            return null;
        }
        BlockState chest = Blocks.CHEST.defaultBlockState();
        if (placer != null) {
            // A frente do baú (a fechadura) fica virada para quem colocou o marco.
            chest = chest.setValue(ChestBlock.FACING, placer.getDirection().getOpposite());
        }
        level.setBlockAndUpdate(chestPos, chest);
        villages(level).addChest(village, new BlockCoord(chestPos.getX(), chestPos.getY(), chestPos.getZ()));
        return chestPos;
    }

    // Plantas que SEMPRE entram no kit inicial, além da primeira casa (pedido do usuário).
    // campo de trigo, padaria e a praça
    // A mina entra também: ela é quem produz o material de construção (sem ela a vila não teria como pagar
    // obra nenhuma depois da fundação).
    private static final List<String> STARTER_BLUEPRINTS = List.of("oldworld:e_fac_wheat_main", "oldworld:e_fac_bread",
            "oldworld:e_center_main_1", "oldworld:e_fac_material");

    // MATERIAL INICIAL: a vila nasce com o material de construção das plantas da lista STARTER_BLUEPRINTS
    // (o campo de trigo, a padaria, a praça e a mina). Antes entrava também a primeira casa (para os
    // moradores dormirem); com o workforce não precisa mais. O material é um número da vila (não vai para o baú).
    private static void giveStarterMaterial(ServerLevel level, Village village) {
        int material = STARTER_BLUEPRINTS.stream()
                .mapToInt(id -> BlueprintLibrary.get(id).map(Blueprint::material).orElse(0))
                .sum();
        villages(level).addMaterial(village, material);
    }

    // Chamado quando alguém clica com o botão direito no bloco (sem item especial na mão).
    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (level instanceof ServerLevel serverLevel) {
            Optional<Village> village = villages(serverLevel)
                    .findByMarker(dimensionId(serverLevel), pos.getX(), pos.getY(), pos.getZ());
            if (village.isEmpty()) {
                // Pode acontecer com marcos colocados antes da H3.1 (quando as vilas não eram salvas),
                // ou colocados com comando (/setblock não chama o setPlacedBy).
                player.sendSystemMessage(Component.translatable("message.oldworld.village_unknown"));
            } else if (player instanceof ServerPlayer serverPlayer) {
                // Pede ao cliente do jogador para abrir a visão isométrica desta vila.
                // (O servidor não pode mexer na câmera: ela só existe no cliente. Por isso o pacote.)
                ServerPlayNetworking.send(serverPlayer, OpenVillageViewPayload.of(village.get()));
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

        villages(level).abandonByMarker(dimensionId(level), pos.getX(), pos.getY(), pos.getZ())
                .ifPresent(village -> {
                    broadcast(level, Component.translatable("message.oldworld.village_abandoned", village.name()));
                    VillageDebug.refresh(level.getServer());
                });
    }

    private static VillageSavedData villages(ServerLevel level) {
        return VillageSavedData.get(level.getServer());
    }

    // A dimensão como texto ("minecraft:overworld"), que é como o core guarda.
    private static String dimensionId(ServerLevel level) {
        return level.dimension().identifier().toString();
    }

    // Manda uma mensagem no chat para todos os jogadores de uma dimensão.
    private static void broadcast(ServerLevel level, Component message) {
        level.players().forEach(player -> player.sendSystemMessage(message));
    }
}
