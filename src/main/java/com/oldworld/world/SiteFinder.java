package com.oldworld.world;

import com.oldworld.core.construction.Blueprint;
import com.oldworld.core.construction.BlueprintLibrary;
import com.oldworld.core.construction.Building;
import com.oldworld.core.construction.ConstructionSite;
import com.oldworld.core.village.BlockCoord;
import com.oldworld.core.village.Road;
import com.oldworld.core.village.Village;
import com.oldworld.core.village.VillageChest;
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

// ACHA TERRENO para os prédios da vila (H4.5): um lugar livre, plano e seco, dentro do raio.
//
// Cada prédio "reserva" no chão a área dele em TODOS os níveis (o atual e as melhorias seguintes),
// para a melhoria nunca bater num vizinho. Ex.: a Casa de Teste nível 2 cresce 5 blocos para o
// lado; esse espaço já fica guardado desde o nível 1.
public final class SiteFinder {
    private SiteFinder() {
    }

    public static final int MARGIN = 2;                 // espaço livre entre prédios (caminho)
    private static final int CENTER_CLEARANCE = 3;       // praça livre em volta do marco da vila
    private static final int MAX_HEIGHT_DIFFERENCE = 2;  // terreno mais irregular que isso não serve
    // Não constrói colado na borda da vila: os prédios ficam a pelo menos BORDER_MARGIN blocos do círculo.
    // É um número FIXO (pedido do usuário), não uma porcentagem: com vila grande, 10% virava uma faixa enorme.
    public static final int BORDER_MARGIN = 8;

    // Até onde dá para construir, a partir do marco. Público: a visão da vila desenha esse limite (VillageRangeRenderer).
    public static int usableRadius(int villageRadius) {
        return Math.max(0, villageRadius - BORDER_MARGIN);
    }

    // Um retângulo no chão (só x e z). min incluso, max excluso.
    public record Area(int minX, int minZ, int maxX, int maxZ) {
        public boolean intersects(Area other) {
            return minX < other.maxX && other.minX < maxX && minZ < other.maxZ && other.minZ < maxZ;
        }

