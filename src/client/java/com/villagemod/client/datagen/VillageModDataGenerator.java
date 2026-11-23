package com.villagemod.client.datagen;

import net.fabricmc.fabric.api.datagen.v1.DataGeneratorEntrypoint;
import net.fabricmc.fabric.api.datagen.v1.FabricDataGenerator;

// Ponto de entrada da geração de dados (datagen).
// Não roda no jogo normal: só quando você executa a task "runDatagen" do Gradle.
// Ela gera os JSONs (modelos, traduções, drops...) em src/main/generated.
// Está no lado cliente porque os geradores de modelo do Minecraft são classes de cliente.
public class VillageModDataGenerator implements DataGeneratorEntrypoint {
    @Override
    public void onInitializeDataGenerator(FabricDataGenerator generator) {
        FabricDataGenerator.Pack pack = generator.createPack();

        // Cada "provider" gera um tipo de arquivo.
        pack.addProvider(ModModelProvider::new);         // blockstates, modelos e client items
        pack.addProvider(ModLanguageProvider.English::new);    // en_us.json
        pack.addProvider(ModLanguageProvider.Portuguese::new); // pt_br.json
        pack.addProvider(ModBlockLootProvider::new);     // o que cada bloco dropa
        pack.addProvider(ModRecipeProvider::new);        // receitas da mesa de trabalho
        pack.addProvider(ModItemTagProvider::new);       // tags de itens (ex.: comidas da vila)
    }
}
