package com.villagemod.registry;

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
        // serverbound = do cliente para o servidor.
        PayloadTypeRegistry.serverboundPlay().register(RequestVillageInventoryPayload.TYPE, RequestVillageInventoryPayload.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(RequestVillageTasksPayload.TYPE, RequestVillageTasksPayload.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(RequestOpenVillageViewPayload.TYPE, RequestOpenVillageViewPayload.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(RequestVillageSummaryPayload.TYPE, RequestVillageSummaryPayload.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(RequestVillageResidentsPayload.TYPE, RequestVillageResidentsPayload.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(SetTaskPriorityPayload.TYPE, SetTaskPriorityPayload.STREAM_CODEC);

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
            List<VillageSummaryPayload.NeedInfo> needs = VillageNeeds.reports(village).stream()
                    .map(report -> new VillageSummaryPayload.NeedInfo(report.type().id(), report.supply(), report.perDay()))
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
                    new VillageTasksPayload.BuildInfo(site.blueprintId(), site.progress(), clearSteps, buildSteps)));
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
                            workplace.produces() ? workplace.ticksPerItem() : 0)));
        }
        // A ordem do distribuidor: prioridade maior primeiro. sort é "estável": com a mesma
        // prioridade, mantém a ordem acima (obras na ordem da fila, depois os locais de trabalho).
        tasks.sort(Comparator.comparingInt(VillageTasksPayload.TaskInfo::priority).reversed());
        ServerPlayNetworking.send(player, new VillageTasksPayload(village.id(), village.name(), tasks));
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
