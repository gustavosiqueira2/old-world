package com.oldworld;

import com.oldworld.debug.VillageDebug;
import com.oldworld.world.ModSettings;
import com.oldworld.registry.ModBlocks;
import com.oldworld.registry.ModCommands;
import com.oldworld.registry.ModCreativeTabs;
import com.oldworld.registry.LegacyIds;
import com.oldworld.registry.ModItems;
import com.oldworld.registry.ModEntities;
import com.oldworld.registry.ModNetworking;
import com.oldworld.world.BlueprintLoader;
import com.oldworld.world.RoadLoader;
import com.oldworld.world.ProductionLoader;
import com.oldworld.world.ConstructionPlans;
import com.oldworld.world.VillageCenter;
import com.oldworld.world.VillageNeeds;
import com.oldworld.world.VillagePlanner;
import com.oldworld.world.SiteBuilder;
import com.oldworld.world.VillageWork;
import com.oldworld.world.VillageChestScanner;
import net.fabricmc.api.ModInitializer;

// Classe principal do mod. O Fabric chama onInitialize() quando o jogo carrega
// (ela está ligada como "main" no fabric.mod.json).
// Regra: esta classe só chama os registros. Nada de lógica aqui, para ela não virar uma classe gigante.
public class OldWorld implements ModInitializer {
    // O id do mod. Aparece em todos os ids, por exemplo "oldworld:village_marker".
    public static final String MOD_ID = "oldworld";

    @Override
    public void onInitialize() {
        // A ordem importa: a aba do criativo usa os blocos e itens, então eles vêm antes.
        ModBlocks.initialize();
        ModEntities.initialize(); // o NPC (antes dos itens: o ovo usa o tipo da entidade)
        ModItems.initialize();
        LegacyIds.initialize(); // mundos antigos: "villagemod:x" vira "oldworld:x"
        ModCreativeTabs.initialize();
        ModCommands.initialize();
        ModNetworking.initialize();
        VillageDebug.initialize(); // modo debug: registra o pacote de rede
        ModSettings.initialize(); // configurações liga/desliga (tela de configurações e comandos)
        VillageChestScanner.initialize(); // baús da vila: lê o conteúdo a cada 5 segundos
        BlueprintLoader.initialize(); // plantas de prédios: lê os JSONs de data/*/blueprint
        RoadLoader.initialize(); // tipos de rua: lê os JSONs de data/*/road (largura e bloco)
        ProductionLoader.initialize(); // H5.3: receitas de produção: lê os JSONs de data/*/production
        ConstructionPlans.initialize(); // obras: limpa o cache de planos no /reload
        VillageWork.initialize(); // quadro de tarefas: reparte o workforce entre as tarefas a cada segundo
        SiteBuilder.initialize(); // as obras com workforce andam sozinhas, bloco a bloco
        VillagePlanner.initialize(); // a vila escolhe a próxima obra sozinha, a cada 30 segundos
        VillageNeeds.initialize(); // necessidades: a refeição do dia, na hora da reunião
        VillageCenter.initialize(); // o centro da vila abre a visão (clique direito com a mão vazia)
    }
}
