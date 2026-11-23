package com.villagemod.registry;

import com.villagemod.core.construction.ConstructionSite;
import com.villagemod.network.OpenVillageViewPayload;
import com.villagemod.network.RequestVillageSitesPayload;
import com.villagemod.network.VillageSitesPayload;
import com.villagemod.world.ConstructionPlans;
import com.villagemod.content.entity.SettlerEntity;
import net.minecraft.world.entity.Entity;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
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
        PayloadTypeRegistry.clientboundPlay().register(VillageSitesPayload.TYPE, VillageSitesPayload.STREAM_CODEC);
        // serverbound = do cliente para o servidor.
        PayloadTypeRegistry.serverboundPlay().register(RequestVillageInventoryPayload.TYPE, RequestVillageInventoryPayload.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(RequestVillageSitesPayload.TYPE, RequestVillageSitesPayload.STREAM_CODEC);

        // O que o SERVIDOR faz quando um cliente pede as obras de uma vila: monta a lista com o
        // progresso de cada uma e responde só para quem pediu.
        ServerPlayNetworking.registerGlobalReceiver(RequestVillageSitesPayload.TYPE, (payload, context) ->
                VillageSavedData.get(context.server()).findById(payload.villageId()).ifPresent(village -> {
                    List<VillageSitesPayload.SiteInfo> sites = new ArrayList<>();
                    for (ConstructionSite site : village.sites()) {
                        var plan = ConstructionPlans.get(context.server(), site.blueprintId());
                        int clearSteps = plan.map(p -> p.clearOrder().size()).orElse(0);
                        int buildSteps = plan.map(p -> p.buildOrder().size()).orElse(0);
                        sites.add(new VillageSitesPayload.SiteInfo(site.blueprintId(),
                                site.origin().x(), site.origin().y(), site.origin().z(), site.progress(), clearSteps, buildSteps));
                    }
                    // O construtor (se estiver carregado): nome, tipo e textura para o rosto no painel.
                    Entity builder = village.builder() == null ? null : context.player().level().getEntity(village.builder());
                    String name = builder == null ? "" : builder.getName().getString();
                    String kind = builder instanceof SettlerEntity settler ? settler.getKind().id() : "";
                    int variant = builder instanceof SettlerEntity settler ? settler.getVariant() : 0;
                    // Situação da obra atual (a primeira da fila).
                    String status = village.sites().isEmpty() ? "" : village.sites().get(0).status();
                    Map<String, Integer> missing = village.sites().isEmpty() ? Map.of() : village.sites().get(0).missing();
                    ServerPlayNetworking.send(context.player(),
                            new VillageSitesPayload(village.id(), name, kind, variant, status, missing, sites));
                }));

        // O que o SERVIDOR faz quando um cliente pede o inventário de uma vila:
        // lê os baús agora e responde só para quem pediu.
        ServerPlayNetworking.registerGlobalReceiver(RequestVillageInventoryPayload.TYPE, (payload, context) ->
                VillageSavedData.get(context.server()).findById(payload.villageId()).ifPresent(village -> {
                    VillageChestScanner.scan(context.server(), village);
                    ServerPlayNetworking.send(context.player(), new VillageInventoryPayload(village.id(), village.totalItems()));
                }));
    }

}
