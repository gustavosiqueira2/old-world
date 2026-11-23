package com.villagemod.registry;

import com.villagemod.network.OpenVillageViewPayload;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;

// Registra os pacotes de rede do mod.
// Todo pacote precisa ser registrado nos DOIS lados (servidor e cliente), por isso fica no código comum.
public final class ModNetworking {
    private ModNetworking() {
    }

    public static void initialize() {
        // clientbound = do servidor para o cliente.
        PayloadTypeRegistry.clientboundPlay().register(OpenVillageViewPayload.TYPE, OpenVillageViewPayload.STREAM_CODEC);
    }
}
