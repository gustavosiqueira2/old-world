package com.villagemod.registry;

import com.villagemod.content.item.BedAssignerItem;
import com.villagemod.content.item.ChestMarkerItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.SpawnEggItem;

// Todos os itens do mod (que não são blocos) ficam listados aqui.
// Os itens dos blocos são criados automaticamente pelo ModRegistry.registerBlock.
public final class ModItems {
    private ModItems() {
    }

    // Moedas, em três valores. 9 de um valor = 1 do valor acima (receitas no ModRecipeProvider).
    // Item.Properties() sem nada extra: pilha de até 64, como a maioria dos itens.
    public static final Item COPPER_COIN = ModRegistry.registerItem("copper_coin", new Item.Properties());
    public static final Item SILVER_COIN = ModRegistry.registerItem("silver_coin", new Item.Properties());
    public static final Item GOLD_COIN = ModRegistry.registerItem("gold_coin", new Item.Properties());

    // Ovo de spawn do Morador. spawnEgg(...) diz qual entidade o ovo cria.
    // SpawnEggItem::new é a classe de item do jogo que sabe "chocar" a entidade ao ser usada.
    public static final Item SETTLER_SPAWN_EGG = ModRegistry.registerItem("settler_spawn_egg",
            new Item.Properties().spawnEgg(ModEntities.SETTLER), SpawnEggItem::new);

    // Item de teste: liga uma cama a um morador (H2.4). stacksTo(1): não empilha,
    // porque cada um guarda uma cama diferente dentro dele.
    public static final Item BED_ASSIGNER = ModRegistry.registerItem("bed_assigner",
            new Item.Properties().stacksTo(1), BedAssignerItem::new);

    // Item de teste: marca baús como "baú da vila" (H3.3).
    public static final Item CHEST_MARKER = ModRegistry.registerItem("chest_marker",
            new Item.Properties().stacksTo(1), ChestMarkerItem::new);

    // Mesmo truque do ModBlocks: chamar este método faz a classe carregar e registrar os itens.
    public static void initialize() {
    }
}
