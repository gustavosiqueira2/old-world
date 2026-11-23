package com.villagemod.registry;

import com.villagemod.network.OpenVillageViewPayload;
import com.villagemod.network.RequestVillageInventoryPayload;
import com.villagemod.network.VillageInventoryPayload;
import com.villagemod.world.VillageChestScanner;
import com.villagemod.world.VillageSavedData;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;

// Registra os pacotes de rede do mod.
// Todo pacote precisa ser registrado nos DOIS lados (servidor e cliente), por isso fica no código comum.
public final class ModNetworking {
    private ModNetworking() {
    }

    public static void initialize() {
        // clientbound = do servidor para o cliente.
        PayloadTypeRegistry.clientboundPlay().register(OpenVillageViewPayload.TYPE, OpenVillageViewPayload.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(VillageInventoryPayload.TYPE, VillageInventoryPayload.STREAM_CODEC);
        // serverbound = do cliente para o servidor.
        PayloadTypeRegistry.serverboundPlay().register(RequestVillageInventoryPayload.TYPE, RequestVillageInventoryPayload.STREAM_CODEC);

        // O que o SERVIDOR faz quando um cliente pede o inventário de uma vila:
        // lê os baús agora e responde só para quem pediu.
        ServerPlayNetworking.registerGlobalReceiver(RequestVillageInventoryPayload.TYPE, (payload, context) ->
                VillageSavedData.get(context.server()).findById(payload.villageId()).ifPresent(village -> {
                    VillageChestScanner.scan(context.server(), village);
                    ServerPlayNetworking.send(context.player(), new VillageInventoryPayload(village.id(), village.totalItems()));
                }));
    }
}
