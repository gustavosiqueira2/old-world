package com.villagemod.registry;

import com.villagemod.core.economy.ProductionRecipe;
import com.villagemod.core.construction.BlueprintLibrary;
import com.villagemod.core.construction.Blueprint;
import com.villagemod.network.BuildingInfoPayload;
import com.villagemod.network.RequestBuildingInfoPayload;
import net.minecraft.server.MinecraftServer;
import com.villagemod.core.village.BlockCoord;
import com.villagemod.network.VillageBuildingsPayload;
import com.villagemod.network.RequestVillageBuildingsPayload;
import com.villagemod.core.need.NeedType;
import com.villagemod.world.FoodBalance;
import com.villagemod.content.entity.SettlerEntity;
import com.villagemod.core.construction.Building;
import com.villagemod.core.construction.ConstructionSite;
import com.villagemod.core.construction.Workplace;
import com.villagemod.core.work.WorkplaceState;
import com.villagemod.world.Workplaces;
import com.villagemod.core.village.DailySchedule;
import com.villagemod.core.village.SettlerKind;
import com.villagemod.core.village.Village;
import com.villagemod.core.work.TaskType;
import com.villagemod.network.OpenVillageViewPayload;
import com.villagemod.network.RequestOpenVillageViewPayload;
import com.villagemod.network.RequestVillageInventoryPayload;
import com.villagemod.network.RequestVillageResidentsPayload;
import com.villagemod.network.RequestVillageSummaryPayload;
import com.villagemod.network.RequestVillageTasksPayload;
import com.villagemod.network.SetTaskPriorityPayload;
import com.villagemod.network.VillageInventoryPayload;
import com.villagemod.network.VillageResidentsPayload;
import com.villagemod.network.VillageSummaryPayload;
import com.villagemod.network.VillageTasksPayload;
import com.villagemod.world.ConstructionPlans;
import com.villagemod.world.VillageChestScanner;
import com.villagemod.world.VillageChests;
import com.villagemod.world.VillageNeeds;
import com.villagemod.world.VillageSavedData;
import com.villagemod.world.VillageWork;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Item;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

// Registra os pacotes de rede do mod e o que o SERVIDOR faz quando recebe cada pedido.
// Todo pacote precisa ser registrado nos DOIS lados (servidor e cliente), por isso fica no código comum.
public final class ModNetworking {
    private ModNetworking() {
    }

