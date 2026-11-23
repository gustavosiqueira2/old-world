package com.villagemod;

import com.villagemod.registry.ModBlocks;
import com.villagemod.registry.ModCreativeTabs;
import com.villagemod.registry.ModItems;
import net.fabricmc.api.ModInitializer;

// Classe principal do mod. O Fabric chama onInitialize() quando o jogo carrega
// (ela está ligada como "main" no fabric.mod.json).
// Regra: esta classe só chama os registros. Nada de lógica aqui, para ela não virar uma classe gigante.
public class VillageMod implements ModInitializer {
    // O id do mod. Aparece em todos os ids, por exemplo "villagemod:ruby_block".
    public static final String MOD_ID = "villagemod";

    @Override
    public void onInitialize() {
        // A ordem importa: a aba do criativo usa os blocos e itens, então eles vêm antes.
        ModBlocks.initialize();
        ModItems.initialize();
        ModCreativeTabs.initialize();
    }
}
