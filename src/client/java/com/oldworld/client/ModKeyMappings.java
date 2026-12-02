package com.oldworld.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.oldworld.client.settings.ModSettingsScreen;
import com.oldworld.network.RequestOpenVillageViewPayload;
import com.oldworld.registry.ModRegistry;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;

// Os atalhos de teclado do mod. Aparecem em Opções > Controles, na categoria "Mod de Vilas",
// e o jogador pode trocar a tecla por lá.
public final class ModKeyMappings {
    private ModKeyMappings() {
    }

    // A categoria do mod na tela de Controles (o nome vem da tradução "key.category.oldworld.main").
    private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(ModRegistry.id("main"));

    // V: abre o painel (a visão isométrica) da vila onde o jogador está.
    // (Este construtor já assume que é uma tecla do teclado, não do mouse.)
    public static final KeyMapping OPEN_VILLAGE_VIEW = KeyMappingHelper.registerKeyMapping(new KeyMapping(
            "key.oldworld.open_village_view", InputConstants.KEY_V, CATEGORY));

    // K: abre a tela de configurações do mod (as configurações liga/desliga dos comandos).
    public static final KeyMapping OPEN_SETTINGS = KeyMappingHelper.registerKeyMapping(new KeyMapping(
            "key.oldworld.open_settings", InputConstants.KEY_K, CATEGORY));

    public static void initialize() {
        // A cada tick, vê se a tecla foi apertada. consumeClick devolve true uma vez por aperto
        // (o "while" pega até apertos rápidos que aconteceram no mesmo tick).
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (OPEN_VILLAGE_VIEW.consumeClick()) {
                onOpenVillageView(client);
            }
            while (OPEN_SETTINGS.consumeClick()) {
                if (client.player != null && client.gui.screen() == null) {
                    ModSettingsScreen.open(client);
                }
            }
        });
    }

    private static void onOpenVillageView(Minecraft client) {
        // Só dentro de um mundo e sem outra tela aberta (o chat, por exemplo).
        if (client.player == null || client.gui.screen() != null) {
            return;
        }
        // Quem sabe onde ficam as vilas é o servidor: pergunta a ele.
        ClientPlayNetworking.send(RequestOpenVillageViewPayload.INSTANCE);
    }
}