    public static void initialize() {
        // clientbound = do servidor para o cliente.
        PayloadTypeRegistry.clientboundPlay().register(OpenVillageViewPayload.TYPE, OpenVillageViewPayload.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(VillageInventoryPayload.TYPE, VillageInventoryPayload.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(VillageTasksPayload.TYPE, VillageTasksPayload.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(VillageSummaryPayload.TYPE, VillageSummaryPayload.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(VillageResidentsPayload.TYPE, VillageResidentsPayload.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(VillageBuildingsPayload.TYPE, VillageBuildingsPayload.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(BuildingInfoPayload.TYPE, BuildingInfoPayload.STREAM_CODEC);
        // serverbound = do cliente para o servidor.
        PayloadTypeRegistry.serverboundPlay().register(RequestVillageInventoryPayload.TYPE, RequestVillageInventoryPayload.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(RequestVillageTasksPayload.TYPE, RequestVillageTasksPayload.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(RequestOpenVillageViewPayload.TYPE, RequestOpenVillageViewPayload.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(RequestVillageSummaryPayload.TYPE, RequestVillageSummaryPayload.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(RequestVillageResidentsPayload.TYPE, RequestVillageResidentsPayload.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(SetTaskPriorityPayload.TYPE, SetTaskPriorityPayload.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(RequestVillageBuildingsPayload.TYPE, RequestVillageBuildingsPayload.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(RequestBuildingInfoPayload.TYPE, RequestBuildingInfoPayload.STREAM_CODEC);

        // Tudo sobre uma construção clicada na visão (painel do canto inferior direito).
        ServerPlayNetworking.registerGlobalReceiver(RequestBuildingInfoPayload.TYPE, (payload, context) ->
                VillageSavedData.get(context.server()).findById(payload.villageId()).ifPresent(village -> {
                    BuildingInfoPayload info = buildingInfo(context.server(), village, payload);
                    if (info != null) {
                        ServerPlayNetworking.send(context.player(), info);
                    }
                }));

        // Formato das construções (destaque ao passar o mouse na visão isométrica).
        ServerPlayNetworking.registerGlobalReceiver(RequestVillageBuildingsPayload.TYPE, (payload, context) ->
                VillageSavedData.get(context.server()).findById(payload.villageId()).ifPresent(village ->
                        ServerPlayNetworking.send(context.player(),
                                new VillageBuildingsPayload(village.id(), buildingShapes(context.server(), village)))));

        // Resumo da vila (painel do canto superior esquerdo): nome, adultos e crianças; e as necessidades.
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
            // Necessidades (H5.1): calculadas pela cópia dos baús, que o VillageChestScanner atualiza.
            // H5.6: a comida também leva o saldo por dia.
            int foodBalance = FoodBalance.of(village).balance();
            List<VillageSummaryPayload.NeedInfo> needs = VillageNeeds.reports(village).stream()
                    .map(report -> new VillageSummaryPayload.NeedInfo(report.type().id(), report.supply(), report.perDay(),
                            report.type() == NeedType.FOOD ? foodBalance : VillageSummaryPayload.NeedInfo.NO_BALANCE))
                    .toList();
            ServerPlayNetworking.send(context.player(),
                    new VillageSummaryPayload(village.id(), village.name(), adults, children, needs));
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

        // O jogador mudou a prioridade de uma tarefa no painel: salva, reparte o trabalho na hora
        // (para o painel já mostrar quem foi para onde) e manda o quadro atualizado.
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

        // Moradores da vila e o que cada um está fazendo (painel de moradores).
        ServerPlayNetworking.registerGlobalReceiver(RequestVillageResidentsPayload.TYPE, (payload, context) -> {
            Optional<Village> found = resolveVillage(context.player(), payload.villageId());
            if (found.isEmpty()) {
                if (payload.villageId() == RequestVillageResidentsPayload.CURRENT) {
                    ServerPlayNetworking.send(context.player(), VillageResidentsPayload.none());
                }
                return;
            }
            sendResidents(context.player(), found.get());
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
            UUID workerId = village.workerOf(site.taskKey());
            Entity worker = workerId == null ? null : level.getEntity(workerId);
            tasks.add(new VillageTasksPayload.TaskInfo(site.taskKey(), TaskType.BUILD.id(), site.priority(),
                    // Ainda não começou (esperando 100% do material) também aparece como parada.
                    !site.started() || site.isBlocked(level.getGameTime()), workerInfo(worker), site.status(), site.missing(),
                    materials(level, village, site, worker),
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
            List<UUID> workers = village.workersOf(building.workKey());
            Entity worker = workers.isEmpty() ? null : level.getEntity(workers.getFirst());
            tasks.add(new VillageTasksPayload.TaskInfo(building.workKey(), TaskType.WORK.id(), state.priority(),
                    // Faltando insumo (ex.: trigo): manda o que falta, para o painel mostrar "Faltam: ...".
                    false, workerInfo(worker), state.status(), state.missing(), List.of(),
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
    private static BuildingInfoPayload buildingInfo(MinecraftServer server, Village village, RequestBuildingInfoPayload request) {
        ServerLevel level = VillageWork.levelOf(server, village);
        if (level == null) {
            return null;
        }
        BlockCoord origin = new BlockCoord(request.x(), request.y(), request.z());
        String blueprintId = request.blueprintId();
        ConstructionSite site = village.sites().stream()
                .filter(s -> s.blueprintId().equals(blueprintId) && s.origin().equals(origin))
                .findFirst().orElse(null);
        Building building = village.buildings().stream()
                .filter(b -> b.blueprintId().equals(blueprintId) && b.origin().equals(origin))
                .findFirst().orElse(null);
        if (site == null && building == null) {
            return null;
        }
        Blueprint blueprint = BlueprintLibrary.get(blueprintId).orElse(null);
        var plan = ConstructionPlans.get(server, blueprintId);
        int buildingLevel = blueprint != null ? blueprint.level() : 1;
        String category = blueprint != null ? blueprint.category().id() : "";
        String upgradeTo = blueprint != null && blueprint.upgrade() != null ? blueprint.upgrade().blueprintId() : "";

        // Camas: quantas a planta tem e quem dorme nelas (morador com a cama dentro da caixa do prédio).
        int beds = plan.map(ConstructionPlans.Plan::beds).orElse(0);
        List<String> bedOwners = new ArrayList<>();
        if (site == null && plan.isPresent()) {
            var size = plan.get().size();
            for (UUID resident : village.residents()) {
                if (level.getEntity(resident) instanceof SettlerEntity settler && settler.getBedPos() != null) {
                    BlockPos bed = settler.getBedPos();
                    if (bed.getX() >= origin.x() && bed.getY() >= origin.y() && bed.getZ() >= origin.z()
                            && bed.getX() < origin.x() + size.getX() && bed.getY() < origin.y() + size.getY()
                            && bed.getZ() < origin.z() + size.getZ()) {
                        bedOwners.add(settler.getName().getString());
                    }
                }
            }
        }

        if (site != null) {
            UUID workerId = village.workerOf(site.taskKey());
            Entity worker = workerId == null ? null : level.getEntity(workerId);
            List<VillageTasksPayload.WorkerInfo> workers = worker == null ? List.of() : List.of(workerInfo(worker));
            boolean loaded = level.isLoaded(new BlockPos(origin.x(), origin.y(), origin.z()));
            return new BuildingInfoPayload(village.id(), blueprintId, origin.x(), origin.y(), origin.z(), true,
                    buildingLevel, category, upgradeTo, site.reason(), site.priority(),
                    site.started() ? site.status() : "queued", site.missing(),
                    site.progress(), plan.map(p -> p.clearOrder().size()).orElse(0),
                    plan.map(p -> p.buildOrder().size()).orElse(0), 0,
                    workers, 1, "", Map.of(), Map.of(), beds, List.of(),
                    loaded ? materials(level, village, site, worker) : List.of());
        }

        // Prédio pronto: se for local de trabalho, os trabalhadores, a receita e o progresso.
        Workplace workplace = Workplaces.of(building).orElse(null);
        List<VillageTasksPayload.WorkerInfo> workers = new ArrayList<>();
        int priority = 0;
        String status = "";
        Map<String, Integer> missing = Map.of();
        int progress = 0;
        int cycleTicks = 0;
        Map<String, Integer> inputs = Map.of();
        Map<String, Integer> outputs = Map.of();
        if (workplace != null) {
            for (UUID id : village.workersOf(building.workKey())) {
                workers.add(workerInfo(level.getEntity(id)));
            }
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
                inputs, outputs, beds, bedOwners, List.of());
    }

    // O formato de cada prédio pronto e de cada obra (as obras primeiro: numa melhoria, a obra e o
    // prédio antigo ocupam o mesmo lugar, e o destaque deve mostrar a obra).
    private static List<VillageBuildingsPayload.Shape> buildingShapes(MinecraftServer server, Village village) {
        List<VillageBuildingsPayload.Shape> shapes = new ArrayList<>();
        village.sites().forEach(site -> shapeOf(server, site.blueprintId(), site.origin()).ifPresent(shapes::add));
        village.buildings().forEach(building ->
                shapeOf(server, building.blueprintId(), building.origin()).ifPresent(shapes::add));
        return shapes;
    }

    private static Optional<VillageBuildingsPayload.Shape> shapeOf(MinecraftServer server, String blueprintId, BlockCoord origin) {
        return ConstructionPlans.get(server, blueprintId).map(plan -> {
            int sx = plan.size().getX();
            int sy = plan.size().getY();
            int sz = plan.size().getZ();
            byte[] solid = new byte[(sx * sy * sz + 7) / 8];
            plan.target().forEach((pos, state) -> {
                // Todo bloco da planta que não é ar (a silhueta do campo inclui o trigo e a água).
                if (!state.isAir() && pos.getX() >= 0 && pos.getY() >= 0 && pos.getZ() >= 0
                        && pos.getX() < sx && pos.getY() < sy && pos.getZ() < sz) {
                    int i = VillageBuildingsPayload.Shape.index(pos.getX(), pos.getY(), pos.getZ(), sx, sz);
                    solid[i >> 3] |= (byte) (1 << (i & 7));
                }
            });
            return new VillageBuildingsPayload.Shape(blueprintId, origin.x(), origin.y(), origin.z(), sx, sy, sz, solid);
        });
    }

    private static VillageTasksPayload.WorkerInfo workerInfo(@Nullable Entity worker) {
        if (worker instanceof SettlerEntity settler) {
            return new VillageTasksPayload.WorkerInfo(settler.getName().getString(), settler.getKind().id(), settler.getVariant());
        }
        return VillageTasksPayload.WorkerInfo.NONE;
    }

    // Monta e manda a lista de moradores com o que cada um está fazendo agora.
    private static void sendResidents(ServerPlayer player, Village village) {
        ServerLevel level = VillageWork.levelOf(player.level().getServer(), village);
        List<VillageResidentsPayload.ResidentInfo> residents = new ArrayList<>();
        for (UUID resident : village.residents()) {
            Entity entity = level == null ? null : level.getEntity(resident);
            if (!(entity instanceof SettlerEntity settler)) {
                // Longe (não carregado): não dá para saber o nome; o tipo vem do que a vila guardou.
                String kind = village.residentKinds().getOrDefault(resident, SettlerKind.MAN.id());
                residents.add(new VillageResidentsPayload.ResidentInfo("", kind, 0, "away", "", "", village.isHungry(resident)));
                continue;
            }
            String task = village.taskOf(resident);
            ConstructionSite site = task == null ? null : village.findSite(task);
            // H5.2: vaga num local de trabalho. O rótulo leva a profissão e a planta: "baker|villagemod:e_fac_bread".
            Building workBuilding = task == null ? null : village.findBuildingByWorkKey(task);
            Workplace workplace = workBuilding == null ? null : Workplaces.of(workBuilding).orElse(null);
            String activity;
            if (settler.getKind() == SettlerKind.CHILD) {
                activity = "child";
            } else if (settler.isSleeping()) {
                activity = "sleeping";
            } else if (site != null || workplace != null) {
                activity = "working";
            } else if (DailySchedule.isGatheringTime(level.getOverworldClockTime())) {
                activity = "gathering";
            } else {
                activity = "idle";
            }
            residents.add(new VillageResidentsPayload.ResidentInfo(settler.getName().getString(), settler.getKind().id(),
                    settler.getVariant(), activity,
                    site != null ? TaskType.BUILD.id() : workplace != null ? TaskType.WORK.id() : "",
                    site != null ? site.blueprintId()
                            : workplace != null ? workplace.profession() + "|" + workBuilding.blueprintId() : "",
                    village.isHungry(resident)));
        }
        ServerPlayNetworking.send(player, new VillageResidentsPayload(village.id(), village.name(), residents));
    }

    // TODOS os materiais que a obra ainda vai gastar, e quanto a vila tem de cada um
    // (baús da vila + o que o trabalhador da obra já está carregando).
    // Só calcula se a obra estiver carregada: ler blocos de um pedaço do mundo descarregado
    // obrigaria o jogo a carregá-lo, o que pesa no servidor. Nesse caso devolve a lista vazia.
    private static List<VillageTasksPayload.MaterialInfo> materials(ServerLevel level, Village village,
                                                                    ConstructionSite site, @Nullable Entity worker) {
        BlockPos origin = new BlockPos(site.origin().x(), site.origin().y(), site.origin().z());
        var plan = ConstructionPlans.get(level.getServer(), site.blueprintId());
        if (plan.isEmpty() || !level.isLoaded(origin)) {
            return List.of();
        }
        Map<Item, Integer> remaining = ConstructionPlans.upcomingNeeds(level, site, plan.get(), Integer.MAX_VALUE);
        Map<Item, Integer> available = VillageChests.totals(level, village);
        List<VillageTasksPayload.MaterialInfo> materials = new ArrayList<>();
        remaining.forEach((item, amount) -> {
            int have = available.getOrDefault(item, 0)
                    + (worker instanceof SettlerEntity settler ? settler.carriedAmount(item) : 0);
            materials.add(new VillageTasksPayload.MaterialInfo(BuiltInRegistries.ITEM.getKey(item).toString(), amount, have));
        });
        return materials;
    }
}
