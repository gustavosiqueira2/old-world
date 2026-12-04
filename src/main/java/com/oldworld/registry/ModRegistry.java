package com.oldworld.registry;

import com.oldworld.OldWorld;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;

import java.util.function.Function;

// Métodos de ajuda para registrar coisas no jogo.
// Antes, cada bloco precisava de ~15 linhas (id, chave do bloco, chave do item, bloco, item).
// Agora é uma linha só: ModRegistry.registerBlock("nome", propriedades).
public final class ModRegistry {
    private ModRegistry() {
        // Classe só com métodos static: ninguém precisa criar um "new ModRegistry()".
    }

    // Cria um id do mod: id("village_marker") vira "oldworld:village_marker".
    public static Identifier id(String name) {
        return Identifier.fromNamespaceAndPath(OldWorld.MOD_ID, name);
    }

    // Registra um bloco simples (sem comportamento próprio) E o item dele de uma vez.
    public static Block registerBlock(String name, BlockBehaviour.Properties properties) {
        return registerBlock(name, Block::new, properties);
    }

    // Versão para blocos com classe própria, por exemplo:
    //   registerBlock("village_marker", VillageMarkerBlock::new, propriedades)
    // "VillageMarkerBlock::new" é uma "fábrica": diz ao método COMO criar o bloco.
    public static <T extends Block> T registerBlock(String name, Function<BlockBehaviour.Properties, T> factory,
                                                    BlockBehaviour.Properties properties) {
        ResourceKey<Block> blockKey = ResourceKey.create(Registries.BLOCK, id(name));

        // As Properties precisam saber o próprio id (setId), senão o jogo dá erro ao iniciar.
        T block = Registry.register(BuiltInRegistries.BLOCK, blockKey, factory.apply(properties.setId(blockKey)));

        // useBlockDescriptionPrefix(): o item usa o nome do bloco ("block.oldworld.village_marker").
        registerItem(name, new Item.Properties().useBlockDescriptionPrefix(),
                itemProperties -> new BlockItem(block, itemProperties));
        return block;
    }

    // Registra um tipo de entidade (um mob, como o NPC). O builder diz o tamanho e a categoria;
    // build(key) precisa da chave do registro, como as Properties dos blocos precisam do setId.
    public static <T extends Entity> EntityType<T> registerEntity(String name, EntityType.Builder<T> builder) {
        ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, id(name));
        return Registry.register(BuiltInRegistries.ENTITY_TYPE, key, builder.build(key));
    }

    // Registra um item comum (sem bloco), como as moedas.
    public static Item registerItem(String name, Item.Properties properties) {
        return registerItem(name, properties, Item::new);
    }

    // Versão que recebe uma "fábrica": uma função que cria o item a partir das Properties.
    // Serve para itens de classes diferentes (BlockItem, e no futuro itens com classe própria).
    public static Item registerItem(String name, Item.Properties properties,
                                    Function<Item.Properties, Item> factory) {
        ResourceKey<Item> itemKey = ResourceKey.create(Registries.ITEM, id(name));
        return Registry.register(BuiltInRegistries.ITEM, itemKey, factory.apply(properties.setId(itemKey)));
    }
}
