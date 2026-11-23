package com.villagemod.client;

import com.villagemod.client.debug.VillageDebugRenderer;
import com.villagemod.client.render.SettlerRenderer;
import com.villagemod.registry.ModEntities;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.ModelLayerRegistry;

// Código que só roda no cliente (o jogo com tela), nunca no servidor dedicado.
// Aqui vão entrar telas (GUI), renderizadores de entidade e outras coisas visuais.
// Ele fica num "source set" separado (src/client) para o Gradle impedir que o código comum
// use classes de cliente por engano, o que faria o servidor travar ao iniciar.
public class VillageModClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        // Morador: primeiro o formato 3D (camada de modelo), depois quem desenha (renderizador).
        ModelLayerRegistry.registerModelLayer(SettlerRenderer.LAYER, SettlerRenderer::createLayer);
        EntityRendererRegistry.register(ModEntities.SETTLER, SettlerRenderer::new);

        // Modo debug das vilas (/village debug true): recebe as vilas e desenha os limites.
        VillageDebugRenderer.initialize();
    }
}
