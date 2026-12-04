package com.oldworld.world;

import com.oldworld.core.village.Village;
import com.oldworld.core.village.VillageChest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

// Mexe nos ITENS da vila: o ESTOQUE EM MEMÓRIA (Village.storage, sem baú no mundo) e os baús DE VERDADE que o
// jogador marcou (os itens reais, não a cópia do VillageChestScanner; só baús de chunks carregados).
// Regra: a produção GUARDA sempre no estoque em memória; contar e tirar olham o estoque primeiro e depois os
// baús (assim o jogador ainda pode dar comida à vila pondo num baú marcado).
public final class VillageChests {
    private VillageChests() {
    }

    // Um baú carregado: a posição e o inventário dele.
    public record LoadedChest(BlockPos pos, Container container) {
    }

    // O primeiro baú da vila que tem pelo menos um "item". null se nenhum tem.
    @Nullable
    public static LoadedChest findWith(ServerLevel level, Village village, Item item) {
        for (VillageChest chest : village.chests()) {
            LoadedChest loaded = load(level, chest);
            if (loaded != null && count(loaded.container(), item) > 0) {
                return loaded;
            }
        }
        return null;
    }

    // O primeiro baú da vila com algum espaço livre (para guardar sobras). null se nenhum tem.
    @Nullable
    public static LoadedChest findWithSpace(ServerLevel level, Village village) {
        for (VillageChest chest : village.chests()) {
            LoadedChest loaded = load(level, chest);
            if (loaded != null && hasSpace(loaded.container())) {
                return loaded;
            }
        }
        return null;
    }

    // Quanto de cada item existe somando todos os baús carregados da vila.
    public static Map<Item, Integer> totals(ServerLevel level, Village village) {
        Map<Item, Integer> totals = new HashMap<>();
        for (VillageChest chest : village.chests()) {
            LoadedChest loaded = load(level, chest);
            if (loaded == null) {
                continue;
            }
            for (int slot = 0; slot < loaded.container().getContainerSize(); slot++) {
                ItemStack stack = loaded.container().getItem(slot);
                if (!stack.isEmpty()) {
                    totals.merge(stack.getItem(), stack.getCount(), Integer::sum);
                }
            }
        }
        return totals;
    }

    // Quantos itens que passam no teste "matches" existem nos baús carregados da vila
    // (ex.: todas as comidas, de qualquer tipo).
    public static int count(ServerLevel level, Village village, Predicate<ItemStack> matches) {
        int total = 0;
        for (Map.Entry<String, Integer> entry : village.storage().entrySet()) {
            Item item = itemOf(entry.getKey());
            if (item != null && matches.test(new ItemStack(item))) {
                total += entry.getValue();
            }
        }
        for (VillageChest chest : village.chests()) {
            LoadedChest loaded = load(level, chest);
            if (loaded == null) {
                continue;
            }
            for (int slot = 0; slot < loaded.container().getContainerSize(); slot++) {
                ItemStack stack = loaded.container().getItem(slot);
                if (!stack.isEmpty() && matches.test(stack)) {
                    total += stack.getCount();
                }
            }
        }
        return total;
    }

    // Tira até "amount" itens que passam no teste, de qualquer tipo, dos baús carregados da vila
    // (na ordem dos baús e dos slots). Devolve quantos tirou.
    public static int takeMatching(ServerLevel level, Village village, Predicate<ItemStack> matches, int amount) {
        int taken = 0;
        // 1) Do estoque em memória (cópia da lista: tirar muda o mapa).
        VillageSavedData villages = VillageSavedData.get(level.getServer());
        for (Map.Entry<String, Integer> entry : List.copyOf(village.storage().entrySet())) {
            Item item = itemOf(entry.getKey());
            if (taken < amount && item != null && matches.test(new ItemStack(item))) {
                int n = Math.min(entry.getValue(), amount - taken);
                villages.changeStorage(village, entry.getKey(), -n);
                taken += n;
            }
        }
        // 2) Dos baús marcados.
        for (VillageChest chest : village.chests()) {
            LoadedChest loaded = load(level, chest);
            if (loaded == null) {
                continue;
            }
            int before = taken;
            for (int slot = 0; slot < loaded.container().getContainerSize() && taken < amount; slot++) {
                ItemStack stack = loaded.container().getItem(slot);
                if (!stack.isEmpty() && matches.test(stack)) {
                    int n = Math.min(stack.getCount(), amount - taken);
                    stack.shrink(n);
                    taken += n;
                }
            }
            if (taken > before) {
                loaded.container().setChanged();
            }
            if (taken >= amount) {
                break;
            }
        }
        return taken;
    }