        // Encosta LADO A LADO (borda com borda, não só na quina) na outra área?
        public boolean touches(Area other) {
            boolean overlapX = minX < other.maxX && other.minX < maxX;
            boolean overlapZ = minZ < other.maxZ && other.minZ < maxZ;
            return (overlapZ && (maxX == other.minX || other.maxX == minX))
                    || (overlapX && (maxZ == other.minZ || other.maxZ == minZ));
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

    // Uma área já ocupada na vila. modular = é o lote de uma planta modular (pode encostar em outro
    // lote modular sem margem; em qualquer outra coisa, a margem continua valendo).
    // road = é uma RUA: todo prédio pode encostar nela (é para isso que ela existe), mas não ficar em cima.
    private record Taken(Area area, boolean modular, boolean road) {
        Taken(Area area, boolean modular) {
            this(area, modular, false);
        }
    }

    // A área de uma rua no chão.
    public static Area areaOf(Road road) {
        return new Area(road.minX(), road.minZ(), road.maxX(), road.maxZ());
    }

    // A área que um prédio ocupa no nível desta planta E em todas as melhorias seguintes,
    // relativa ao canto do nível atual. Vazio se a planta não existe.
    public static Optional<Area> chainArea(MinecraftServer server, String blueprintId) {
        return chainArea(server, blueprintId, 0);
    }

    // O mesmo, com a planta GIRADA (ruas): cada nível girado e o deslocamento das melhorias girado junto.
    public static Optional<Area> chainArea(MinecraftServer server, String blueprintId, int rotation) {
        Area total = null;
        int offsetX = 0;
        int offsetZ = 0;
        String current = blueprintId;
        // Limite de 16 níveis, caso um JSON aponte as melhorias em círculo.
        for (int i = 0; i < 16 && current != null; i++) {
            Optional<ConstructionPlans.Plan> plan = ConstructionPlans.get(server, current, rotation);
            if (plan.isEmpty()) {
                break;
            }
            Area area = new Area(offsetX, offsetZ, offsetX + plan.get().size().getX(), offsetZ + plan.get().size().getZ());
            total = total == null ? area : total.union(area);
            Blueprint.Upgrade upgrade = BlueprintLibrary.get(current).map(Blueprint::upgrade).orElse(null);
            Optional<BlockPos> delta = ConstructionPlans.upgradeDelta(server, current, rotation);
            if (upgrade == null || delta.isEmpty()) {
                break;
            }
            offsetX += delta.get().getX();
            offsetZ += delta.get().getZ();
            current = upgrade.blueprintId();
        }
        return Optional.ofNullable(total);
    }

    // Um lugar escolhido: o canto (com a altura do chão) e o giro da planta.
    public record Placement(BlockCoord corner, int rotation) {
    }

    // Acha um terreno para um prédio NOVO (só o canto). Sem ruas, é sempre sem giro; com ruas, use
    // findPlacement (que também diz o giro).
    public static Optional<BlockCoord> findSpot(ServerLevel level, Village village, Blueprint blueprint) {
        return findPlacement(level, village, blueprint).map(Placement::corner);
    }

    // Acha um terreno para um prédio NOVO. RUAS PRIMEIRO: tenta cada lugar na beira de cada rua (dos dois
    // lados, com a frente virada para ela) e fica com o mais perto do centro da vila. Sem lugar na beira de
    // rua (ou sem ruas): o lugar livre mais perto do centro, sem giro.
    public static Optional<Placement> findPlacement(ServerLevel level, Village village, Blueprint blueprint) {
        MinecraftServer server = level.getServer();
        List<Taken> taken = occupied(server, village, null, CENTER_CLEARANCE, 1);
        Placement best = null;
        double bestDistance = Double.MAX_VALUE;
        for (Road road : village.roads()) {
            Area roadArea = areaOf(road);
            int alongMin = road.alongX() ? roadArea.minX() : roadArea.minZ();
            int alongMax = road.alongX() ? roadArea.maxX() : roadArea.maxZ();
            for (boolean lowSide : new boolean[]{true, false}) {
                int rotation = rotationFacing(server, blueprint, road.alongX(), lowSide);
                Optional<Area> rel = chainArea(server, blueprint.id(), rotation);
                if (rel.isEmpty()) {
                    return Optional.empty();
                }
                int lotLength = road.alongX() ? rel.get().maxX() - rel.get().minX() : rel.get().maxZ() - rel.get().minZ();
                // Cada posição ao longo da rua em que o lote fica inteiro na beira dela.
                for (int along = alongMin; along + lotLength <= alongMax; along++) {
                    int[] corner = alignedCorner(road, rel.get(), lowSide, along - (road.alongX() ? rel.get().minX() : rel.get().minZ()));
                    Spot spot = check(level, village, blueprint, rel.get(), taken, corner[0], corner[1]);
                    if (!spot.ok()) {
                        continue;
                    }
                    double cx = corner[0] + (rel.get().minX() + rel.get().maxX()) / 2.0;
                    double cz = corner[1] + (rel.get().minZ() + rel.get().maxZ()) / 2.0;
                    double distance = square(cx - village.x()) + square(cz - village.z());
                    if (distance < bestDistance) {
                        bestDistance = distance;
                        best = new Placement(new BlockCoord(corner[0], spot.y(), corner[1]), rotation);
                    }
                }
            }
        }
        if (best != null) {
            return Optional.of(best);
        }
        return findFreeSpot(level, village, blueprint, taken).map(corner -> new Placement(corner, 0));
    }

    // O lugar livre mais perto do centro, sem giro (o jeito antigo, sem olhar ruas).
    private static Optional<BlockCoord> findFreeSpot(ServerLevel level, Village village, Blueprint blueprint,
                                                     List<Taken> taken) {
        Optional<Area> relative = chainArea(level.getServer(), blueprint.id());
        if (relative.isEmpty()) {
            return Optional.empty();
        }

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
            Spot spot = check(level, village, blueprint, rel, taken, candidate[0], candidate[1]);
            if (spot.ok()) {
                return Optional.of(new BlockCoord(candidate[0], spot.y(), candidate[1]));
            }
        }
        return Optional.empty();
    }

