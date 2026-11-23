package com.villagemod.client;

import com.villagemod.client.debug.VillageDebugRenderer;
import com.villagemod.client.render.SettlerRenderer;
import com.villagemod.client.view.IsometricViewScreen;
import com.villagemod.network.OpenVillageViewPayload;
import com.villagemod.network.VillageInventoryPayload;
import com.villagemod.network.VillageSitesPayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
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

        // Atalhos de teclado (V: abrir o painel da vila onde o jogador está).
        ModKeyMappings.initialize();

        // Modo debug das vilas (/village debug true): recebe as vilas e desenha os limites.
        VillageDebugRenderer.initialize();

        // Visão isométrica: quando o servidor manda o pacote (clique no Marco da Vila), abre a tela.
        ClientPlayNetworking.registerGlobalReceiver(OpenVillageViewPayload.TYPE,
                (payload, context) -> context.client().setScreenAndShow(new IsometricViewScreen(payload)));

        // Resposta do servidor com o inventário: entrega para a visão isométrica, se ela ainda
        // estiver aberta e for da mesma vila (o jogador pode ter fechado antes da resposta chegar).
        ClientPlayNetworking.registerGlobalReceiver(VillageInventoryPayload.TYPE, (payload, context) -> {
            // (No Minecraft 26, a tela aberta fica no Gui: client.gui.screen().)
            if (context.client().gui.screen() instanceof IsometricViewScreen view && view.villageId() == payload.villageId()) {
                view.showInventory(payload.items());
            }
        });

        // Resposta com as obras da vila: entrega para o painel de construções da visão isométrica.
        ClientPlayNetworking.registerGlobalReceiver(VillageSitesPayload.TYPE, (payload, context) -> {
            if (context.client().gui.screen() instanceof IsometricViewScreen view && view.villageId() == payload.villageId()) {
                view.showSites(payload);
            }
        });
    }
}
