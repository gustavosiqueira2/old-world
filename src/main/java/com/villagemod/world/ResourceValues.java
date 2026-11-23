package com.villagemod.world;

import com.villagemod.core.economy.ResourceStock;
import com.villagemod.core.economy.ResourceType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.ItemStack;

import java.util.Map;
import java.util.Optional;

// Quanto cada item do Minecraft vale em recursos abstratos da vila.
// Fica fora do core porque precisa conhecer os itens do jogo.
//
// Usamos TAGS em vez de listar item por item: a tag "logs" já inclui todos os troncos do jogo
// (carvalho, bétula, cerejeira...) e até troncos de outros mods que usem a mesma tag.
public final class ResourceValues {
    private ResourceValues() {
    }

    // Um recurso e uma quantidade (por UM item).
    public record Value(ResourceType type, int amount) {
    }

    public static Optional<Value> valueOf(ItemStack stack) {
        if (stack.isEmpty()) {
            return Optional.empty();
        }
        if (stack.is(ItemTags.LOGS)) {
            return Optional.of(new Value(ResourceType.WOOD, 4)); // 1 tronco vira 4 tábuas
        }
        if (stack.is(ItemTags.PLANKS)) {
            return Optional.of(new Value(ResourceType.WOOD, 1));
        }
        if (stack.is(ItemTags.STONE_CRAFTING_MATERIALS)) {
            return Optional.of(new Value(ResourceType.STONE, 1)); // pedregulho, pedra negra...
        }
        // Comida: qualquer item que se come. Vale o quanto ele "enche" a fome (nutrition):
        // um pão vale 5, uma maçã 4, um biscoito 2.
        FoodProperties food = stack.get(DataComponents.FOOD);
        if (food != null && food.nutrition() > 0) {
            return Optional.of(new Value(ResourceType.FOOD, food.nutrition()));
        }
        return Optional.empty(); // a vila não sabe usar este item
    }

    // Resumo em recursos de uma lista de itens ({"minecraft:oak_log": 10} -> madeira 40).
    // Itens desconhecidos (ou de um mod que foi removido) não contam.
    public static ResourceStock summarize(Map<String, Integer> items) {
        ResourceStock stock = new ResourceStock();
        items.forEach((id, count) -> {
            Identifier identifier = Identifier.tryParse(id);
            if (identifier == null || !BuiltInRegistries.ITEM.containsKey(identifier)) {
                return;
            }
            ItemStack stack = new ItemStack(BuiltInRegistries.ITEM.getValue(identifier));
            valueOf(stack).ifPresent(value -> stock.add(value.type(), value.amount() * count));
        });
        return stock;
    }
}