    // O resultado de conferir UM lugar (H6.3).
    //  problem -> por que não pode (null = pode): "outside" fora do raio, "occupied" em cima ou perto demais
    //             de outra construção (prédio, obra, marco ou baú), "unloaded" terreno não carregado,
    //             "water" água ou lava, "uneven" chão desnivelado demais
    //  y       -> a altura do canto (já com o y_offset da planta). Mesmo quando não pode, é uma altura boa
    //             para desenhar o fantasma (a do chão no meio da área).
    public record Spot(@Nullable String problem, int y) {
        public boolean ok() {
            return problem == null;
        }
    }

    // Confere se a planta pode ficar com o canto em (cornerX, cornerZ). São as MESMAS regras que a vila
    // usa para escolher terreno sozinha (findSpot chama o mesmo código), agora para o jogador (H6.3).
    public static Spot checkSpot(ServerLevel level, Village village, Blueprint blueprint, int cornerX, int cornerZ) {
        return checkSpot(level, village, blueprint, cornerX, cornerZ, 0);
    }

    // O mesmo, com a planta GIRADA "rotation" quartos de volta (ruas).
    public static Spot checkSpot(ServerLevel level, Village village, Blueprint blueprint, int cornerX, int cornerZ,
                                 int rotation) {
        Optional<Area> relative = chainArea(level.getServer(), blueprint.id(), rotation);
        if (relative.isEmpty()) {
            return new Spot("unloaded", level.getSeaLevel());
        }
        List<Taken> taken = occupied(level.getServer(), village, null, CENTER_CLEARANCE, 1);
        return check(level, village, blueprint, relative.get(), taken, cornerX, cornerZ);
    }

    // As regras, em ordem: dentro do raio, longe das outras construções, terreno carregado, seco e plano.
    private static Spot check(ServerLevel level, Village village, Blueprint blueprint, Area relative, List<Taken> taken,
                              int cornerX, int cornerZ) {
        Area area = relative.offset(cornerX, cornerZ);
        String problem = null;
        if (!insideVillage(village, area)) {
            problem = "outside";
        } else if (taken.stream().anyMatch(other -> other.area().intersects(area.grow(margin(blueprint, other))))) {
            problem = "occupied";
        }
        if (problem == null) {
            Ground ground = groundHeight(level, area);
            // Construção afundada (a mina, y_offset -6) não pode passar do FUNDO do mundo (a rocha-mãe fica na
            // primeira camada): lá ninguém consegue cavar e a obra travaria para sempre.
            if (ground.problem() == null && ground.y() + blueprint.yOffset() <= level.getMinY()) {
                ground = new Ground(0, "too_deep");
            }
            if (ground.problem() == null) {
                return new Spot(null, ground.y() + blueprint.yOffset());
            }
            problem = ground.problem();
        }
        return new Spot(problem, displayHeight(level, area) + blueprint.yOffset());
    }

    // Espaço livre exigido entre a planta e uma área ocupada. Dois lotes MODULARES podem encostar (0): a
    // borda vazia do .nbt já é o caminho em volta do prédio. Nunca podem se sobrepor (intersects).
    private static int margin(Blueprint blueprint, Taken other) {
        if (other.road()) {
            return 0; // prédio encosta na rua (a frente fica virada para ela)
        }
        return blueprint.modular() && other.modular() ? 0 : MARGIN;
    }

    // Altura do chão no meio da área (só para desenhar). Se o meio não está carregado, usa o nível do mar.
    private static int displayHeight(ServerLevel level, Area area) {
        int x = (area.minX() + area.maxX()) / 2;
        int z = (area.minZ() + area.maxZ()) / 2;
        if (!level.isLoaded(new BlockPos(x, level.getSeaLevel(), z))) {
            return level.getSeaLevel();
        }
        return level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
    }

