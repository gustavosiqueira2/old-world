package com.villagemod.world;

import com.villagemod.core.village.BlockCoord;
import com.villagemod.core.village.Village;
import com.villagemod.core.village.VillageChest;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

// Lê os baús da vila e guarda uma CÓPIA do conteúdo (sem tirar nada do baú).
// Os baús continuam sendo baús normais: o jogador põe e tira itens à vontade.
public final class VillageChestScanner {
    private VillageChestScanner() {
    }

    // De quantos em quantos ticks lê os baús (100 ticks = 5 segundos).
    private static final int INTERVAL = 100;

    public static void initialize() {
        // Evento do Fabric: roda no FIM de cada tick do servidor (20 vezes por segundo).
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (server.getTickCount() % INTERVAL == 0) {
                VillageSavedData.get(server).all().forEach(village -> scan(server, village));
            }
        });
    }

    // Lê agora os baús de uma vila. Também usado pelo /village info, para mostrar o conteúdo
    // atualizado na hora (sem esperar os 5 segundos).
    public static void scan(MinecraftServer server, Village village) {
        VillageSavedData villages = VillageSavedData.get(server);
        ServerLevel level = server.getLevel(ResourceKey.create(Registries.DIMENSION, Identifier.parse(village.dimension())));
        if (level == null) {
            return;
        }
        // Baús que sumiram (quebrados) vão para esta lista e são tirados da vila no fim.
        // Não dá para tirar DURANTE o for: mexer numa lista enquanto percorre ela dá erro no Java.
        List<BlockCoord> broken = new ArrayList<>();
        for (VillageChest chest : village.chests()) {
            BlockPos pos = new BlockPos(chest.pos().x(), chest.pos().y(), chest.pos().z());
            // Só lê baús de chunks carregados. Os outros ficam com a última cópia que a vila viu.
            if (!level.isLoaded(pos)) {
                continue;
            }
            BlockEntity blockEntity = level.getBlockEntity(pos);
            if (blockEntity instanceof Container container) {
                villages.updateChestItems(chest, readItems(container));
            } else {
                broken.add(chest.pos());
            }
        }
        broken.forEach(pos -> villages.removeChest(village, pos));
    }

    // Conta os itens de um inventário: {"minecraft:oak_log": 40, "minecraft:bread": 3}.
    private static Map<String, Integer> readItems(Container container) {
        Map<String, Integer> items = new LinkedHashMap<>();
        for (int slot = 0; slot < container.getContainerSize(); slot++) {
            ItemStack stack = container.getItem(slot);
            if (!stack.isEmpty()) {
                String id = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
                items.merge(id, stack.getCount(), Integer::sum);
            }
        }
        return items;
    }

    // Converte a dimensão do Minecraft para o texto que o core usa.
    public static String dimensionId(Level level) {
        return level.dimension().identifier().toString();
    }
}
