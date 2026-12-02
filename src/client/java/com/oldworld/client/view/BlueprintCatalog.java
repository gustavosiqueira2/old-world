package com.oldworld.client.view;

import com.oldworld.network.BlueprintCatalogPayload;
import com.oldworld.network.RequestBlueprintCatalogPayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;

import java.util.List;

// Lado do CLIENTE da lista de plantas (H6.1): guarda as plantas de nível 1 que o servidor mandou,
// para os botões Casas / Trabalho / Centro da visão da vila (H6.2) mostrarem.
//
// Fluxo: request(vila) manda RequestBlueprintCatalogPayload -> o servidor responde BlueprintCatalogPayload
// -> o OldWorldClient chama receive(). As plantas só mudam com /reload, mas o que a vila PODE ter muda
// (H6.2: uma praça nova bloqueia outra), por isso o BuildMenu pede de novo enquanto o painel está aberto.
public final class BlueprintCatalog {
    private BlueprintCatalog() {
    }

    // volatile: a resposta chega pela rede e é lida pela tela; assim todos veem a lista mais nova.
    private static volatile List<BlueprintCatalogPayload.Entry> entries = List.of();
    // De qual vila é a lista (o que pode ou não pode ser construído é de cada vila). -1 = nenhuma.
    private static volatile int villageId = -1;
    // Já chegou alguma resposta desde que entrou no mundo? (para a tela saber se a lista vazia é "ainda não chegou")
    private static volatile boolean received;

    public static void initialize() {
        // Ao sair do mundo, esquece a lista (outro servidor pode ter outras plantas).
        ClientPlayConnectionEvents.DISCONNECT.register((listener, client) -> {
            entries = List.of();
            villageId = -1;
            received = false;
        });
    }

    // Pede ao servidor a lista da vila.
    public static void request(int village) {
        ClientPlayNetworking.send(new RequestBlueprintCatalogPayload(village));
    }

    public static void receive(BlueprintCatalogPayload payload) {
        entries = List.copyOf(payload.blueprints());
        villageId = payload.villageId();
        received = true;
    }

    // Já chegou a lista DESTA vila?
    public static boolean received(int village) {
        return received && villageId == village;
    }

    // Todas as plantas, na ordem do servidor (casa, trabalho, centro).
    public static List<BlueprintCatalogPayload.Entry> all() {
        return entries;
    }

    // As plantas de uma categoria ("house", "work" ou "center"): o conteúdo de um botão.
    public static List<BlueprintCatalogPayload.Entry> of(String category) {
        return entries.stream().filter(entry -> entry.category().equals(category)).toList();
    }
}