    // ÁREA (segurar e arrastar na visão): os cantos das construções que cabem entre o canto onde o
    // arraste começou (startX, startZ) e o canto atual (endX, endZ), começando no do início e indo na
    // direção do mouse. O passo é o tamanho do lote (com as melhorias) + a margem: lotes MODULARES
    // ficam colados; os outros, com o caminho de MARGIN entre eles. No máximo "max" construções.
    public static List<int[]> tiles(MinecraftServer server, Blueprint blueprint, int startX, int startZ,
                                    int endX, int endZ, int max) {
        Area rel = chainArea(server, blueprint.id()).orElse(null);
        if (rel == null) {
            return List.of(new int[]{startX, startZ});
        }
        int gap = blueprint.modular() ? 0 : MARGIN;
        int stepX = rel.maxX() - rel.minX() + gap;
        int stepZ = rel.maxZ() - rel.minZ() + gap;
        int countX = Math.abs(endX - startX) / stepX + 1;
        int countZ = Math.abs(endZ - startZ) / stepZ + 1;
        int dirX = endX >= startX ? 1 : -1;
        int dirZ = endZ >= startZ ? 1 : -1;
        List<int[]> corners = new ArrayList<>();
        for (int iz = 0; iz < countZ && corners.size() < max; iz++) {
            for (int ix = 0; ix < countX && corners.size() < max; ix++) {
                corners.add(new int[]{startX + dirX * ix * stepX, startZ + dirZ * iz * stepZ});
            }
        }
        return corners;
    }

    // Dá para melhorar este prédio? O nível seguinte cabe sem invadir outro prédio, obra, o marco
    // ou um baú da vila (prédios que a vila planejou já têm o espaço reservado; prédios colocados
    // à mão pelo jogador podem não ter).
    public static boolean canUpgrade(ServerLevel level, Village village, Building building) {
        Blueprint.Upgrade upgrade = BlueprintLibrary.get(building.blueprintId()).map(Blueprint::upgrade).orElse(null);
        if (upgrade == null) {
            return false;
        }
        BlockCoord origin = ConstructionPlans.upgradeOrigin(level.getServer(), building.blueprintId(), building.origin(),
                building.rotation()).orElse(upgrade.originFrom(building.origin()));
        if (!level.isLoaded(new BlockPos(origin.x(), origin.y(), origin.z()))) {
            return false; // longe do jogador: espera ele chegar perto
        }
        Optional<Area> next = chainArea(level.getServer(), upgrade.blueprintId(), building.rotation())
                .map(a -> a.offset(origin.x(), origin.z()));
        return next.isPresent() && occupied(level.getServer(), village, building, 0, 0).stream()
                .noneMatch(other -> other.area().intersects(next.get()));
    }

    // As áreas já ocupadas na vila: prédios prontos e obras (com o espaço das melhorias), a praça em
    // volta do marco e os baús. "except" = um prédio a ignorar (o que está sendo melhorado).
    private static List<Taken> occupied(MinecraftServer server, Village village, @Nullable Building except,
                                        int centerClearance, int chestClearance) {
        List<Taken> taken = new ArrayList<>();
        for (Building building : village.buildings()) {
            if (!building.equals(except)) {
                chainArea(server, building.blueprintId(), building.rotation()).ifPresent(a -> taken.add(new Taken(
                        a.offset(building.origin().x(), building.origin().z()), isModular(building.blueprintId()))));
            }
        }
        for (ConstructionSite site : village.sites()) {
            chainArea(server, site.blueprintId(), site.rotation()).ifPresent(a -> taken.add(new Taken(
                    a.offset(site.origin().x(), site.origin().z()), isModular(site.blueprintId()))));
        }
        // As ruas: prédio pode encostar, não ficar em cima.
        for (Road road : village.roads()) {
            taken.add(new Taken(areaOf(road), false, true));
        }
        // A praça do marco e os baús nunca são lotes modulares: a margem vale sempre.
        taken.add(new Taken(new Area(village.x() - centerClearance, village.z() - centerClearance,
                village.x() + centerClearance + 1, village.z() + centerClearance + 1), false));
        for (VillageChest chest : village.chests()) {
            taken.add(new Taken(new Area(chest.pos().x() - chestClearance, chest.pos().z() - chestClearance,
                    chest.pos().x() + chestClearance + 1, chest.pos().z() + chestClearance + 1), false));
        }
        return taken;
    }

