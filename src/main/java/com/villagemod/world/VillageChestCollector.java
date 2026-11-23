package com.villagemod.world;

import com.villagemod.core.village.BlockCoord;
import com.villagemod.core.village.Village;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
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
import java.util.List;

// Os baús da vila funcionam como uma CAIXA DE DOAÇÃO: de tempos em tempos, os itens que a vila
// sabe usar (veja ResourceValues) saem do baú e viram números no estoque abstrato.
// Itens que a vila não conhece ficam no baú.
public final class VillageChestCollector {
    private VillageChestCollector() {
    }

    // De quantos em quantos ticks recolhe (100 ticks = 5 segundos).
    private static final int INTERVAL = 100;

    public static void initialize() {
        // Evento do Fabric: roda no FIM de cada tick do servidor (20 vezes por segundo).
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (server.getTickCount() % INTERVAL == 0) {
                collectAll(server);
            }
        });
    }

    private static void collectAll(MinecraftServer server) {
        VillageSavedData villages = VillageSavedData.get(server);
        for (Village village : villages.all()) {
            ServerLevel level = server.getLevel(ResourceKey.create(Registries.DIMENSION, Identifier.parse(village.dimension())));
            if (level == null) {
                continue;
            }
            // Baús que sumiram (quebrados) vão para esta lista e são tirados da vila no fim.
            // Não dá para tirar DURANTE o for: mexer numa lista enquanto percorre ela dá erro no Java.
            List<BlockCoord> broken = new ArrayList<>();
            for (BlockCoord chest : village.chests()) {
                BlockPos pos = new BlockPos(chest.x(), chest.y(), chest.z());
                // Só mexe em baús de chunks carregados. Os outros esperam o jogador chegar perto.
                if (!level.isLoaded(pos)) {
                    continue;
                }
                BlockEntity blockEntity = level.getBlockEntity(pos);
                if (blockEntity instanceof Container container) {
                    collect(villages, village, container);
                } else {
                    broken.add(chest);
                }
            }
            broken.forEach(chest -> villages.removeChest(village, chest));
        }
    }

    // Tira do baú os itens que valem recurso e soma ao estoque.
    private static void collect(VillageSavedData villages, Village village, Container container) {
        boolean changed = false;
        for (int slot = 0; slot < container.getContainerSize(); slot++) {
            ItemStack stack = container.getItem(slot);
            var value = ResourceValues.valueOf(stack);
            if (value.isPresent()) {
                villages.addResource(village, value.get().type(), value.get().amount() * stack.getCount());
                container.setItem(slot, ItemStack.EMPTY);
                changed = true;
            }
        }
        if (changed) {
            container.setChanged(); // avisa o jogo que o conteúdo do baú mudou (para salvar)
        }
    }

    // Converte a dimensão do Minecraft para o texto que o core usa. Usado por quem marca baús.
    public static String dimensionId(Level level) {
        return level.dimension().identifier().toString();
    }
}
