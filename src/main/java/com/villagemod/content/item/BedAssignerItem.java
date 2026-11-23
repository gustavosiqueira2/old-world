package com.villagemod.content.item;

import com.villagemod.content.entity.SettlerEntity;
import com.villagemod.registry.ModDataComponents;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.AbstractBedBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;

// Item de TESTE: liga uma cama a um morador.
// 1) Agache e clique numa cama: a posição dela fica guardada no item.
// 2) Clique num morador: a cama vira dele.
// (Precisa agachar porque, sem isso, clicar na cama tenta fazer VOCÊ dormir antes do item agir.)
// No épico 3 os moradores vão ganhar casa sozinhos, e este item deixa de ser necessário.
public class BedAssignerItem extends Item {

    public BedAssignerItem(Properties properties) {
        super(properties);
    }

    // Passo 1: clicar num bloco.
    @Override
    public InteractionResult useOn(UseOnContext context) {
        Level level = context.getLevel();
        BlockState state = level.getBlockState(context.getClickedPos());
        if (!(state.getBlock() instanceof AbstractBedBlock)) {
            return InteractionResult.PASS; // não é uma cama: o item não faz nada
        }

        // Uma cama ocupa 2 blocos (pé e cabeceira). Guardamos sempre a cabeceira,
        // que é a posição que o jogo usa para deitar.
        BlockPos headPos = context.getClickedPos();
        if (state.getValue(AbstractBedBlock.PART) == BedPart.FOOT) {
            headPos = headPos.relative(AbstractBedBlock.getConnectedDirection(state));
        }

        if (!level.isClientSide() && context.getPlayer() != null) {
            context.getItemInHand().set(ModDataComponents.SELECTED_BED, headPos);
            context.getPlayer().sendSystemMessage(Component.translatable("message.villagemod.bed_selected"));
        }
        return InteractionResult.SUCCESS;
    }

    // Passo 2: clicar numa entidade.
    @Override
    public InteractionResult interactLivingEntity(ItemStack stack, Player player, LivingEntity target, InteractionHand hand) {
        if (!(target instanceof SettlerEntity settler)) {
            return InteractionResult.PASS;
        }
        if (!player.level().isClientSide()) {
            BlockPos bed = stack.get(ModDataComponents.SELECTED_BED);
            if (bed == null) {
                player.sendSystemMessage(Component.translatable("message.villagemod.bed_none_selected"));
            } else {
                settler.assignBed(bed);
                stack.remove(ModDataComponents.SELECTED_BED); // pronto para marcar a próxima cama
                player.sendSystemMessage(Component.translatable("message.villagemod.bed_assigned", settler.getName()));
            }
        }
        return InteractionResult.SUCCESS;
    }
}