    // ---- RUAS: alinhar a construção ----

    // Um lugar ALINHADO com uma rua: o canto, o giro e a direção da rua (para encher uma área ao longo dela).
    public record Aligned(int x, int z, int rotation, boolean alongX) {
    }

    // Quão longe da rua (em blocos, além de meio lote) o mouse ainda "puxa" a construção para ela.
    private static final int ALIGN_REACH = 6;

    // O ponto (cx, cz) (o meio da construção, onde o mouse está) fica perto de uma rua? Então a construção
    // gira para a FRENTE (Marcador de Frente) ficar virada para a rua e encosta nela, centrada no mouse
    // ao longo da rua. Vazio = longe de todas as ruas (fica sem giro, como antes).
    public static Optional<Aligned> alignToRoad(MinecraftServer server, Village village, Blueprint blueprint,
                                                double cx, double cz) {
        Optional<ConstructionPlans.Plan> base = ConstructionPlans.get(server, blueprint.id());
        if (base.isEmpty() || village.roads().isEmpty()) {
            return Optional.empty();
        }
        double reach = Math.max(base.get().size().getX(), base.get().size().getZ()) / 2.0 + ALIGN_REACH;
        Road best = null;
        double bestDistance = Double.MAX_VALUE;
        for (Road road : village.roads()) {
            Area a = areaOf(road);
            double along = road.alongX() ? cx : cz;
            double alongMin = road.alongX() ? a.minX() : a.minZ();
            double alongMax = road.alongX() ? a.maxX() : a.maxZ();
            if (along < alongMin - reach / 2 || along > alongMax + reach / 2) {
                continue; // depois da ponta da rua
            }
            double perp = road.alongX() ? cz : cx;
            double pMin = road.alongX() ? a.minZ() : a.minX();
            double pMax = road.alongX() ? a.maxZ() : a.maxX();
            double distance = perp < pMin ? pMin - perp : perp > pMax ? perp - pMax : 0;
            if (distance <= reach && distance < bestDistance) {
                bestDistance = distance;
                best = road;
            }
        }
        if (best == null) {
            return Optional.empty();
        }
        Area a = areaOf(best);
        double perp = best.alongX() ? cz : cx;
        double middle = best.alongX() ? (a.minZ() + a.maxZ()) / 2.0 : (a.minX() + a.maxX()) / 2.0;
        boolean lowSide = perp < middle; // norte de uma rua no eixo X, oeste de uma rua no eixo Z
        int rotation = rotationFacing(server, blueprint, best.alongX(), lowSide);
        Optional<Area> rel = chainArea(server, blueprint.id(), rotation);
        if (rel.isEmpty()) {
            return Optional.empty();
        }
        // Ao longo da rua: o lote centrado no mouse.
        double relMiddle = best.alongX() ? (rel.get().minX() + rel.get().maxX()) / 2.0 : (rel.get().minZ() + rel.get().maxZ()) / 2.0;
        int alongCorner = (int) Math.round((best.alongX() ? cx : cz) - relMiddle);
        int[] corner = alignedCorner(best, rel.get(), lowSide, alongCorner);
        return Optional.of(new Aligned(corner[0], corner[1], rotation, best.alongX()));
    }