    // Tira até "amount" unidades de "item" do baú. Devolve quantas tirou.
    public static int take(Container container, Item item, int amount) {
        int taken = 0;
        for (int slot = 0; slot < container.getContainerSize() && taken < amount; slot++) {
            ItemStack stack = container.getItem(slot);
            if (stack.is(item)) {
                int n = Math.min(stack.getCount(), amount - taken);
                stack.shrink(n); // diminui a pilha que está no baú
                taken += n;
            }
        }
        if (taken > 0) {
            container.setChanged(); // avisa o jogo para salvar o baú
        }
        return taken;
    }

    // Guarda "amount" unidades de "item" no ESTOQUE EM MEMÓRIA da vila (usado pela produção dos locais de
    // trabalho, H5.2). Não tem limite de espaço aqui: quem limita é o estoque da vila (VillageStock, armazéns).
    // Devolve quantas guardou (todas).
    public static int putInVillage(ServerLevel level, Village village, Item item, int amount) {
        VillageSavedData.get(level.getServer()).changeStorage(village, BuiltInRegistries.ITEM.getKey(item).toString(),
                amount);
        return amount;
    }

    // Guarda até "amount" unidades de "item" no baú (completa pilhas iguais, depois usa espaços vazios).
    // Devolve quantas guardou.
    public static int put(Container container, Item item, int amount) {
        int stored = 0;
        // 1) Completa pilhas que já são desse item.
        for (int slot = 0; slot < container.getContainerSize() && stored < amount; slot++) {
            ItemStack stack = container.getItem(slot);
            if (stack.is(item) && stack.getCount() < stack.getMaxStackSize()) {
                int n = Math.min(stack.getMaxStackSize() - stack.getCount(), amount - stored);
                stack.grow(n);
                stored += n;
            }
        }
        // 2) Usa espaços vazios.
        for (int slot = 0; slot < container.getContainerSize() && stored < amount; slot++) {
            if (container.getItem(slot).isEmpty()) {
                ItemStack newStack = new ItemStack(item);
                int n = Math.min(newStack.getMaxStackSize(), amount - stored);
                newStack.setCount(n);
                container.setItem(slot, newStack);
                stored += n;
            }
        }
        if (stored > 0) {
            container.setChanged();
        }
        return stored;
    }

    private static int count(Container container, Item item) {
        int total = 0;
        for (int slot = 0; slot < container.getContainerSize(); slot++) {
            ItemStack stack = container.getItem(slot);
            if (stack.is(item)) {
                total += stack.getCount();
            }
        }
        return total;
    }

    // Quantas unidades de "item" ainda cabem na vila. A produção guarda no estoque em memória, que não enche
    // (o limite é o do VillageStock, conferido antes): sempre cabe.
    public static int roomFor(ServerLevel level, Village village, Item item) {
        return Integer.MAX_VALUE;
    }

    // O item de um id ("minecraft:bread"); null se não existe (item de um mod que saiu).
    @Nullable
    private static Item itemOf(String id) {
        Identifier key = Identifier.tryParse(id);
        return key == null ? null : BuiltInRegistries.ITEM.getOptional(key).orElse(null);
    }

    private static boolean hasSpace(Container container) {
        for (int slot = 0; slot < container.getContainerSize(); slot++) {
            ItemStack stack = container.getItem(slot);
            if (stack.isEmpty() || stack.getCount() < stack.getMaxStackSize()) {
                return true;
            }
        }
        return false;
    }

    @Nullable
    private static LoadedChest load(ServerLevel level, VillageChest chest) {
        BlockPos pos = new BlockPos(chest.pos().x(), chest.pos().y(), chest.pos().z());
        if (!level.isLoaded(pos)) {
            return null;
        }
        return level.getBlockEntity(pos) instanceof Container container ? new LoadedChest(pos, container) : null;
    }
}
