package com.villagemod.world;

import com.villagemod.core.construction.Blueprint;
import com.villagemod.core.construction.BlueprintLibrary;
import com.villagemod.core.construction.Building;
import com.villagemod.core.construction.ConstructionSite;
import com.villagemod.core.village.BlockCoord;
import com.villagemod.core.village.Village;
import com.villagemod.core.village.VillageChest;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.Heightmap;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;

// ACHA TERRENO para os prédios da vila (H4.5): um lugar livre, plano e seco, dentro do raio.
//
// Cada prédio "reserva" no chão a área dele em TODOS os níveis (o atual e as melhorias seguintes),
// para a melhoria nunca bater num vizinho. Ex.: a Casa de Teste nível 2 cresce 5 blocos para o
// lado; esse espaço já fica guardado desde o nível 1.
public final class SiteFinder {
    private SiteFinder() {
    }

    private static final int MARGIN = 2;                 // espaço livre entre prédios (caminho)
    private static final int CENTER_CLEARANCE = 3;       // praça livre em volta do marco da vila
    private static final int MAX_HEIGHT_DIFFERENCE = 2;  // terreno mais irregular que isso não serve
    private static final double USABLE_RADIUS = 0.9;     // não constrói colado na borda da vila

    // Um retângulo no chão (só x e z). min incluso, max excluso.
    public record Area(int minX, int minZ, int maxX, int maxZ) {
        public boolean intersects(Area other) {
            return minX < other.maxX && other.minX < maxX && minZ < other.maxZ && other.minZ < maxZ;
        }

        public Area grow(int amount) {
            return new Area(minX - amount, minZ - amount, maxX + amount, maxZ + amount);
        }

        public Area offset(int dx, int dz) {
            return new Area(minX + dx, minZ + dz, maxX + dx, maxZ + dz);
        }

        public Area union(Area other) {
            return new Area(Math.min(minX, other.minX), Math.min(minZ, other.minZ),
                    Math.max(maxX, other.maxX), Math.max(maxZ, other.maxZ));
        }
    }

    // A área que um prédio ocupa no nível desta planta E em todas as melhorias seguintes,
    // relativa ao canto do nível atual. Vazio se a planta não existe.
    public static Optional<Area> chainArea(MinecraftServer server, String blueprintId) {
        Area total = null;
        int offsetX = 0;
        int offsetZ = 0;
        String current = blueprintId;
        // Limite de 16 níveis, caso um JSON aponte as melhorias em círculo.
        for (int i = 0; i < 16 && current != null; i++) {
            Optional<ConstructionPlans.Plan> plan = ConstructionPlans.get(server, current);
            if (plan.isEmpty()) {
                break;
            }
            Area area = new Area(offsetX, offsetZ, offsetX + plan.get().size().getX(), offsetZ + plan.get().size().getZ());
            total = total == null ? area : total.union(area);
            Blueprint.Upgrade upgrade = BlueprintLibrary.get(current).map(Blueprint::upgrade).orElse(null);
            if (upgrade == null) {
                break;
            }
            offsetX += upgrade.offset().x();
            offsetZ += upgrade.offset().z();
            current = upgrade.blueprintId();
        }
        return Optional.ofNullable(total);
    }

