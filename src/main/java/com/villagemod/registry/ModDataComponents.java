package com.villagemod.registry;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;

// "Componentes de dados" são informações extras guardadas DENTRO de um item (ItemStack).
// O jogo usa isso para durabilidade, encantamentos, nome... e nós podemos criar os nossos.
public final class ModDataComponents {
    private ModDataComponents() {
    }

    // A cama escolhida com o Marcador de Cama, esperando o jogador clicar num morador.
    // persistent: é salva junto com o item (sobrevive a sair do mundo).
    // networkSynchronized: é enviada ao cliente (necessário para qualquer componente de item).
    public static final DataComponentType<BlockPos> SELECTED_BED = Registry.register(
            BuiltInRegistries.DATA_COMPONENT_TYPE, ModRegistry.id("selected_bed"),
            DataComponentType.<BlockPos>builder()
                    .persistent(BlockPos.CODEC)
                    .networkSynchronized(BlockPos.STREAM_CODEC)
                    .build());

    public static void initialize() {
    }
}
