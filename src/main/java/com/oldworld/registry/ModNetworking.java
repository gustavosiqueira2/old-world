package com.oldworld.registry;

import com.oldworld.core.economy.ProductionRecipe;
import com.oldworld.core.construction.BlueprintLibrary;
import com.oldworld.core.construction.Blueprint;
import com.oldworld.network.BlueprintCatalogPayload;
import com.oldworld.network.BuildingInfoPayload;
import com.oldworld.network.CancelConstructionPayload;
import com.oldworld.network.RestyleBuildingPayload;
import com.oldworld.network.CheckPlacementPayload;
import com.oldworld.network.PlaceRoadPayload;
import com.oldworld.network.BlueprintPreviewPayload;
import com.oldworld.network.RequestBlueprintPreviewPayload;
import com.oldworld.network.SurroundRoadPayload;
import com.oldworld.network.DeleteRoadPayload;
import com.oldworld.network.BuildingReachPayload;
import com.oldworld.core.village.RoadReach;
import com.oldworld.network.RoadResultPayload;
import com.oldworld.core.village.Road;
import com.oldworld.core.village.RoadType;
import com.oldworld.world.Roads;
import com.oldworld.network.PlacementResultPayload;
import com.oldworld.world.SiteFinder;
import com.oldworld.world.VillageBuffs;
import com.oldworld.network.RequestBlueprintCatalogPayload;
import com.oldworld.network.RequestBuildingInfoPayload;
import net.minecraft.server.MinecraftServer;
import com.oldworld.core.village.BlockCoord;
import com.oldworld.network.VillageBuildingsPayload;
import com.oldworld.network.RequestVillageBuildingsPayload;
import com.oldworld.core.need.NeedType;
import com.oldworld.world.FoodBalance;
import com.oldworld.core.construction.Building;
import com.oldworld.core.construction.BuildingCategory;
import com.oldworld.core.construction.ConstructionSite;
import com.oldworld.core.construction.Workplace;
import com.oldworld.core.work.WorkplaceState;
import com.oldworld.world.Workplaces;
import com.oldworld.core.village.Village;
import com.oldworld.core.work.TaskType;
import com.oldworld.network.OpenVillageViewPayload;
import com.oldworld.network.OpenDialoguePayload;
import com.oldworld.network.RequestOpenVillageViewPayload;
import com.oldworld.network.RequestVillageInventoryPayload;
import com.oldworld.network.RequestVillageSummaryPayload;
import com.oldworld.network.RequestVillageTasksPayload;
import com.oldworld.network.SetTaskPriorityPayload;
import com.oldworld.network.VillageInventoryPayload;
import com.oldworld.network.VillageSummaryPayload;
import com.oldworld.network.VillageTasksPayload;
import com.oldworld.world.ConstructionPlans;
import com.oldworld.world.VillageChestScanner;
import com.oldworld.world.VillageNeeds;
import com.oldworld.world.VillageSavedData;
import com.oldworld.world.VillageWork;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

// Registra os pacotes de rede do mod e o que o SERVIDOR faz quando recebe cada pedido.
// Todo pacote precisa ser registrado nos DOIS lados (servidor e cliente), por isso fica no código comum.
public final class ModNetworking {
    private ModNetworking() {
    }

