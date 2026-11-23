package com.villagemod.world;

import com.villagemod.core.construction.BlueprintLibrary;
import com.villagemod.core.construction.Building;
import com.villagemod.core.construction.BuildingPlanner;
import com.villagemod.core.village.BlockCoord;
import com.villagemod.core.village.Village;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;

import java.util.ArrayList;
import java.util.List;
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
                .map(site -> new Building(site.blueprintId(), site.origin()))
                .toList();
        List<Building> buildings = new ArrayList<>();
        for (Building building : village.buildings()) {
            if (village.sites().stream().noneMatch(site -> building.isUpgradedBy(site.blueprintId(), site.origin()))) {
                buildings.add(building);
            }
        }
        buildings.addAll(pending);

        Optional<BuildingPlanner.Decision> decision = BuildingPlanner.next(
                village.residents().size(), buildings, BlueprintLibrary.all(),
                blueprintId -> ConstructionPlans.get(server, blueprintId).map(ConstructionPlans.Plan::beds).orElse(0),
                // Uma obra que nem terminou não pode ser melhorada ainda.
                building -> !pending.contains(building) && SiteFinder.canUpgrade(level, village, building));
        if (decision.isEmpty()) {
            return Result.NOTHING;
        }

        VillageSavedData villages = VillageSavedData.get(server);
        BuildingPlanner.Decision chosen = decision.get();
        Component name = Component.translatable(chosen.blueprint().nameKey());
        Component message;
        if (chosen.isUpgrade()) {
            // Melhoria: a obra do próximo nível no canto calculado pelo "offset" da planta.
            var upgradeOf = chosen.upgradeOf();
            BlockCoord origin = BlueprintLibrary.get(upgradeOf.blueprintId())
                    .map(b -> b.upgrade().originFrom(upgradeOf.origin()))
                    .orElse(upgradeOf.origin());
            villages.startConstruction(village, chosen.blueprint().id(), origin);
            Component oldName = BlueprintLibrary.get(upgradeOf.blueprintId())
                    .<Component>map(b -> Component.translatable(b.nameKey()))
                    .orElse(Component.literal(upgradeOf.blueprintId()));
            message = Component.translatable("message.villagemod.village_plans_upgrade", village.name(), oldName, name);
        } else {
            Optional<BlockCoord> spot = SiteFinder.findSpot(level, village, chosen.blueprint());
            if (spot.isEmpty()) {
                return Result.NO_SPACE;
            }
            villages.startConstruction(village, chosen.blueprint().id(), spot.get());
            message = Component.translatable("message.villagemod.village_plans_build", village.name(), name,
                    spot.get().x(), spot.get().y(), spot.get().z());
        }
        level.players().forEach(player -> player.sendSystemMessage(message));
        VillageWork.schedule(server, village); // já confere o material e reparte o trabalho, sem esperar
        return Result.STARTED;
    }
}