    // O giro que deixa a frente da planta virada para a rua: a rua no eixo X com o prédio ao norte (lowSide)
    // quer a frente para o SUL; ao sul, para o NORTE. Rua no eixo Z: a oeste -> frente para o LESTE; a leste
    // -> para o OESTE. Lados: 0 norte, 1 leste, 2 sul, 3 oeste; girar 1 quarto (horário) leva norte a leste.
    private static int rotationFacing(MinecraftServer server, Blueprint blueprint, boolean alongX, boolean lowSide) {
        int front = ConstructionPlans.get(server, blueprint.id()).map(ConstructionPlans::frontSide).orElse(0);
        int wanted = alongX ? (lowSide ? 2 : 0) : (lowSide ? 1 : 3);
        return Math.floorMod(wanted - front, 4);
    }

    // O canto do lote "rel" (já girado) encostado na rua, do lado pedido. "alongCorner" = a coordenada do
    // canto ao longo da rua (x numa rua no eixo X, z numa rua no eixo Z).
    private static int[] alignedCorner(Road road, Area rel, boolean lowSide, int alongCorner) {
        Area a = areaOf(road);
        if (road.alongX()) {
            int z = lowSide ? a.minZ() - rel.maxZ() : a.maxZ() - rel.minZ();
            return new int[]{alongCorner, z};
        }
        int x = lowSide ? a.minX() - rel.maxX() : a.maxX() - rel.minX();
        return new int[]{x, alongCorner};
    }

    // A rua pode passar por esta área? Não pode ficar em cima de prédio nem de obra (pode encostar).
    public static boolean roadBlocked(MinecraftServer server, Village village, Area area) {
        for (Building building : village.buildings()) {
            if (chainArea(server, building.blueprintId(), building.rotation())
                    .map(a -> a.offset(building.origin().x(), building.origin().z()).intersects(area)).orElse(false)) {
                return true;
            }
        }
        for (ConstructionSite site : village.sites()) {
            if (chainArea(server, site.blueprintId(), site.rotation())
                    .map(a -> a.offset(site.origin().x(), site.origin().z()).intersects(area)).orElse(false)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isModular(String blueprintId) {
        return BlueprintLibrary.get(blueprintId).map(Blueprint::modular).orElse(false);
    }

    // Os 4 cantos da área estão dentro do raio útil da vila?
    private static boolean insideVillage(Village village, Area area) {
        double limit = square(usableRadius(village.radius()));
        for (int x : new int[]{area.minX(), area.maxX() - 1}) {
            for (int z : new int[]{area.minZ(), area.maxZ() - 1}) {
                if (square(x - village.x()) + square(z - village.z()) > limit) {
                    return false;
                }
            }
        }
        return true;
    }

    // A altura do chão de uma área, ou o motivo de o terreno não servir ("unloaded", "water", "uneven").
    private record Ground(int y, @Nullable String problem) {
    }

    // A altura do chão da área (a mais comum entre as colunas), ou o motivo se o terreno não serve:
    // pedaço do mundo não carregado, água ou lava, ou irregular demais.
    // A altura é a do primeiro bloco LIVRE acima do chão (onde ficam os pés de quem está ali).
    private static Ground groundHeight(ServerLevel level, Area area) {
        // Ler a altura de um pedaço do mundo não carregado obrigaria o jogo a carregá-lo:
        // confere os 4 cantos antes (a área tem no máximo 48 blocos, então cobre todos os pedaços).
        for (int x : new int[]{area.minX(), area.maxX() - 1}) {
            for (int z : new int[]{area.minZ(), area.maxZ() - 1}) {
                if (!level.isLoaded(new BlockPos(x, level.getSeaLevel(), z))) {
                    return new Ground(0, "unloaded");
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
                    return new Ground(0, "water"); // água ou lava
                }
                min = Math.min(min, y);
                max = Math.max(max, y);
                if (max - min > MAX_HEIGHT_DIFFERENCE) {
                    return new Ground(0, "uneven");
                }
                counts.merge(y, 1, Integer::sum);
            }
        }
        return counts.entrySet().stream()
                .max(Map.Entry.comparingByValue())
                .map(entry -> new Ground(entry.getKey(), null))
                .orElse(new Ground(0, "unloaded")); // área vazia (planta sem tamanho): não serve
    }

    private static double square(double value) {
        return value * value;
    }
}
