package com.villagemod.registry;

import com.villagemod.core.construction.ConstructionSite;
import com.villagemod.network.OpenVillageViewPayload;
import com.villagemod.core.village.SettlerKind;
import com.villagemod.network.RequestOpenVillageViewPayload;
import com.villagemod.network.RequestVillageSummaryPayload;
import com.villagemod.network.VillageSummaryPayload;
import com.villagemod.network.RequestVillageSitesPayload;
import net.minecraft.network.chat.Component;
import com.villagemod.network.VillageSitesPayload;
import com.villagemod.world.ConstructionPlans;
import com.villagemod.content.entity.SettlerEntity;
import com.villagemod.core.village.Village;
import com.villagemod.world.VillageChests;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Item;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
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
        PayloadTypeRegistry.serverboundPlay().register(RequestOpenVillageViewPayload.TYPE, RequestOpenVillageViewPayload.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(RequestVillageSummaryPayload.TYPE, RequestVillageSummaryPayload.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(VillageSummaryPayload.TYPE, VillageSummaryPayload.STREAM_CODEC);

        // Resumo da vila (painel do canto superior esquerdo): nome, adultos e crianças.
        ServerPlayNetworking.registerGlobalReceiver(RequestVillageSummaryPayload.TYPE, (payload, context) -> {
            Optional<Village> found = resolveVillage(context.player(), payload.villageId());
            if (found.isEmpty()) {
                if (payload.villageId() == RequestVillageSummaryPayload.CURRENT) {
                    ServerPlayNetworking.send(context.player(), VillageSummaryPayload.none());
                }
                return;
            }
            Village village = found.get();
            VillageSavedData villages = VillageSavedData.get(context.server());
            int adults = 0;
            int children = 0;
            for (UUID resident : village.residents()) {
                String kind = village.residentKinds().get(resident);
                if (kind == null && context.player().level().getEntity(resident) instanceof SettlerEntity settler) {
                    // Morador de uma vila salva antes de guardarmos os tipos: descobre agora e guarda.
                    kind = settler.getKind().id();
                    villages.setResidentKind(village, resident, kind);
                }
                if (SettlerKind.CHILD.id().equals(kind)) {
                    children++;
                } else if (kind != null) {
                    adults++;
                }
            }
            ServerPlayNetworking.send(context.player(), new VillageSummaryPayload(village.id(), village.name(), adults, children));
        });

        // Atalho V: o SERVIDOR procura a vila onde o jogador está. Se achar, manda abrir a visão
        // (o mesmo pacote do clique no Marco); se não, avisa acima da barra de itens.
        ServerPlayNetworking.registerGlobalReceiver(RequestOpenVillageViewPayload.TYPE, (payload, context) -> {
            var player = context.player();
            String dimension = player.level().dimension().identifier().toString();
            BlockPos pos = player.blockPosition();
            VillageSavedData.get(context.server()).findContaining(dimension, pos.getX(), pos.getZ()).ifPresentOrElse(
                    village -> ServerPlayNetworking.send(player, OpenVillageViewPayload.of(village)),
                    // sendOverlayMessage: o texto que aparece rapidinho acima da barra de itens.
                    () -> player.sendOverlayMessage(Component.translatable("message.villagemod.not_in_village")));
        });

        // O que o SERVIDOR faz quando um cliente pede as obras de uma vila: monta a lista com o
        // progresso de cada uma e responde só para quem pediu.
        ServerPlayNetworking.registerGlobalReceiver(RequestVillageSitesPayload.TYPE, (payload, context) -> {
            Optional<Village> found = resolveVillage(context.player(), payload.villageId());
            if (found.isEmpty()) {
                // Pediu "a vila onde estou" e não está em nenhuma: avisa, para o painel do HUD sumir.
                if (payload.villageId() == RequestVillageSitesPayload.CURRENT) {
                    ServerPlayNetworking.send(context.player(), VillageSitesPayload.none());
                }
                return;
            }
            found.ifPresent(village -> {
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
                    List<VillageSitesPayload.MaterialInfo> materials = village.sites().isEmpty() ? List.of()
                            : materials(context.player().level(), village, village.sites().get(0), builder);
                    ServerPlayNetworking.send(context.player(), new VillageSitesPayload(
                            village.id(), village.name(), name, kind, variant, status, missing, materials, sites));
                });
        });

        // O que o SERVIDOR faz quando um cliente pede o inventário de uma vila:
        // lê os baús agora e responde só para quem pediu.
        ServerPlayNetworking.registerGlobalReceiver(RequestVillageInventoryPayload.TYPE, (payload, context) -> {
            Optional<Village> found = resolveVillage(context.player(), payload.villageId());
            if (found.isEmpty()) {
                if (payload.villageId() == RequestVillageInventoryPayload.CURRENT) {
                    ServerPlayNetworking.send(context.player(), new VillageInventoryPayload(-1, "", Map.of()));
                }
                return;
            }
            Village village = found.get();
            VillageChestScanner.scan(context.server(), village);
            ServerPlayNetworking.send(context.player(),
                    new VillageInventoryPayload(village.id(), village.name(), village.totalItems()));
        });
    }

    // Qual vila o pedido quer: um id específico, ou (id = -1) a vila onde o jogador está agora.
    private static Optional<Village> resolveVillage(ServerPlayer player, int villageId) {
        VillageSavedData villages = VillageSavedData.get(player.level().getServer());
        if (villageId >= 0) {
            return villages.findById(villageId);
        }
        BlockPos pos = player.blockPosition();
        return villages.findContaining(player.level().dimension().identifier().toString(), pos.getX(), pos.getZ());
    }

    // TODOS os materiais que a obra ainda vai gastar, e quanto a vila tem de cada um
    // (baús da vila + o que o construtor já está carregando).
    // Só calcula se a obra estiver carregada: ler blocos de um pedaço do mundo descarregado
    // obrigaria o jogo a carregá-lo, o que pesa no servidor. Nesse caso devolve a lista vazia.
    private static List<VillageSitesPayload.MaterialInfo> materials(ServerLevel level, Village village,
                                                                    ConstructionSite site, @Nullable Entity builder) {
        BlockPos origin = new BlockPos(site.origin().x(), site.origin().y(), site.origin().z());
        var plan = ConstructionPlans.get(level.getServer(), site.blueprintId());
        if (plan.isEmpty() || !level.isLoaded(origin)) {
            return List.of();
        }
        Map<Item, Integer> remaining = ConstructionPlans.upcomingNeeds(level, site, plan.get(), Integer.MAX_VALUE);
        Map<Item, Integer> available = VillageChests.totals(level, village);
        List<VillageSitesPayload.MaterialInfo> materials = new ArrayList<>();
        remaining.forEach((item, amount) -> {
            int have = available.getOrDefault(item, 0)
                    + (builder instanceof SettlerEntity settler ? settler.carriedAmount(item) : 0);
            materials.add(new VillageSitesPayload.MaterialInfo(BuiltInRegistries.ITEM.getKey(item).toString(), amount, have));
        });
        return materials;
    }

}
