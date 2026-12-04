package com.oldworld.world;

import com.oldworld.core.construction.Building;
import com.oldworld.core.construction.ConstructionSite;
import com.oldworld.core.village.Road;
import com.oldworld.core.village.RoadType;
import com.oldworld.core.village.Village;
import com.oldworld.network.VillageBuildingsPayload;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

// RUAS RETAS: conferir e fazer.
//
// O jogador arrasta na visão (botão Ruas): a rua vai do ponto onde ele apertou até o mouse, sempre RETA
// (no eixo em que ele arrastou mais). A rua fica pronta na hora: o bloco do chão de cada coluna vira o
// bloco do tipo de rua (JSON em data/<ns>/road), e a planta em cima dele (grama alta, flor) sai.
public final class Roads {
    private Roads() {
    }

    // Comprimento máximo de uma rua de uma vez.
    public static final int MAX_LENGTH = 160;

    // O resultado de conferir uma rua: a rua (já reta) e o motivo de não poder ("" = pode).
    //  "outside" passa da borda da vila; "occupied" em cima de um prédio ou obra; "unloaded" terreno longe
    public record Check(Road road, String problem) {
        public boolean ok() {
            return problem.isEmpty();
        }
    }

    // A rua de (x1, z1) até (x2, z2): fica reta no eixo em que andou mais, e com no máximo MAX_LENGTH blocos.
    public static Check check(ServerLevel level, Village village, RoadType type, int x1, int z1, int x2, int z2) {
        boolean alongX = Math.abs(x2 - x1) >= Math.abs(z2 - z1);
        if (alongX) {
            z2 = z1;
            x2 = x1 + Math.clamp(x2 - x1, -(MAX_LENGTH - 1), MAX_LENGTH - 1);
        } else {
            x2 = x1;
            z2 = z1 + Math.clamp(z2 - z1, -(MAX_LENGTH - 1), MAX_LENGTH - 1);
        }
        Road road = new Road(type.id(), x1, z1, x2, z2, type.width());
        SiteFinder.Area area = SiteFinder.areaOf(road);
        String problem = "";
        if (!insideVillage(village, area)) {
            problem = "outside";
        } else if (SiteFinder.roadBlocked(level.getServer(), village, area)) {
            problem = "occupied";
        } else if (!loaded(level, area)) {
            problem = "unloaded";
        }
        return new Check(road, problem);
    }

