package com.oldworld.client;

import com.oldworld.client.view.PlacementInfoPanel;
import com.oldworld.client.view.BuildingHighlight;
import com.oldworld.client.view.BuildingInfoPanel;
import com.oldworld.client.debug.VillageDebugRenderer;
import com.oldworld.client.view.IsometricViewScreen;
import com.oldworld.client.view.VillagePanels;
import com.oldworld.network.OpenVillageViewPayload;
import com.oldworld.network.VillageInventoryPayload;
import com.oldworld.network.VillageSummaryPayload;
import com.oldworld.network.BlueprintCatalogPayload;
import com.oldworld.client.view.BlueprintCatalog;
import com.oldworld.client.view.BuildMenu;
import com.oldworld.client.view.PlacementMode;
import com.oldworld.client.view.RoadMode;
import com.oldworld.client.view.GhostRenderer;
import com.oldworld.client.view.VillageRangeRenderer;
import com.oldworld.network.VillageTasksPayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.api.ClientModInitializer;
import com.oldworld.client.dialogue.DialogueScreen;
import com.oldworld.client.render.NpcRenderer;
import com.oldworld.network.OpenDialoguePayload;
import com.oldworld.registry.ModEntities;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.ModelLayerRegistry;

// Código que só roda no cliente (o jogo com tela), nunca no servidor dedicado.
// Aqui vão entrar telas (GUI), renderizadores de entidade e outras coisas visuais.
// Ele fica num "source set" separado (src/client) para o Gradle impedir que o código comum
// use classes de cliente por engano, o que faria o servidor travar ao iniciar.
public class OldWorldClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        // NPC: primeiro o formato 3D (camada de modelo), depois quem desenha (renderizador).
        ModelLayerRegistry.registerModelLayer(NpcRenderer.LAYER, NpcRenderer::createLayer);
        EntityRendererRegistry.register(ModEntities.NPC, NpcRenderer::new);
        // Conversa: o servidor manda o pacote quando o jogador clica com o direito num NPC.
        ClientPlayNetworking.registerGlobalReceiver(OpenDialoguePayload.TYPE,
                (payload, context) -> context.client().setScreenAndShow(new DialogueScreen(payload)));

        // Atalhos de teclado (V: abrir o painel da vila onde o jogador está).
        ModKeyMappings.initialize();
        com.oldworld.client.settings.ModSettingsScreen.initialize(); // tela de configurações (tecla K)
        com.oldworld.client.settings.ClientSettings.load(); // configurações do cliente (config/oldworld-client.properties)

        // Modo debug das vilas (/village debug true): recebe as vilas e desenha os limites.
        VillageDebugRenderer.initialize();

        // Visão isométrica: quando o servidor manda o pacote (clique no Marco da Vila), abre a tela.
        ClientPlayNetworking.registerGlobalReceiver(OpenVillageViewPayload.TYPE,
                (payload, context) -> context.client().setScreenAndShow(new IsometricViewScreen(payload)));

        // Painéis da vila (inventário, tarefas e necessidades): desenho no HUD quando fixados e atualização
        // a cada segundo. As respostas do servidor vão direto para eles (eles conferem se a resposta
        // é da vila certa, porque o jogador pode ter trocado de vila antes da resposta chegar).
        VillagePanels.initialize();
        BuildingHighlight.initialize(); // contorno da construção embaixo do mouse, na visão isométrica
        BuildingInfoPanel.initialize(); // informações da construção clicada, na visão isométrica
        ClientPlayNetworking.registerGlobalReceiver(VillageInventoryPayload.TYPE,
                (payload, context) -> VillagePanels.receiveInventory(payload.villageId(), payload.villageName(), payload.items()));
        ClientPlayNetworking.registerGlobalReceiver(VillageTasksPayload.TYPE,
                (payload, context) -> VillagePanels.receiveTasks(payload));
        ClientPlayNetworking.registerGlobalReceiver(VillageSummaryPayload.TYPE,
                (payload, context) -> VillagePanels.receiveSummary(payload));

        // H6.1: lista das plantas de nível 1 (para os botões de construção da visão, H6.2).
        BlueprintCatalog.initialize();
        BuildMenu.initialize(); // painel de construção da visão (H6.2): pede a lista de novo a cada segundo
        PlacementInfoPanel.initialize(); // informações da planta/rua sendo colocada (custo, camas/vagas)
        PlacementMode.initialize(); // fantasma da planta escolhida, conferido pelo servidor (H6.3)
        RoadMode.initialize(); // ruas retas: arrastar na visão (o servidor confere e faz)
        GhostRenderer.initialize(); // blocos translúcidos: planta sendo posicionada e obras (H6.3/H6.4)
        VillageRangeRenderer.initialize(); // círculo do raio da vila no chão, na visão
        ClientPlayNetworking.registerGlobalReceiver(BlueprintCatalogPayload.TYPE,
                (payload, context) -> BlueprintCatalog.receive(payload));
    }
}
