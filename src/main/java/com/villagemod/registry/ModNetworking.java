package com.villagemod.registry;

import com.villagemod.core.construction.ConstructionSite;
import com.villagemod.network.OpenVillageViewPayload;
import com.villagemod.network.RequestVillageSitesPayload;
import com.villagemod.network.VillageSitesPayload;
import com.villagemod.world.ConstructionPlans;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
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
                    ServerPlayNetworking.send(context.player(),
                            new VillageSitesPayload(village.id(), builderName(context.player().level(), village.builder()), sites));
                }));

        // O que o SERVIDOR faz quando um cliente pede o inventário de uma vila:
        // lê os baús agora e responde só para quem pediu.
        ServerPlayNetworking.registerGlobalReceiver(RequestVillageInventoryPayload.TYPE, (payload, context) ->
                VillageSavedData.get(context.server()).findById(payload.villageId()).ifPresent(village -> {
                    VillageChestScanner.scan(context.server(), village);
                    ServerPlayNetworking.send(context.player(), new VillageInventoryPayload(village.id(), village.totalItems()));
                }));
    }

    // O nome do construtor. Só dá para saber se ele está carregado (perto de algum jogador);
    // senão, ou se a vila não tem construtor, devolve "".
    private static String builderName(Level level, @Nullable UUID builder) {
        if (builder == null) {
            return "";
        }
        Entity entity = level.getEntity(builder);
        return entity == null ? "" : entity.getName().getString();
    }
}