    // Faz a rua (na hora) e guarda na vila. Devolve quantos blocos de chão viraram rua.
    public static int place(ServerLevel level, Village village, Road road) {
        Block block = blockOf(road);
        int changed = 0;
        for (int x = road.minX(); x < road.maxX(); x++) {
            for (int z = road.minZ(); z < road.maxZ(); z++) {
                BlockPos ground = new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1, z);
                BlockState state = level.getBlockState(ground);
                if (!isGround(state)) {
                    continue; // água, tronco, baú, o marco...: deixa como está
                }
                level.setBlockAndUpdate(ground, block.defaultBlockState());
                BlockPos above = ground.above();
                BlockState plant = level.getBlockState(above);
                if (!plant.isAir() && plant.canBeReplaced() && plant.getFluidState().isEmpty()) {
                    QuietBlocks.breakBlock(level, above); // grama alta, flor: sai sem soltar item
                }
                changed++;
            }
        }
        VillageSavedData.get(level.getServer()).addRoad(village, road);
        return changed;
    }

    // O bloco do chão da rua (do JSON do tipo; sem o tipo, caminho de terra).
    private static Block blockOf(Road road) {
        return RoadType.get(road.type())
                .map(type -> BuiltInRegistries.BLOCK.getValue(Identifier.parse(type.block())))
                .orElse(Blocks.DIRT_PATH);
    }

    // O bloco do chão na coluna (x, z): o de cima de tudo (sem contar folhas).
    private static BlockPos groundAt(ServerLevel level, int x, int z) {
        return new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1, z);
    }

    // APAGAR um trecho de rua (botão no painel do trecho selecionado). Tira o trecho da vila e devolve o chão
    // dele ao terreno: cada coluna que ainda é bloco de rua vira o chão que está em volta (grama, areia...).
    // O que outra rua ainda cobre (o cruzamento, o pedaço dividido com o trecho vizinho) fica como está.
    // Devolve false se o trecho não existe (a rede mudou enquanto o jogador clicava).
    public static boolean remove(ServerLevel level, Village village, Road road) {
        if (!VillageSavedData.get(level.getServer()).removeRoad(village, road)) {
            return false;
        }
        Block block = blockOf(road);
        for (int x = road.minX(); x < road.maxX(); x++) {
            for (int z = road.minZ(); z < road.maxZ(); z++) {
                if (coveredByRoad(village, x, z) || !level.isLoaded(new BlockPos(x, level.getSeaLevel(), z))) {
                    continue;
                }
                BlockPos ground = groundAt(level, x, z);
                if (level.getBlockState(ground).is(block)) {
                    level.setBlockAndUpdate(ground, groundAround(level, village, block, x, z));
                }
            }
        }
        return true;
    }

    // Alguma rua da vila cobre a coluna (x, z)?
    private static boolean coveredByRoad(Village village, int x, int z) {
        for (Road road : village.roads()) {
            if (x >= road.minX() && x < road.maxX() && z >= road.minZ() && z < road.maxZ()) {
                return true;
            }
        }
        return false;
    }

    // O chão que está EM VOLTA da coluna (fora das ruas), procurando até 4 blocos para cada lado.
    // Assim a rua apagada no deserto vira areia, e no campo vira grama. Sem nada em volta: grama.
    private static BlockState groundAround(ServerLevel level, Village village, Block roadBlock, int x, int z) {
        int[][] directions = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        for (int distance = 1; distance <= 4; distance++) {
            for (int[] d : directions) {
                int nx = x + d[0] * distance;
                int nz = z + d[1] * distance;
                if (coveredByRoad(village, nx, nz) || !level.isLoaded(new BlockPos(nx, level.getSeaLevel(), nz))) {
                    continue;
                }
                BlockState state = level.getBlockState(groundAt(level, nx, nz));
                if (isGround(state) && !state.is(roadBlock)) {
                    return state.getBlock().defaultBlockState();
                }
            }
        }
        return Blocks.GRASS_BLOCK.defaultBlockState();
    }

    // O FORMATO de um trecho de rua, para a visão destacar e selecionar (como as construções): a caixa vai da
    // altura do chão mais baixo ao mais alto do trecho, e os blocos "de verdade" são os blocos de rua do chão.
    // Vazio se nenhuma coluna está carregada ou é rua de verdade.
    public static Optional<VillageBuildingsPayload.Shape> shapeOf(ServerLevel level, Road road) {
        Block block = blockOf(road);
        int sizeX = road.maxX() - road.minX();
        int sizeZ = road.maxZ() - road.minZ();
        int[] heights = new int[sizeX * sizeZ];
        int minY = Integer.MAX_VALUE;
        int maxY = Integer.MIN_VALUE;
        for (int dx = 0; dx < sizeX; dx++) {
            for (int dz = 0; dz < sizeZ; dz++) {
                int x = road.minX() + dx;
                int z = road.minZ() + dz;
                heights[dz * sizeX + dx] = Integer.MIN_VALUE;
                if (!level.isLoaded(new BlockPos(x, level.getSeaLevel(), z))) {
                    continue;
                }
                BlockPos ground = groundAt(level, x, z);
                if (level.getBlockState(ground).is(block)) {
                    heights[dz * sizeX + dx] = ground.getY();
                    minY = Math.min(minY, ground.getY());
                    maxY = Math.max(maxY, ground.getY());
                }
            }
        }
        if (minY > maxY) {
            return Optional.empty();
        }
        int sizeY = maxY - minY + 1;
        byte[] solid = new byte[(sizeX * sizeY * sizeZ + 7) / 8];
        for (int dx = 0; dx < sizeX; dx++) {
            for (int dz = 0; dz < sizeZ; dz++) {
                int y = heights[dz * sizeX + dx];
                if (y != Integer.MIN_VALUE) {
                    int i = VillageBuildingsPayload.Shape.index(dx, y - minY, dz, sizeX, sizeZ);
                    solid[i >> 3] |= (byte) (1 << (i & 7));
                }
            }
        }
        return Optional.of(new VillageBuildingsPayload.Shape(road.type(), road.minX(), minY, road.minZ(),
                sizeX, sizeY, sizeZ, solid, List.of(), 0, false, true));
    }

    // Chão que pode virar rua: terra, grama, areia, cascalho, pedra (o que for "terreno").
    private static boolean isGround(BlockState state) {
        // (No 26.3 a grama não está mais na tag DIRT: tem a própria, GRASS_BLOCKS.)
        return state.is(BlockTags.DIRT) || state.is(BlockTags.GRASS_BLOCKS) || state.is(BlockTags.SUBSTRATE_OVERWORLD)
                || state.is(BlockTags.SAND) || state.is(Blocks.GRAVEL)
                || state.is(Blocks.STONE) || state.is(Blocks.DIRT_PATH) || state.is(Blocks.SANDSTONE);
    }

    // CERCAR DE RUA (duplo clique no modo Ruas): acha a construção no bloco (x, z) e todas as que estão COLADAS
    // nela, em cadeia (lotes encostados viram um bloco só, como uma fila de casas modulares), e faz 4 ruas retas
    // em volta do retângulo desse bloco, com a beira de dentro encostada nele (as ruas de cima e de baixo
    // passam também pelos cantos). Um lado que bateria em outra construção fica sem rua.
    // Devolve quantas ruas foram feitas (-1 = não tem construção em (x, z)).
    public static int surround(ServerLevel level, Village village, RoadType type, int x, int z) {
        List<SiteFinder.Area> lots = lotsOf(level, village);
        int start = -1;
        for (int i = 0; i < lots.size(); i++) {
            SiteFinder.Area lot = lots.get(i);
            if (x >= lot.minX() && x < lot.maxX() && z >= lot.minZ() && z < lot.maxZ()) {
                start = i;
                break;
            }
        }
        if (start < 0) {
            return -1;
        }
        // O bloco: os lotes encostados (ou sobrepostos) uns nos outros, em cadeia.
        Set<Integer> block = new HashSet<>();
        Deque<Integer> queue = new ArrayDeque<>();
        block.add(start);
        queue.add(start);
        while (!queue.isEmpty()) {
            SiteFinder.Area current = lots.get(queue.poll()).grow(1);
            for (int i = 0; i < lots.size(); i++) {
                if (!block.contains(i) && current.intersects(lots.get(i))) {
                    block.add(i);
                    queue.add(i);
                }
            }
        }
        SiteFinder.Area box = null;
        for (int i : block) {
            box = box == null ? lots.get(i) : box.union(lots.get(i));
        }
        // As 4 ruas (linha do meio de cada uma): a beira de dentro encosta no retângulo.
        int w = type.width();
        int half = (w - 1) / 2;
        int north = box.minZ() - w + half;
        int south = box.maxZ() + half;
        int west = box.minX() - w + half;
        int east = box.maxX() + half;
        int[][] roads = {
                {box.minX() - w, north, box.maxX() - 1 + w, north},
                {box.minX() - w, south, box.maxX() - 1 + w, south},
                {west, box.minZ(), west, box.maxZ() - 1},
                {east, box.minZ(), east, box.maxZ() - 1},
        };
        int placed = 0;
        for (int[] r : roads) {
            Check check = check(level, village, type, r[0], r[1], r[2], r[3]);
            if (check.ok()) {
                place(level, village, check.road());
                placed++;
            }
        }
        return placed;
    }

    // Os lotes de todas as construções da vila (prédios e obras, com o espaço das melhorias), no mundo.
    private static List<SiteFinder.Area> lotsOf(ServerLevel level, Village village) {
        List<SiteFinder.Area> lots = new ArrayList<>();
        for (Building building : village.buildings()) {
            SiteFinder.chainArea(level.getServer(), building.blueprintId(), building.rotation())
                    .ifPresent(a -> lots.add(a.offset(building.origin().x(), building.origin().z())));
        }
        for (ConstructionSite site : village.sites()) {
            SiteFinder.chainArea(level.getServer(), site.blueprintId(), site.rotation())
                    .ifPresent(a -> lots.add(a.offset(site.origin().x(), site.origin().z())));
        }
        return lots;
    }

    // A rua inteira dentro do raio da vila (os 4 cantos).
    private static boolean insideVillage(Village village, SiteFinder.Area area) {
        long limit = (long) village.radius() * village.radius();
        for (int x : new int[]{area.minX(), area.maxX() - 1}) {
            for (int z : new int[]{area.minZ(), area.maxZ() - 1}) {
                long dx = x - village.x();
                long dz = z - village.z();
                if (dx * dx + dz * dz > limit) {
                    return false;
                }
            }
        }
        return true;
    }

    // Todos os pedaços do mundo da rua estão carregados (um a cada 16 blocos, mais as pontas)?
    private static boolean loaded(ServerLevel level, SiteFinder.Area area) {
        for (int x = area.minX(); x < area.maxX() + 16; x += 16) {
            for (int z = area.minZ(); z < area.maxZ() + 16; z += 16) {
                int cx = Math.min(x, area.maxX() - 1);
                int cz = Math.min(z, area.maxZ() - 1);
                if (!level.isLoaded(new BlockPos(cx, level.getSeaLevel(), cz))) {
                    return false;
                }
            }
        }
        return true;
    }
}
