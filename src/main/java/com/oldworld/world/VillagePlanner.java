package com.oldworld.world;

import com.oldworld.core.construction.Blueprint;
import com.oldworld.core.construction.BlueprintLibrary;
import com.oldworld.core.construction.Building;
import com.oldworld.core.construction.BuildingPlanner;
import com.oldworld.core.need.NeedReport;
import com.oldworld.core.need.NeedStatus;
import com.oldworld.core.need.NeedType;
import com.oldworld.core.village.BlockCoord;
import com.oldworld.core.village.Village;
import com.oldworld.core.work.WorkplaceState;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

// A vila ESCOLHE O QUE CONSTRUIR (H4.5). A cada 30 segundos, para cada vila:
//   - só se a construção automática estiver ligada e NENHUMA obra da fila estiver esperando material
//     (as obras só começam com 100% do material, veja VillageWork.startReadySites). Assim, se a obra
//     nova já tem material, ela começa na hora e a vila planeja mais uma (até faltar material);
//   - só se o centro da vila estiver carregado (perto de algum jogador);
//   - o BuildingPlanner (core) decide o QUÊ, o SiteFinder acha ONDE, e a obra entra no quadro de
//     tarefas como qualquer outra (o jogador pode mudar a prioridade no painel).
public final class VillagePlanner {
    private VillagePlanner() {
    }

    private static final int INTERVAL = 600; // 30 segundos

    // O resultado de uma tentativa (o /village plan mostra no chat).
    public enum Result { DISABLED, BUSY, UNLOADED, NOTHING, NO_SPACE, STARTED }