    public static void initialize() {
        // clientbound = do servidor para o cliente.
        PayloadTypeRegistry.clientboundPlay().register(OpenVillageViewPayload.TYPE, OpenVillageViewPayload.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(OpenDialoguePayload.TYPE, OpenDialoguePayload.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(VillageInventoryPayload.TYPE, VillageInventoryPayload.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(VillageTasksPayload.TYPE, VillageTasksPayload.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(VillageSummaryPayload.TYPE, VillageSummaryPayload.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(VillageBuildingsPayload.TYPE, VillageBuildingsPayload.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(BuildingInfoPayload.TYPE, BuildingInfoPayload.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(BlueprintCatalogPayload.TYPE, BlueprintCatalogPayload.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(PlacementResultPayload.TYPE, PlacementResultPayload.STREAM_CODEC);
        // serverbound = do cliente para o servidor.
        PayloadTypeRegistry.serverboundPlay().register(RequestVillageInventoryPayload.TYPE, RequestVillageInventoryPayload.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(RequestVillageTasksPayload.TYPE, RequestVillageTasksPayload.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(RequestOpenVillageViewPayload.TYPE, RequestOpenVillageViewPayload.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(RequestVillageSummaryPayload.TYPE, RequestVillageSummaryPayload.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(SetTaskPriorityPayload.TYPE, SetTaskPriorityPayload.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(RequestVillageBuildingsPayload.TYPE, RequestVillageBuildingsPayload.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(RequestBuildingInfoPayload.TYPE, RequestBuildingInfoPayload.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(RequestBlueprintCatalogPayload.TYPE, RequestBlueprintCatalogPayload.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(CheckPlacementPayload.TYPE, CheckPlacementPayload.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(CancelConstructionPayload.TYPE, CancelConstructionPayload.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(RestyleBuildingPayload.TYPE, RestyleBuildingPayload.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(PlaceRoadPayload.TYPE, PlaceRoadPayload.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(SurroundRoadPayload.TYPE, SurroundRoadPayload.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(DeleteRoadPayload.TYPE, DeleteRoadPayload.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(BuildingReachPayload.TYPE, BuildingReachPayload.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(RoadResultPayload.TYPE, RoadResultPayload.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(RequestBlueprintPreviewPayload.TYPE, RequestBlueprintPreviewPayload.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(BlueprintPreviewPayload.TYPE, BlueprintPreviewPayload.STREAM_CODEC);

        // As informações de uma planta (painel do canto inferior direito enquanto posiciona).
        // Grupo de variações (as casas): os dados da primeira, que valem para todas; a resposta vai com o id pedido.
        ServerPlayNetworking.registerGlobalReceiver(RequestBlueprintPreviewPayload.TYPE, (payload, context) ->
                BlueprintLibrary.variants(payload.blueprintId()).stream().findFirst().ifPresent(blueprint -> {
                    Workplace workplace = blueprint.workplace();
                    ServerPlayNetworking.send(context.player(), new BlueprintPreviewPayload(payload.blueprintId(),
                            blueprint.category().id(), blueprint.material(), blueprint.workforce(),
                            workplace == null ? 0 : workplace.workers(),
                            workplace == null ? "" : workplace.profession()));
                }));

        // Tudo sobre uma construção clicada na visão (painel do canto inferior direito).
        ServerPlayNetworking.registerGlobalReceiver(RequestBuildingInfoPayload.TYPE, (payload, context) ->
                VillageSavedData.get(context.server()).findById(payload.villageId()).ifPresent(village -> {
                    BuildingInfoPayload info = buildingInfo(context.server(), village, payload);
                    if (info != null) {
                        ServerPlayNetworking.send(context.player(), info);
                        // Construção com alcance (o mercado): a linha pelas ruas vai junto.
                        reachOf(context.server(), village, payload).ifPresent(reach ->
                                ServerPlayNetworking.send(context.player(), reach));
                    }
                }));

        // H6.1/H6.2: lista das plantas de nível 1 que o jogador pode mandar construir (botões da visão),
        // com o que ESTA vila não pode ter agora.
        ServerPlayNetworking.registerGlobalReceiver(RequestBlueprintCatalogPayload.TYPE, (payload, context) ->
                VillageSavedData.get(context.server()).findById(payload.villageId()).ifPresent(village ->
                        ServerPlayNetworking.send(context.player(),
                                new BlueprintCatalogPayload(village.id(), blueprintCatalog(context.server(), village)))));

        // H6.3: o jogador está escolhendo o lugar de uma planta. Confere com as MESMAS regras da vila
        // (SiteFinder.checkSpot) e responde com o fantasma na altura do chão e o motivo.
        // No clique de confirmação, confere de novo (nunca confia no que o cliente achou).
        ServerPlayNetworking.registerGlobalReceiver(CheckPlacementPayload.TYPE, (payload, context) ->
                VillageSavedData.get(context.server()).findById(payload.villageId()).ifPresent(village -> {
                    PlacementResultPayload result = checkPlacement(context.server(), village, payload);
                    if (result == null) {
                        return; // planta que não existe (ou não carrega): nada para desenhar
                    }
                    int placed = 0;
                    if (payload.confirm()) {
                        // H6.4: cada lugar aceito = uma obra na fila da vila, no canto e na altura conferidos.
                        // Com área (arrastar), confere uma por uma NA HORA de criar (a anterior já conta como
                        // obra) e pula as que não podem. Segue as regras de sempre (material, construtor).
                        BlockCoord link = parseLink(payload.link());
                        for (TileCheck tile : placementTiles(context.server(), village, payload)) {
                            TileCheck again = checkTile(context.server(), village, tile.blueprint(), tile.x(), tile.z(),
                                    tile.rotation());
                            // Campo da fazenda: confere de novo a fazenda, a vaga e se encosta (os anteriores já contam).
                            boolean partOk = !tile.blueprint().isPart() || tile.problem().isEmpty()
                                    && partProblem(village, tile.blueprint(), link, 0).isEmpty()
                                    && connectedNow(context.server(), village, tile, link);
                            if (again != null && again.problem().isEmpty() && partOk) {
                                // A variação sorteada deste lote (a mesma que o fantasma mostrou).
                                ConstructionSite site = VillageSavedData.get(context.server()).startConstruction(village,
                                        tile.blueprint().id(), new BlockCoord(again.x(), again.shape().y(), again.z()),
                                        ConstructionSite.REASON_PLAYER, again.rotation(), null);
                                if (tile.blueprint().isPart()) {
                                    site.setLinkedTo(link); // o campo fica ligado à fazenda
                                    VillageSavedData.get(context.server()).setDirty();
                                }
                                placed++;
                            }
                        }
                        if (placed > 0) {
                            VillageWork.schedule(context.server(), village); // já confere o material, sem esperar
                            // Grupo de variações: o nome do grupo ("Casa"), não o de cada variação.
                            Component name = Component.translatable(
                                    BlueprintLibrary.variants(payload.blueprintId()).getFirst().nameKey());
                            context.player().sendOverlayMessage(placed == 1
                                    ? Component.translatable("message.oldworld.placement.accepted", name)
                                    : Component.translatable("message.oldworld.placement.accepted_many", placed, name));
                        }
                    }
                    ServerPlayNetworking.send(context.player(), new PlacementResultPayload(result.villageId(),
                            result.blueprintId(), result.tiles(), result.minX(), result.minZ(), result.maxX(), result.maxZ(),
                            payload.confirm(), placed));
                }));

        // RUAS: o jogador arrasta uma rua reta na visão. Confere (Roads.check) e, ao soltar, faz na hora.
        ServerPlayNetworking.registerGlobalReceiver(PlaceRoadPayload.TYPE, (payload, context) ->
                VillageSavedData.get(context.server()).findById(payload.villageId()).ifPresent(village -> {
                    ServerLevel level = VillageWork.levelOf(context.server(), village);
                    Optional<RoadType> type = RoadType.defaultType();
                    if (level == null) {
                        return;
                    }
                    if (type.isEmpty()) {
                        ServerPlayNetworking.send(context.player(), new RoadResultPayload(village.id(), payload.x1(),
                                payload.z1(), payload.x1() + 1, payload.z1() + 1, 0, "no_type", payload.confirm(), false));
                        return;
                    }
                    Roads.Check check = Roads.check(level, village, type.get(), payload.x1(), payload.z1(),
                            payload.x2(), payload.z2());
                    boolean placed = false;
                    if (payload.confirm() && check.ok()) {
                        Roads.place(level, village, check.road());
                        placed = true;
                        context.player().sendOverlayMessage(Component.translatable("message.oldworld.road.placed",
                                check.road().length()));
                    }
                    Road road = check.road();
                    ServerPlayNetworking.send(context.player(), new RoadResultPayload(village.id(), road.minX(),
                            road.minZ(), road.maxX(), road.maxZ(), road.length(), check.problem(), payload.confirm(), placed));
                }));

        // RUAS: duplo clique numa construção = cercar ela (e as coladas nela) de rua.
        ServerPlayNetworking.registerGlobalReceiver(SurroundRoadPayload.TYPE, (payload, context) ->
                VillageSavedData.get(context.server()).findById(payload.villageId()).ifPresent(village -> {
                    ServerLevel level = VillageWork.levelOf(context.server(), village);
                    Optional<RoadType> type = RoadType.defaultType();
                    if (level == null || type.isEmpty()) {
                        return;
                    }
                    int placed = Roads.surround(level, village, type.get(), payload.x(), payload.z());
                    context.player().sendOverlayMessage(placed > 0
                            ? Component.translatable("message.oldworld.road.surrounded", placed)
                            : Component.translatable("message.oldworld.road.surround_failed"));
                }));

        // RUAS: apagar um trecho (botão "Apagar rua" no painel do trecho selecionado).
        ServerPlayNetworking.registerGlobalReceiver(DeleteRoadPayload.TYPE, (payload, context) ->
                VillageSavedData.get(context.server()).findById(payload.villageId()).ifPresent(village -> {
                    ServerLevel level = VillageWork.levelOf(context.server(), village);
                    if (level == null) {
                        return;
                    }
                    Optional<Road> road = village.roads().stream()
                            .filter(r -> r.minX() == payload.minX() && r.minZ() == payload.minZ()
                                    && r.maxX() == payload.maxX() && r.maxZ() == payload.maxZ())
                            .findFirst();
                    if (road.isPresent() && Roads.remove(level, village, road.get())) {
                        context.player().sendOverlayMessage(Component.translatable("message.oldworld.road.deleted",
                                road.get().length()));
                    }
                }));

        // H6.4: cancelar uma obra pedida pelo jogador que ainda não começou (botão no painel de informações).
        ServerPlayNetworking.registerGlobalReceiver(CancelConstructionPayload.TYPE, (payload, context) ->
                VillageSavedData.get(context.server()).findById(payload.villageId()).ifPresent(village -> {
                    ConstructionSite site = village.sites().stream()
                            .filter(s -> s.blueprintId().equals(payload.blueprintId()) && s.origin().x() == payload.x()
                                    && s.origin().y() == payload.y() && s.origin().z() == payload.z())
                            .findFirst().orElse(null);
                    Component name = Component.translatable(BlueprintLibrary.get(payload.blueprintId())
                            .map(Blueprint::nameKey).orElse(payload.blueprintId()));
                    if (site != null && VillageSavedData.get(context.server()).cancelConstruction(village, site)) {
                        VillageWork.schedule(context.server(), village);
                        context.player().sendOverlayMessage(
                                Component.translatable("message.oldworld.construction_cancelled", name));
                    } else {
                        context.player().sendOverlayMessage(
                                Component.translatable("message.oldworld.cannot_cancel", name));
                    }
                }));

        // O PINCEL do painel: a casa pronta troca para o próximo modelo do grupo, na hora e de graça.
        ServerPlayNetworking.registerGlobalReceiver(RestyleBuildingPayload.TYPE, (payload, context) ->
                VillageSavedData.get(context.server()).findById(payload.villageId()).ifPresent(village -> {
                    Building building = village.findBuilding(payload.buildingId());
                    Blueprint next = building == null ? null
                            : BlueprintLibrary.nextVariant(building.blueprintId()).orElse(null);
                    ServerLevel level = VillageWork.levelOf(context.server(), village);
                    if (building == null || next == null || level == null
                            || !VillageWork.restyle(level, VillageSavedData.get(context.server()), village, building, next)) {
                        context.player().sendOverlayMessage(Component.translatable("message.oldworld.cannot_restyle"));
                        return;
                    }
                    List<Blueprint> variants = BlueprintLibrary.variants(next.choiceId());
                    context.player().sendOverlayMessage(Component.translatable("message.oldworld.restyled",
                            Component.translatable(next.nameKey()), variants.indexOf(next) + 1, variants.size()));
                }));

        // Formato das construções (destaque ao passar o mouse na visão isométrica).
        ServerPlayNetworking.registerGlobalReceiver(RequestVillageBuildingsPayload.TYPE, (payload, context) ->
                VillageSavedData.get(context.server()).findById(payload.villageId()).ifPresent(village ->
                        ServerPlayNetworking.send(context.player(),
                                new VillageBuildingsPayload(village.id(), buildingShapes(context.server(), village)))));

        // Resumo da vila (painel do canto superior esquerdo): nome, workforce e as necessidades.
        // O workforce já vem calculado e salvo na vila: aqui só é lido (nada de contar entidades).
        ServerPlayNetworking.registerGlobalReceiver(RequestVillageSummaryPayload.TYPE, (payload, context) -> {
            Optional<Village> found = resolveVillage(context.player(), payload.villageId());
            if (found.isEmpty()) {
                if (payload.villageId() == RequestVillageSummaryPayload.CURRENT) {
                    ServerPlayNetworking.send(context.player(), VillageSummaryPayload.none());
                }
                return;
            }
            Village village = found.get();
            // Necessidades (H5.1): calculadas pela cópia dos baús, que o VillageChestScanner atualiza.
            // H5.6: a comida também leva o saldo por dia.
            int foodBalance = FoodBalance.of(village).balance();
            List<VillageSummaryPayload.NeedInfo> needs = VillageNeeds.reports(village).stream()
                    .map(report -> new VillageSummaryPayload.NeedInfo(report.type().id(), report.supply(), report.perDay(),
                            report.type() == NeedType.FOOD ? foodBalance : VillageSummaryPayload.NeedInfo.NO_BALANCE))
                    .toList();
            ServerPlayNetworking.send(context.player(),
                    new VillageSummaryPayload(village.id(), village.name(), village.workforce(), needs, village.material(),
                            VillageBuffs.happiness(context.server(), village), village.usedWorkforce(),
                            VillageWork.understaffed(context.server(), village)));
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
                    () -> player.sendOverlayMessage(Component.translatable("message.oldworld.not_in_village")));
        });

        // Quadro de tarefas da vila (painel de tarefas).
        ServerPlayNetworking.registerGlobalReceiver(RequestVillageTasksPayload.TYPE, (payload, context) -> {
            Optional<Village> found = resolveVillage(context.player(), payload.villageId());
            if (found.isEmpty()) {
                // Pediu "a vila onde estou" e não está em nenhuma: avisa, para o painel do HUD sumir.
                if (payload.villageId() == RequestVillageTasksPayload.CURRENT) {
                    ServerPlayNetworking.send(context.player(), VillageTasksPayload.none());
                }
                return;
            }
            sendTasks(context.player(), found.get());
        });

        // O jogador mudou a prioridade de uma tarefa no painel: salva, reparte o workforce na hora
        // (para o painel já mostrar a nova divisão) e manda o quadro atualizado.
        ServerPlayNetworking.registerGlobalReceiver(SetTaskPriorityPayload.TYPE, (payload, context) -> {
            VillageSavedData villages = VillageSavedData.get(context.server());
            villages.findById(payload.villageId()).ifPresent(village -> {
                ConstructionSite site = village.findSite(payload.taskKey());
                Building building = village.findBuildingByWorkKey(payload.taskKey());
                if (site != null) {
                    villages.setPriority(site, payload.priority());
                } else if (building != null && Workplaces.of(building).isPresent()) {
                    villages.setWorkPriority(village, building, payload.priority()); // local de trabalho (H5.2)
                } else {
                    return; // a tarefa acabou enquanto o jogador clicava
                }
                VillageWork.schedule(context.server(), village);
                sendTasks(context.player(), village);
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

    // Monta e manda o quadro de tarefas, na ordem em que o distribuidor atende
    // (prioridade maior primeiro; empate: a obra mais antiga primeiro).
    private static void sendTasks(ServerPlayer player, Village village) {
        ServerLevel level = VillageWork.levelOf(player.level().getServer(), village);
        if (level == null) {
            ServerPlayNetworking.send(player, new VillageTasksPayload(village.id(), village.name(), List.of()));
            return;
        }
        List<VillageTasksPayload.TaskInfo> tasks = new ArrayList<>();
        for (ConstructionSite site : village.sites()) {
            var plan = ConstructionPlans.get(level.getServer(), site.blueprintId());
            int clearSteps = plan.map(p -> p.clearOrder().size()).orElse(0);
            int buildSteps = plan.map(p -> p.buildOrder().size()).orElse(0);
            tasks.add(new VillageTasksPayload.TaskInfo(site.taskKey(), TaskType.BUILD.id(), site.priority(),
                    // Ainda não começou (esperando 100% do material) também aparece como parada.
                    !site.started() || site.isBlocked(level.getGameTime()), village.workforceOf(site.taskKey()),
                    site.status(), site.missing(),
                    new VillageTasksPayload.BuildInfo(site.blueprintId(), site.progress(), clearSteps, buildSteps,
                            site.reason())));
        }
        // H5.2: os locais de trabalho. A barra mostra o progresso do PRÓXIMO item produzido
        // (BuildInfo sem fase de limpeza: progress / ticks por item).
        for (Building building : village.buildings()) {
            Workplace workplace = Workplaces.of(building).orElse(null);
            if (workplace == null) {
                continue;
            }
            WorkplaceState state = village.workplace(building);
            tasks.add(new VillageTasksPayload.TaskInfo(building.workKey(), TaskType.WORK.id(), state.priority(),
                    // Faltando insumo (ex.: trigo): manda o que falta, para o painel mostrar "Faltam: ...".
                    false, village.workforceOf(building.workKey()), state.status(), state.missing(),
                    new VillageTasksPayload.BuildInfo(building.blueprintId(), state.progress(), 0,
                            workplace.produces() ? Workplaces.currentRecipe(level, village, workplace).workTicks() : 0, "")));
        }
        // A ordem do distribuidor: prioridade maior primeiro. sort é "estável": com a mesma
        // prioridade, mantém a ordem acima (obras na ordem da fila, depois os locais de trabalho).
        tasks.sort(Comparator.comparingInt(VillageTasksPayload.TaskInfo::priority).reversed());
        ServerPlayNetworking.send(player, new VillageTasksPayload(village.id(), village.name(), tasks));
    }

    // Junta tudo o que dá para mostrar sobre a construção (obra ou prédio pronto). null = não existe mais.
    @Nullable
    // O ALCANCE pelas ruas da construção pedida (só plantas com "reach"): anda pelas ruas a partir das que
    // encostam no lote dela (RoadReach). Vazio = a planta não tem alcance.
    private static Optional<BuildingReachPayload> reachOf(MinecraftServer server, Village village,
                                                          RequestBuildingInfoPayload request) {
        ConstructionSite site = request.site() ? village.findSiteOf(request.buildingId()) : null;
        Building building = request.site() ? null : village.findBuilding(request.buildingId());
        if (site == null && building == null) {
            return Optional.empty();
        }
        String blueprintId = site != null ? site.blueprintId() : building.blueprintId();
        BlockCoord origin = site != null ? site.origin() : building.origin();
        int rotation = site != null ? site.rotation() : building.rotation();
        int reach = BlueprintLibrary.get(blueprintId).map(Blueprint::reach).orElse(0);
        if (reach <= 0) {
            return Optional.empty();
        }
        return SiteFinder.chainArea(server, blueprintId, rotation).map(area -> {
            List<RoadReach.Cell> reached = VillageBuffs.reached(server, village, blueprintId, origin, rotation, reach);
            List<BuildingReachPayload.Cell> cells = reached.stream()
                    .map(c -> new BuildingReachPayload.Cell(c.x(), c.z(), c.distance())).toList();
            return new BuildingReachPayload(village.id(), request.buildingId(), request.site(), reach, cells,
                    affectedBy(server, village, reached));
        });
    }

    // As CASAS (prontas e obras) que a linha de alcance alcança: a rua em frente a elas foi alcançada.
    // (O mercado e o bar têm alcance, e o efeito deles é nas casas.)
    private static List<BuildingReachPayload.Target> affectedBy(MinecraftServer server, Village village,
                                                                List<RoadReach.Cell> reached) {
        List<BuildingReachPayload.Target> affected = new ArrayList<>();
        if (reached.isEmpty()) {
            return affected;
        }
        for (Building building : village.buildings()) {
            if (isHouseInReach(server, village, reached, building.blueprintId(), building.origin(), building.rotation())) {
                affected.add(new BuildingReachPayload.Target(building.id(), false));
            }
        }
        for (ConstructionSite site : village.sites()) {
            if (isHouseInReach(server, village, reached, site.blueprintId(), site.origin(), site.rotation())) {
                affected.add(new BuildingReachPayload.Target(site.buildingId(), true));
            }
        }
        return affected;
    }

    private static boolean isHouseInReach(MinecraftServer server, Village village, List<RoadReach.Cell> reached,
                                          String blueprintId, BlockCoord origin, int rotation) {
        return VillageBuffs.isHouseInReach(server, village, reached, blueprintId, origin, rotation);
    }

    private static BuildingInfoPayload buildingInfo(MinecraftServer server, Village village, RequestBuildingInfoPayload request) {
        ServerLevel level = VillageWork.levelOf(server, village);
        if (level == null) {
            return null;
        }
        // Pelo NÚMERO do prédio: a obra (site) ou o prédio pronto. Na melhoria, os dois têm o mesmo número.
        ConstructionSite site = request.site() ? village.findSiteOf(request.buildingId()) : null;
        Building building = request.site() ? null : village.findBuilding(request.buildingId());
        if (site == null && building == null) {
            return null;
        }
        BlockCoord origin = site != null ? site.origin() : building.origin();
        String blueprintId = site != null ? site.blueprintId() : building.blueprintId();
        int buildingId = request.buildingId();
        Blueprint blueprint = BlueprintLibrary.get(blueprintId).orElse(null);
        var plan = ConstructionPlans.get(server, blueprintId);
        int buildingLevel = blueprint != null ? blueprint.level() : 1;
        String category = blueprint != null ? blueprint.category().id() : "";
        String upgradeTo = blueprint != null && blueprint.upgrade() != null ? blueprint.upgrade().blueprintId() : "";

        // Quanto workforce o prédio dá para a vila (a casa = 2).
        int workforce = blueprint != null ? blueprint.workforce() : 0;

        if (site != null) {
            int workers = village.workforceOf(site.taskKey());
            boolean loaded = level.isLoaded(new BlockPos(origin.x(), origin.y(), origin.z()));
            return new BuildingInfoPayload(village.id(), blueprintId, origin.x(), origin.y(), origin.z(), true,
                    buildingLevel, category, upgradeTo, site.reason(), site.priority(),
                    site.started() ? site.status() : "queued", site.missing(),
                    site.progress(), plan.map(p -> p.clearOrder().size()).orElse(0),
                    plan.map(p -> p.buildOrder().size()).orElse(0), 0,
                    workers, 1, "", Map.of(), Map.of(), workforce, fieldsInfo(server, village, blueprint, origin), "",
                    buildingId);
        }

        // Prédio pronto: se for local de trabalho, o workforce nele, a receita e o progresso.
        Workplace workplace = Workplaces.of(building).orElse(null);
        int workers = 0;
        int priority = 0;
        String status = "";
        Map<String, Integer> missing = Map.of();
        int progress = 0;
        int cycleTicks = 0;
        Map<String, Integer> inputs = Map.of();
        Map<String, Integer> outputs = Map.of();
        if (workplace != null) {
            workers = village.workforceOf(building.workKey());
            WorkplaceState state = village.workplaces().get(building.workKey());
            if (state != null) {
                priority = state.priority();
                status = state.status();
                missing = state.missing();
                progress = state.progress();
            }
            if (workplace.produces()) {
                ProductionRecipe recipe = Workplaces.currentRecipe(level, village, workplace);
                cycleTicks = recipe.workTicks();
                inputs = recipe.inputs();
                outputs = recipe.outputs();
            }
        }
        return new BuildingInfoPayload(village.id(), blueprintId, origin.x(), origin.y(), origin.z(), false,
                buildingLevel, category, upgradeTo, "", priority, status, missing, progress, 0, 0, cycleTicks,
                workers, workplace != null ? workplace.workers() : 0, workplace != null ? workplace.profession() : "",
                inputs, outputs, workforce, fieldsInfo(server, village, blueprint, origin),
                BlueprintLibrary.nextVariant(blueprintId).map(Blueprint::id).orElse(""), buildingId);
    }

    // Os campos ligados ao prédio (a fazenda), para o painel mostrar "Campos: N/20" e o botão de plantar.
    private static BuildingInfoPayload.FieldsInfo fieldsInfo(MinecraftServer server, Village village,
                                                             @Nullable Blueprint blueprint, BlockCoord origin) {
        if (blueprint == null || blueprint.fields() == null) {
            return BuildingInfoPayload.FieldsInfo.NONE;
        }
        Blueprint.Fields fields = blueprint.fields();
        var plan = ConstructionPlans.get(server, fields.blueprintId());
        return new BuildingInfoPayload.FieldsInfo(fields.blueprintId(), village.linkedCount(origin, fields.blueprintId()),
                fields.max(), fields.icon(), plan.map(p -> p.size().getX()).orElse(1),
                plan.map(p -> p.size().getZ()).orElse(1));
    }

    // Planta que é PARTE de outra (o campo): o prédio principal "link" existe e ainda tem vaga para mais
    // "extra" campos? "" = pode; "no_link" = a fazenda não existe; "fields_full" = já tem o máximo.
    private static String partProblem(Village village, Blueprint part, @Nullable BlockCoord link, int extra) {
        if (link == null || part.partOf() == null) {
            return "no_link";
        }
        boolean exists = village.buildings().stream().anyMatch(b -> b.blueprintId().equals(part.partOf())
                && b.origin().equals(link))
                || village.sites().stream().anyMatch(s -> s.blueprintId().equals(part.partOf()) && s.origin().equals(link));
        Blueprint.Fields fields = BlueprintLibrary.get(part.partOf()).map(Blueprint::fields).orElse(null);
        if (!exists || fields == null) {
            return "no_link";
        }
        return village.linkedCount(link, part.id()) + extra >= fields.max() ? "fields_full" : "";
    }

    // Um campo, sozinho, encosta na fazenda ou num campo dela AGORA? (usado ao confirmar, um por um)
    private static boolean connectedNow(MinecraftServer server, Village village, TileCheck tile, @Nullable BlockCoord link) {
        List<TileCheck> one = new ArrayList<>(List.of(tile));
        markNotConnected(server, village, tile.blueprint(), link, one);
        return one.getFirst().problem().isEmpty();
    }

    // O "x,y,z" do pacote como posição (ou null).
    @Nullable
    private static BlockCoord parseLink(String link) {
        String[] parts = link.split(",");
        if (parts.length != 3) {
            return null;
        }
        try {
            return new BlockCoord(Integer.parseInt(parts[0].trim()), Integer.parseInt(parts[1].trim()),
                    Integer.parseInt(parts[2].trim()));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    // O formato de cada prédio pronto e de cada obra (as obras primeiro: numa melhoria, a obra e o
    // prédio antigo ocupam o mesmo lugar, e o destaque deve mostrar a obra).
    // As plantas de nível 1 com nome no padrão (cultura)_(função)_(nome), em ordem de categoria
    // (casa, trabalho, estrutura...) e depois de id. Planta cujo .nbt não carrega fica de fora.
    private static List<BlueprintCatalogPayload.Entry> blueprintCatalog(MinecraftServer server, Village village) {
        List<BlueprintCatalogPayload.Entry> entries = new ArrayList<>();
        // Um GRUPO de variações vira um botão só (o id do grupo); os dados vêm da primeira variação.
        Set<String> seen = new HashSet<>();
        BlueprintLibrary.all().stream()
                .filter(blueprint -> blueprint.level() == 1 && blueprint.namingProblem() == null && !blueprint.isPart())
                // O centro nasce com a vila (StarterVillage): o jogador não escolhe no menu.
                .filter(blueprint -> blueprint.category() != BuildingCategory.CENTER)
                .sorted(Comparator.comparing((Blueprint blueprint) -> blueprint.category().ordinal())
                        .thenComparing(Blueprint::choiceId).thenComparing(Blueprint::id))
                .filter(blueprint -> seen.add(blueprint.choiceId()))
                .forEach(blueprint -> ConstructionPlans.get(server, blueprint.id()).ifPresent(plan -> {
                    List<String> variants = BlueprintLibrary.variants(blueprint.choiceId()).stream()
                            .map(Blueprint::id).toList();
                    entries.add(new BlueprintCatalogPayload.Entry(blueprint.choiceId(), blueprint.category().id(),
                            plan.size().getX(), plan.size().getY(), plan.size().getZ(), blueprint.material(),
                            blueprint.modular(), iconOf(blueprint), variants));
                }));
        return entries;
    }

    // O ícone do botão da planta: o do JSON ("icon"); senão o posto de trabalho; senão um pela categoria.
    private static String iconOf(Blueprint blueprint) {
        if (blueprint.icon() != null) {
            return blueprint.icon();
        }
        if (blueprint.workplace() != null && !blueprint.workplace().workstation().isEmpty()) {
            return blueprint.workplace().workstation();
        }
        return switch (blueprint.category()) {
            case HOUSE -> "minecraft:oak_door";
            case STRUT -> "minecraft:barrel";
            case STORAGE -> "minecraft:chest";
            default -> "minecraft:bricks";
        };
    }

    // Confere um lugar escolhido pelo jogador. null = planta desconhecida (nada para desenhar).
    // Só aceita plantas que aparecem no menu de construção: nível 1 e nome no padrão.
    // Um lote conferido: o canto, o giro, o fantasma (com a altura do chão) e o motivo ("" = pode).
    private record TileCheck(Blueprint blueprint, int x, int z, int rotation, VillageBuildingsPayload.Shape shape,
                             String problem) {
    }

    private static @Nullable PlacementResultPayload checkPlacement(MinecraftServer server, Village village,
                                                                   CheckPlacementPayload payload) {
        List<TileCheck> tiles = placementTiles(server, village, payload);
        if (tiles.isEmpty()) {
            return null;
        }
        // O retângulo de todos os lotes no chão (para a borda da área).
        int minX = Integer.MAX_VALUE;
        int minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE;
        int maxZ = Integer.MIN_VALUE;
        List<PlacementResultPayload.Tile> result = new ArrayList<>();
        for (TileCheck tile : tiles) {
            VillageBuildingsPayload.Shape shape = tile.shape();
            minX = Math.min(minX, shape.x());
            minZ = Math.min(minZ, shape.z());
            maxX = Math.max(maxX, shape.x() + shape.sizeX());
            maxZ = Math.max(maxZ, shape.z() + shape.sizeZ());
            result.add(new PlacementResultPayload.Tile(shape, tile.problem()));
        }
        return new PlacementResultPayload(village.id(), payload.blueprintId(), result, minX, minZ, maxX, maxZ,
                payload.confirm(), 0);
    }

    // Os lotes do pedido, já conferidos. O canto que o cliente manda é o do fantasma SEM giro, centrado no
    // mouse; daí sai o MEIO (onde o mouse está).
    //  - Perto de uma RUA: a construção gira e encosta nela (SiteFinder.alignToRoad). Arrastando, os lotes
    //    seguem AO LONGO da rua, colados (modulares) ou com o caminho entre eles.
    //  - Longe das ruas: sem giro; arrastando, enche a área em grade (SiteFinder.tiles), como antes.
    // GRUPO de variações (as casas): cada lote recebe uma variação sorteada (BlueprintLibrary.pickVariants). As
    // variações têm o mesmo tamanho, então a conta dos lotes usa a primeira delas.
    private static List<TileCheck> placementTiles(MinecraftServer server, Village village, CheckPlacementPayload payload) {
        List<Blueprint> variants = BlueprintLibrary.variants(payload.blueprintId());
        Blueprint blueprint = variants.isEmpty() ? null : variants.getFirst();
        ServerLevel level = VillageWork.levelOf(server, village);
        Optional<ConstructionPlans.Plan> base = blueprint == null ? Optional.empty()
                : ConstructionPlans.get(server, blueprint.id());
        if (blueprint == null || level == null || base.isEmpty()) {
            return List.of();
        }
        double halfX = base.get().size().getX() / 2;
        double halfZ = base.get().size().getZ() / 2;
        double startCx = payload.x() + halfX;
        double startCz = payload.z() + halfZ;
        double endCx = payload.endX() + halfX;
        double endCz = payload.endZ() + halfZ;

        List<int[]> corners = new ArrayList<>(); // {x, z, giro}
        // Parte de outra planta (o campo 3x3): não se alinha com rua (não tem frente).
        Optional<SiteFinder.Aligned> aligned = blueprint.isPart() ? Optional.empty()
                : SiteFinder.alignToRoad(server, village, blueprint, startCx, startCz);
        if (aligned.isPresent()) {
            SiteFinder.Aligned a = aligned.get();
            SiteFinder.Area rel = SiteFinder.chainArea(server, blueprint.id(), a.rotation()).orElseThrow();
            int gap = blueprint.modular() ? 0 : SiteFinder.MARGIN;
            int step = (a.alongX() ? rel.maxX() - rel.minX() : rel.maxZ() - rel.minZ()) + gap;
            double moved = a.alongX() ? endCx - startCx : endCz - startCz;
            int count = Math.min(MAX_PLACEMENT_TILES, (int) (Math.abs(moved) / step) + 1);
            int dir = moved >= 0 ? 1 : -1;
            for (int i = 0; i < count; i++) {
                corners.add(a.alongX()
                        ? new int[]{a.x() + dir * i * step, a.z(), a.rotation()}
                        : new int[]{a.x(), a.z() + dir * i * step, a.rotation()});
            }
        } else {
            // Campo da fazenda: os cantos GRUDAM na grade do tamanho do campo, a partir do canto da fazenda
            // (a fazenda 9x9 = 3 campos 3x3 de lado): o campo sempre fica alinhado e encostado certinho.
            int[] start = {payload.x(), payload.z()};
            int[] end = {payload.endX(), payload.endZ()};
            BlockCoord mainLink = blueprint.isPart() ? parseLink(payload.link()) : null;
            if (mainLink != null) {
                int sx = base.get().size().getX();
                int sz = base.get().size().getZ();
                start = new int[]{snap(start[0], mainLink.x(), sx), snap(start[1], mainLink.z(), sz)};
                end = new int[]{snap(end[0], mainLink.x(), sx), snap(end[1], mainLink.z(), sz)};
            }
            for (int[] corner : SiteFinder.tiles(server, blueprint, start[0], start[1], end[0], end[1], MAX_PLACEMENT_TILES)) {
                corners.add(new int[]{corner[0], corner[1], 0});
            }
        }
        List<TileCheck> tiles = new ArrayList<>();
        BlockCoord link = blueprint.isPart() ? parseLink(payload.link()) : null;
        // O sorteio usa a distância até o PRIMEIRO lote (enquanto o jogador arrasta, cada lote mantém a casa)
        // e evita repetir a casa dos 2 lotes anteriores e das 2 últimas casas da vila.
        List<int[]> offsets = new ArrayList<>();
        for (int[] corner : corners) {
            offsets.add(new int[]{corner[0] - corners.getFirst()[0], corner[1] - corners.getFirst()[1]});
        }
        List<Blueprint> picked = BlueprintLibrary.pickVariants(variants, payload.seed(), offsets,
                BlueprintLibrary.recentOfGroup(village, payload.blueprintId()));
        for (int t = 0; t < corners.size(); t++) {
            int[] corner = corners.get(t);
            Blueprint variant = picked.get(t);
            TileCheck tile = checkTile(server, village, variant, corner[0], corner[1], corner[2]);
            if (tile == null) {
                return List.of();
            }
            tiles.add(tile);
        }
        if (!blueprint.isPart()) {
            return tiles;
        }
        // Campo da fazenda: 1) tem que ENCOSTAR (de lado) na fazenda ou num campo dela, em cadeia (também pelos
        // campos desta área que encostam); 2) a fazenda tem que existir e ter vaga (contando os desta área).
        markNotConnected(server, village, blueprint, link, tiles);
        int okParts = 0;
        for (int i = 0; i < tiles.size(); i++) {
            TileCheck tile = tiles.get(i);
            if (!tile.problem().isEmpty()) {
                continue;
            }
            String part = partProblem(village, blueprint, link, okParts);
            if (!part.isEmpty()) {
                tiles.set(i, new TileCheck(tile.blueprint(), tile.x(), tile.z(), tile.rotation(), tile.shape(), part));
            } else {
                okParts++;
            }
        }
        return tiles;
    }

    // Puxa uma coordenada para a grade de passo "size" que começa em "origin" (o mais perto).
    private static int snap(int value, int origin, int size) {
        return origin + Math.round((value - origin) / (float) size) * size;
    }

    // Marca "not_connected" nos campos que não encostam na fazenda nem em nenhum campo dela (nem, em cadeia, em
    // outro campo desta área que encoste).
    private static void markNotConnected(MinecraftServer server, Village village, Blueprint part,
                                         @Nullable BlockCoord link, List<TileCheck> tiles) {
        if (link == null) {
            return; // partProblem já diz "no_link"
        }
        List<SiteFinder.Area> connected = new ArrayList<>();
        for (Building b : village.buildings()) {
            if (b.origin().equals(link) && b.blueprintId().equals(part.partOf()) || link.equals(b.linkedTo())) {
                SiteFinder.chainArea(server, b.blueprintId(), b.rotation())
                        .ifPresent(a -> connected.add(a.offset(b.origin().x(), b.origin().z())));
            }
        }
        for (ConstructionSite s : village.sites()) {
            if (s.origin().equals(link) && s.blueprintId().equals(part.partOf()) || link.equals(s.linkedTo())) {
                SiteFinder.chainArea(server, s.blueprintId(), s.rotation())
                        .ifPresent(a -> connected.add(a.offset(s.origin().x(), s.origin().z())));
            }
        }
        boolean[] reached = new boolean[tiles.size()];
        boolean changed = true;
        while (changed) {
            changed = false;
            for (int i = 0; i < tiles.size(); i++) {
                TileCheck tile = tiles.get(i);
                if (reached[i] || !tile.problem().isEmpty()) {
                    continue;
                }
                SiteFinder.Area area = new SiteFinder.Area(tile.x(), tile.z(), tile.x() + tile.shape().sizeX(),
                        tile.z() + tile.shape().sizeZ());
                if (connected.stream().anyMatch(area::touches)) {
                    reached[i] = true;
                    connected.add(area);
                    changed = true;
                }
            }
        }
        for (int i = 0; i < tiles.size(); i++) {
            TileCheck tile = tiles.get(i);
            if (!reached[i] && tile.problem().isEmpty()) {
                tiles.set(i, new TileCheck(tile.blueprint(), tile.x(), tile.z(), tile.rotation(), tile.shape(),
                        "not_connected"));
            }
        }
    }

    // Confere UM lote (canto e giro): terreno e se a planta pode ser escolhida.
    private static @Nullable TileCheck checkTile(MinecraftServer server, Village village, Blueprint blueprint,
                                                 int x, int z, int rotation) {
        ServerLevel level = VillageWork.levelOf(server, village);
        if (level == null) {
            return null;
        }
        SiteFinder.Spot spot = SiteFinder.checkSpot(level, village, blueprint, x, z, rotation);
        Optional<VillageBuildingsPayload.Shape> shape = shapeOf(server, blueprint.id(), new BlockCoord(x, spot.y(), z),
                true, rotation, 0, true);
        if (shape.isEmpty()) {
            return null;
        }
        // Ordem dos motivos: planta que o jogador não pode escolher, depois o terreno.
        String problem = blueprint.level() != 1 || blueprint.namingProblem() != null ? "invalid"
                : spot.ok() ? "" : spot.problem();
        return new TileCheck(blueprint, x, z, rotation, shape.get(), problem);
    }

    // No máximo quantas construções de uma vez numa área (arrastar o mouse).
    private static final int MAX_PLACEMENT_TILES = 64;

    // Obras vão COM os blocos (o cliente desenha o fantasma do que falta, H6.4); prédios prontos, só os bits.
    private static List<VillageBuildingsPayload.Shape> buildingShapes(MinecraftServer server, Village village) {
        List<VillageBuildingsPayload.Shape> shapes = new ArrayList<>();
        village.sites().forEach(site -> shapeOf(server, site.blueprintId(), site.origin(), true, site.rotation(),
                site.buildingId(), true).ifPresent(shapes::add));
        village.buildings().forEach(building -> shapeOf(server, building.blueprintId(), building.origin(), false,
                building.rotation(), building.id(), false).ifPresent(shapes::add));
        // Os trechos de rua vão DEPOIS das construções (o mouse em cima de uma construção acha ela primeiro).
        ServerLevel level = VillageWork.levelOf(server, village);
        if (level != null) {
            village.roads().forEach(road -> Roads.shapeOf(level, road).ifPresent(shapes::add));
        }
        return shapes;
    }

    // O formato de uma planta com o canto em "origin". withStates = manda também o bloco de cada posição.
    private static Optional<VillageBuildingsPayload.Shape> shapeOf(MinecraftServer server, String blueprintId,
                                                                   BlockCoord origin, boolean withStates,
                                                                   int rotation, int buildingId, boolean site) {
        return ConstructionPlans.get(server, blueprintId, rotation).map(plan -> {
            int sx = plan.size().getX();
            int sy = plan.size().getY();
            int sz = plan.size().getZ();
            byte[] solid = new byte[(sx * sy * sz + 7) / 8];
            BlockState[] byIndex = new BlockState[sx * sy * sz];
            plan.target().forEach((pos, state) -> {
                // Todo bloco da planta que não é ar (a silhueta do campo inclui o trigo e a água).
                if (!state.isAir() && pos.getX() >= 0 && pos.getY() >= 0 && pos.getZ() >= 0
                        && pos.getX() < sx && pos.getY() < sy && pos.getZ() < sz) {
                    int i = VillageBuildingsPayload.Shape.index(pos.getX(), pos.getY(), pos.getZ(), sx, sz);
                    solid[i >> 3] |= (byte) (1 << (i & 7));
                    byIndex[i] = state;
                }
            });
            List<BlockState> states = new ArrayList<>();
            if (withStates) {
                for (BlockState state : byIndex) { // na ordem dos bits
                    if (state != null) {
                        states.add(state);
                    }
                }
            }
            return new VillageBuildingsPayload.Shape(blueprintId, origin.x(), origin.y(), origin.z(), sx, sy, sz, solid,
                    states, buildingId, site);
        });
    }
}