    // Acha um terreno para um prédio NOVO: o mais perto possível do centro da vila.
    // Devolve o canto do prédio (com a altura do chão já ajustada pelo y_offset), ou vazio.
    public static Optional<BlockCoord> findSpot(ServerLevel level, Village village, Blueprint blueprint) {
        Optional<Area> relative = chainArea(level.getServer(), blueprint.id());
        if (relative.isEmpty()) {
            return Optional.empty();
        }
        List<Area> taken = occupied(level.getServer(), village, null, CENTER_CLEARANCE, 1);

        // Todos os cantos possíveis dentro do quadrado da vila, do mais perto do centro para o mais longe.
        int radius = village.radius();
        List<int[]> candidates = new ArrayList<>();
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                candidates.add(new int[]{village.x() + dx, village.z() + dz});
            }
        }
        Area rel = relative.get();
        double centerX = (rel.minX() + rel.maxX()) / 2.0;
        double centerZ = (rel.minZ() + rel.maxZ()) / 2.0;
        candidates.sort(Comparator.comparingDouble(c -> square(c[0] + centerX - village.x()) + square(c[1] + centerZ - village.z())));

        for (int[] candidate : candidates) {
            Area area = rel.offset(candidate[0], candidate[1]);
            if (!insideVillage(village, area) || taken.stream().anyMatch(other -> other.intersects(area.grow(MARGIN)))) {
                continue;
            }
            OptionalInt ground = groundHeight(level, area);
            if (ground.isPresent()) {
                return Optional.of(new BlockCoord(candidate[0], ground.getAsInt() + blueprint.yOffset(), candidate[1]));
            }
        }
        return Optional.empty();
    }

    // Dá para melhorar este prédio? O nível seguinte cabe sem invadir outro prédio, obra, o marco
    // ou um baú da vila (prédios que a vila planejou já têm o espaço reservado; prédios colocados
    // à mão pelo jogador podem não ter).
    public static boolean canUpgrade(ServerLevel level, Village village, Building building) {
        Blueprint.Upgrade upgrade = BlueprintLibrary.get(building.blueprintId()).map(Blueprint::upgrade).orElse(null);
        if (upgrade == null) {
            return false;
        }
        BlockCoord origin = upgrade.originFrom(building.origin());
        if (!level.isLoaded(new BlockPos(origin.x(), origin.y(), origin.z()))) {
            return false; // longe do jogador: espera ele chegar perto
        }
        Optional<Area> next = chainArea(level.getServer(), upgrade.blueprintId()).map(a -> a.offset(origin.x(), origin.z()));
        return next.isPresent() && occupied(level.getServer(), village, building, 0, 0).stream()
                .noneMatch(other -> other.intersects(next.get()));
    }

    // As áreas já ocupadas na vila: prédios prontos e obras (com o espaço das melhorias), a praça em
    // volta do marco e os baús. "except" = um prédio a ignorar (o que está sendo melhorado).
    private static List<Area> occupied(MinecraftServer server, Village village, @Nullable Building except,
                                       int centerClearance, int chestClearance) {
        List<Area> taken = new ArrayList<>();
        for (Building building : village.buildings()) {
            if (!building.equals(except)) {
                chainArea(server, building.blueprintId())
                        .ifPresent(a -> taken.add(a.offset(building.origin().x(), building.origin().z())));
            }
        }
        for (ConstructionSite site : village.sites()) {
            chainArea(server, site.blueprintId()).ifPresent(a -> taken.add(a.offset(site.origin().x(), site.origin().z())));
        }
        taken.add(new Area(village.x() - centerClearance, village.z() - centerClearance,
                village.x() + centerClearance + 1, village.z() + centerClearance + 1));
        for (VillageChest chest : village.chests()) {
            taken.add(new Area(chest.pos().x() - chestClearance, chest.pos().z() - chestClearance,
                    chest.pos().x() + chestClearance + 1, chest.pos().z() + chestClearance + 1));
        }
        return taken;
    }

    // Os 4 cantos da área estão dentro do raio útil da vila?
    private static boolean insideVillage(Village village, Area area) {
        double limit = square(village.radius() * USABLE_RADIUS);
        for (int x : new int[]{area.minX(), area.maxX() - 1}) {
            for (int z : new int[]{area.minZ(), area.maxZ() - 1}) {
                if (square(x - village.x()) + square(z - village.z()) > limit) {
                    return false;
                }
            }
        }
        return true;
    }

    // A altura do chão da área (a mais comum entre as colunas), ou vazio se o terreno não serve:
    // pedaço do mundo não carregado, água ou lava, ou irregular demais.
    // A altura é a do primeiro bloco LIVRE acima do chão (onde ficam os pés de quem está ali).
    private static OptionalInt groundHeight(ServerLevel level, Area area) {
        // Ler a altura de um pedaço do mundo não carregado obrigaria o jogo a carregá-lo:
        // confere os 4 cantos antes (a área tem no máximo 48 blocos, então cobre todos os pedaços).
        for (int x : new int[]{area.minX(), area.maxX() - 1}) {
            for (int z : new int[]{area.minZ(), area.maxZ() - 1}) {
                if (!level.isLoaded(new BlockPos(x, level.getSeaLevel(), z))) {
                    return OptionalInt.empty();
                }
            }
        }
        Map<Integer, Integer> counts = new HashMap<>();
        int min = Integer.MAX_VALUE;
        int max = Integer.MIN_VALUE;
        for (int x = area.minX(); x < area.maxX(); x++) {
            for (int z = area.minZ(); z < area.maxZ(); z++) {
                // NO_LEAVES: folhas não contam (a limpeza tira), mas troncos sim (árvore grande = irregular).
                int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
                if (!level.getFluidState(new BlockPos(x, y - 1, z)).isEmpty()) {
                    return OptionalInt.empty(); // água ou lava
                }
                min = Math.min(min, y);
                max = Math.max(max, y);
                if (max - min > MAX_HEIGHT_DIFFERENCE) {
                    return OptionalInt.empty();
                }
                counts.merge(y, 1, Integer::sum);
            }
        }
        return counts.entrySet().stream()
                .max(Map.Entry.comparingByValue())
                .map(entry -> OptionalInt.of(entry.getKey()))
                .orElse(OptionalInt.empty());
    }

    private static double square(double value) {
        return value * value;
    }
}