    public static void initialize() {
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (server.getTickCount() % INTERVAL == 0) {
                for (Village village : VillageSavedData.get(server).all()) {
                    plan(server, village);
                }
            }
        });
    }

    // Quantas obras, no máximo, a vila planeja de uma vez (cada uma só se a anterior começou).
    private static final int MAX_PLANS_AT_ONCE = 4;

    public static Result plan(MinecraftServer server, Village village) {
        Result first = planOnce(server, village);
        Result result = first;
        for (int i = 1; i < MAX_PLANS_AT_ONCE && result == Result.STARTED; i++) {
            result = planOnce(server, village); // a obra nova já começou (tinha material): planeja a próxima
        }
        return first;
    }

    // Quantas plantas sem lugar o planejador pula numa rodada antes de desistir.
    private static final int MAX_NO_SPACE_SKIPS = 4;

    private static Result planOnce(MinecraftServer server, Village village) {
        if (!village.autoBuild()) {
            return Result.DISABLED;
        }
        if (village.sites().stream().anyMatch(site -> !site.started())) {
            return Result.BUSY; // uma obra já está esperando material: não adianta planejar outra
        }
        ServerLevel level = VillageWork.levelOf(server, village);
        if (level == null || !level.isLoaded(new BlockPos(village.x(), village.y(), village.z()))) {
            return Result.UNLOADED;
        }

        // O planejador vê as obras da fila como se já estivessem prontas (senão ele pediria a mesma
        // casa de novo). O prédio que uma obra está melhorando sai da lista (a obra toma o lugar dele).
        List<Building> pending = village.sites().stream()
                .map(site -> new Building(site.blueprintId(), site.origin(), site.rotation()))
                .toList();
        List<Building> buildings = new ArrayList<>();
        for (Building building : village.buildings()) {
            if (village.sites().stream().noneMatch(site -> site.upgrades(building))) {
                buildings.add(building);
            }
        }
        buildings.addAll(pending);

        // Planta nova SEM LUGAR (ex.: a mina num terreno raso demais): pula ela e pergunta de novo, para a vila
        // não ficar parada para sempre esperando um lugar que não existe.
        List<Blueprint> candidates = new ArrayList<>(BlueprintLibrary.all());
        Optional<BuildingPlanner.Decision> decision = Optional.empty();
        Optional<SiteFinder.Placement> placement = Optional.empty();
        for (int attempt = 0; attempt < MAX_NO_SPACE_SKIPS; attempt++) {
            decision = BuildingPlanner.next(
                    village.workforce(), buildings, candidates,
                    // Uma obra que nem terminou não pode ser melhorada ainda.
                    building -> !pending.contains(building) && SiteFinder.canUpgrade(level, village, building),
                    needs(village), workplaceStatus(village), FoodBalance.of(village).balance());
            if (decision.isEmpty() || decision.get().isUpgrade()) {
                break;
            }
            // GRUPO de variações (as casas): o planejador escolhe "uma casa"; aqui sorteia QUAL das variações.
            BuildingPlanner.Decision planned = decision.get();
            List<Blueprint> variants = BlueprintLibrary.variants(planned.blueprint().choiceId());
            if (variants.size() > 1) {
                // Sem repetir as 2 últimas casas da vila (BlueprintLibrary.NO_REPEAT).
                List<String> recent = BlueprintLibrary.recentOfGroup(village, planned.blueprint().choiceId());
                List<Blueprint> allowed = variants.stream().filter(v -> !recent.contains(v.id())).toList();
                List<Blueprint> pool = allowed.isEmpty() ? variants : allowed;
                decision = Optional.of(new BuildingPlanner.Decision(
                        pool.get(level.getRandom().nextInt(pool.size())), null, planned.reason()));
            }
            // Ruas: o lugar na beira de uma rua, com a frente virada para ela (findPlacement diz o giro).
            placement = SiteFinder.findPlacement(level, village, decision.get().blueprint());
            if (placement.isPresent()) {
                break;
            }
            Blueprint noSpace = decision.get().blueprint();
            // Sem lugar para uma variação = sem lugar para nenhuma (todas têm o mesmo tamanho): tira o grupo todo.
            candidates.removeIf(b -> b.choiceId().equals(noSpace.choiceId()));
            decision = Optional.empty();
        }
        if (decision.isEmpty()) {
            return candidates.size() < BlueprintLibrary.all().size() ? Result.NO_SPACE : Result.NOTHING;
        }

        VillageSavedData villages = VillageSavedData.get(server);
        BuildingPlanner.Decision chosen = decision.get();
        Component name = Component.translatable(chosen.blueprint().nameKey());
        Component message;
        if (chosen.isUpgrade()) {
            // Melhoria: a obra do próximo nível no canto calculado pelo "offset" da planta.
            var upgradeOf = chosen.upgradeOf();
            // O deslocamento gira junto com o prédio (ruas); a obra guarda qual prédio ela melhora.
            BlockCoord origin = ConstructionPlans.upgradeOrigin(server, upgradeOf.blueprintId(), upgradeOf.origin(),
                    upgradeOf.rotation()).orElse(upgradeOf.origin());
            villages.startConstruction(village, chosen.blueprint().id(), origin, chosen.reason(),
                    upgradeOf.rotation(), upgradeOf.origin());
            Component oldName = BlueprintLibrary.get(upgradeOf.blueprintId())
                    .<Component>map(b -> Component.translatable(b.nameKey()))
                    .orElse(Component.literal(upgradeOf.blueprintId()));
            message = Component.translatable("message.oldworld.village_plans_upgrade", village.name(), oldName, name);
        } else {
            Optional<BlockCoord> spot = placement.map(SiteFinder.Placement::corner);
            if (spot.isEmpty()) {
                return Result.NO_SPACE;
            }
            villages.startConstruction(village, chosen.blueprint().id(), spot.get(), chosen.reason(),
                    placement.get().rotation(), null);
            message = Component.translatable("message.oldworld.village_plans_build", village.name(), name,
                    spot.get().x(), spot.get().y(), spot.get().z());
        }
        // H5.5: o motivo no fim da mensagem: "... (em 10, 64, -3). Motivo: Comida faltando"
        Component reason = BuildReasons.text(chosen.reason());
        if (reason != null) {
            message = message.copy().append(" ").append(Component.translatable("reason.oldworld.label", reason));
        }
        Component finalMessage = message; // a lambda abaixo só aceita variável que não muda mais
        level.players().forEach(player -> player.sendSystemMessage(finalMessage));
        VillageWork.schedule(server, village); // já confere o material e reparte o trabalho, sem esperar
        return Result.STARTED;
    }

    // O estado de cada necessidade agora (H5.5).
    public static Map<NeedType, NeedStatus> needs(Village village) {
        Map<NeedType, NeedStatus> needs = new EnumMap<>(NeedType.class);
        for (NeedReport report : VillageNeeds.reports(village)) {
            needs.put(report.type(), report.status());
        }
        return needs;
    }

    // Vagas cheias / falta de insumo de cada local, pelo quadro de tarefas (Village.assignments) e
    // pelo status que o Workplaces.tick deixou. Uma obra da fila ainda não tem workforce: "false".
    public static BuildingPlanner.WorkplaceStatus workplaceStatus(Village village) {
        return new BuildingPlanner.WorkplaceStatus() {
            @Override
            public boolean full(Building building) {
                return Workplaces.of(building)
                        .map(workplace -> village.workforceOf(building.workKey()) >= workplace.workers())
                        .orElse(false);
            }

            @Override
            public boolean starved(Building building) {
                // get (e não village.workplace(...)) para não criar estado para uma obra da fila.
                WorkplaceState state = village.workplaces().get(building.workKey());
                return state != null && "no_input".equals(state.status());
            }
        };
    }
}
