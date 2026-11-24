package com.villagemod.client;

import com.villagemod.client.view.BuildingHighlight;
import com.villagemod.client.view.BuildingInfoPanel;
import com.villagemod.client.debug.VillageDebugRenderer;
import com.villagemod.client.render.SettlerRenderer;
import com.villagemod.client.view.IsometricViewScreen;
import com.villagemod.client.view.VillagePanels;
import com.villagemod.network.OpenVillageViewPayload;
import com.villagemod.network.VillageInventoryPayload;
import com.villagemod.network.VillageResidentsPayload;
import com.villagemod.network.VillageSummaryPayload;
import com.villagemod.network.VillageTasksPayload;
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

        // Painéis da vila (inventário, tarefas e moradores): desenho no HUD quando fixados e atualização
        // a cada segundo. As respostas do servidor vão direto para eles (eles conferem se a resposta
        // é da vila certa, porque o jogador pode ter trocado de vila antes da resposta chegar).
        VillagePanels.initialize();
        BuildingHighlight.initialize(); // contorno da construção embaixo do mouse, na visão isométrica
        BuildingInfoPanel.initialize(); // informações da construção clicada, na visão isométrica
        ClientPlayNetworking.registerGlobalReceiver(VillageInventoryPayload.TYPE,
                (payload, context) -> VillagePanels.receiveInventory(payload.villageId(), payload.villageName(), payload.items()));
        ClientPlayNetworking.registerGlobalReceiver(VillageTasksPayload.TYPE,
                (payload, context) -> VillagePanels.receiveTasks(payload));
        ClientPlayNetworking.registerGlobalReceiver(VillageResidentsPayload.TYPE,
                (payload, context) -> VillagePanels.receiveResidents(payload));
        ClientPlayNetworking.registerGlobalReceiver(VillageSummaryPayload.TYPE,
                (payload, context) -> VillagePanels.receiveSummary(payload));
    }
}
