package com.villagemod.content.item;

import com.villagemod.core.village.BlockCoord;
import com.villagemod.core.village.Village;
import com.villagemod.world.VillageChestCollector;
import com.villagemod.world.VillageSavedData;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.UseOnContext;

import java.util.Optional;

// Item de TESTE: marca (ou desmarca) um baú como "baú da vila".
// Agache e clique num baú (ou barril) que esteja dentro do raio de uma vila.
// (Precisa agachar porque, sem isso, clicar no baú abre o baú antes do item agir.)
public class ChestMarkerItem extends Item {

    public ChestMarkerItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        BlockPos pos = context.getClickedPos();
        // Container = qualquer bloco com inventário de itens (baú, barril...).
        if (!(context.getLevel().getBlockEntity(pos) instanceof Container)) {
            return InteractionResult.PASS;
        }
        Player player = context.getPlayer();
        if (context.getLevel() instanceof ServerLevel level && player != null) {
            VillageSavedData villages = VillageSavedData.get(level.getServer());
            Optional<Village> village = villages.findContaining(VillageChestCollector.dimensionId(level), pos.getX(), pos.getZ());
            if (village.isEmpty()) {
                player.sendSystemMessage(Component.translatable("message.villagemod.chest_outside_village"));
            } else {
                boolean marked = villages.toggleChest(village.get(), new BlockCoord(pos.getX(), pos.getY(), pos.getZ()));
                player.sendSystemMessage(Component.translatable(marked
                        ? "message.villagemod.chest_marked"
                        : "message.villagemod.chest_unmarked", village.get().name()));
            }
        }
        return InteractionResult.SUCCESS;
    }
}
