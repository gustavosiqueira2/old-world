package com.villagemod;

import com.villagemod.debug.VillageDebug;
import com.villagemod.registry.ModBlocks;
import com.villagemod.registry.ModCommands;
import com.villagemod.registry.ModCreativeTabs;
import com.villagemod.registry.ModDataComponents;
import com.villagemod.registry.ModEntities;
import com.villagemod.registry.ModItems;
import com.villagemod.registry.ModNetworking;
import com.villagemod.world.BlueprintLoader;
import com.villagemod.world.VillageGrowth;
import com.villagemod.world.ProductionLoader;
import com.villagemod.world.ConstructionPlans;
import com.villagemod.world.VillageNeeds;
import com.villagemod.world.VillagePlanner;
import com.villagemod.world.VillageWork;
import com.villagemod.world.VillageChestScanner;
import net.fabricmc.api.ModInitializer;

// Classe principal do mod. O Fabric chama onInitialize() quando o jogo carrega
// (ela está ligada como "main" no fabric.mod.json).
// Regra: esta classe só chama os registros. Nada de lógica aqui, para ela não virar uma classe gigante.
public class VillageMod implements ModInitializer {
    // O id do mod. Aparece em todos os ids, por exemplo "villagemod:village_marker".
    public static final String MOD_ID = "villagemod";

    @Override
    public void onInitialize() {
        // A ordem importa: o ovo de spawn (item) usa a entidade, e a aba do criativo usa
        // os blocos e itens, então cada um vem antes de quem depende dele.
        ModBlocks.initialize();
        ModDataComponents.initialize();
        ModEntities.initialize();
        ModItems.initialize();
        ModCreativeTabs.initialize();
        ModCommands.initialize();
        ModNetworking.initialize();
        VillageDebug.initialize(); // modo debug: registra o pacote de rede
        VillageChestScanner.initialize(); // baús da vila: lê o conteúdo a cada 5 segundos
        BlueprintLoader.initialize(); // plantas de prédios: lê os JSONs de data/*/blueprint
        ProductionLoader.initialize(); // H5.3: receitas de produção: lê os JSONs de data/*/production
        ConstructionPlans.initialize(); // obras: limpa o cache de planos no /reload
        VillageWork.initialize(); // quadro de tarefas: reparte o trabalho entre os moradores a cada segundo
        VillagePlanner.initialize(); // a vila escolhe a próxima obra sozinha, a cada 30 segundos
        VillageNeeds.initialize(); // necessidades: a refeição do dia, na hora da reunião
        VillageGrowth.initialize(); // H5.6: chega morador novo com cama livre e comida sobrando
    }
}
