package com.villagemod.registry;

import com.villagemod.content.block.VillageMarkerBlock;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;

// Todos os blocos do mod ficam listados aqui.
// Para cada bloco também é preciso: blockstate, modelo, client item, textura, tradução e loot table
// (na H0.3 esses JSONs vão passar a ser gerados por código).
public final class ModBlocks {
    private ModBlocks() {
    }

    // Bloco de Rubi: dureza parecida com a da pedra.
    public static final Block RUBY_BLOCK = ModRegistry.registerBlock("ruby_block",
            BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_RED)
                    .strength(1.5f, 6.0f)
                    .sound(SoundType.STONE));

    // Tijolos de Rubi: um pouco mais resistentes, com som de tijolo de pedra.
    public static final Block RUBY_BRICKS = ModRegistry.registerBlock("ruby_bricks",
            BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_RED)
                    .strength(2.0f, 6.0f)
                    .sound(SoundType.STONE));

    // Marco da Vila: funda uma vila ao ser colocado. Tem classe própria (VillageMarkerBlock),
    // por isso usa a versão do registerBlock que recebe a "fábrica" VillageMarkerBlock::new.
    public static final VillageMarkerBlock VILLAGE_MARKER = ModRegistry.registerBlock("village_marker",
            VillageMarkerBlock::new,
            BlockBehaviour.Properties.of()
                    .mapColor(MapColor.WOOD)
                    .strength(2.0f, 6.0f)
                    .sound(SoundType.WOOD));

    // Chamado pelo VillageMod. Ele não precisa fazer nada: só de chamar este método,
    // o Java carrega a classe e roda os campos static acima, que registram os blocos.
    public static void initialize() {
        // Evento do Fabric: quando o servidor do mundo desliga (no single player, ao sair do mundo),
        // o Marco da Vila esquece as vilas. Provisório até a H3.1 salvar as vilas de verdade.
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> VillageMarkerBlock.forgetAllVillages());
    }
}
