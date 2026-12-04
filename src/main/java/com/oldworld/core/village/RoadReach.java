package com.oldworld.core.village;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

// ALCANCE de uma construção PELAS RUAS (pedido do usuário: o mercado mostra até onde chega o efeito dele,
// andando pelas ruas a partir da rua em que ele está). Java puro.
//
// Como conta:
//  1) A "linha" de cada rua é a linha do meio dela, bloco a bloco. Linhas que se cruzam dividem o bloco do
//     cruzamento, então já ficam ligadas. Rua que só ENCOSTA na outra (as ruas de cercar, encostadas pelo
//     lado) ganha uma pontezinha de blocos da ponta dela até a linha da outra.
//  2) Começa (distância 0) nos blocos da linha das ruas que encostam no lote da construção, na frente dele.
//  3) Anda bloco a bloco pelas linhas (cada passo = 1 bloco de rua), até "reach" blocos.
// O resultado é cada bloco alcançado com a distância dele (0 = na porta; reach = o último que recebe o efeito).
public final class RoadReach {
    private RoadReach() {
    }

    // Um bloco da linha e a distância andada até ele.
    public record Cell(int x, int z, int distance) {
    }

    // lot = o lote da construção no chão {minX, minZ, maxX, maxZ} (max excluso).
    public static List<Cell> compute(List<Road> roads, int[] lot, int reach) {
        if (reach <= 0 || roads.isEmpty()) {
            return List.of();
        }
        Map<Long, Set<Long>> graph = new HashMap<>();
        for (Road road : roads) {
            List<long[]> line = lineOf(road);
            for (int i = 1; i < line.size(); i++) {
                link(graph, line.get(i - 1), line.get(i));
            }
            if (line.size() == 1) {
                graph.computeIfAbsent(key(line.getFirst()[0], line.getFirst()[1]), k -> new HashSet<>());
            }
        }
        // Pontes entre ruas de través que se encostam sem as linhas se tocarem.
        for (Road a : roads) {
            for (Road b : roads) {
                if (a.alongX() && !b.alongX() && RoadNetwork.touches(a, b)) {
                    bridge(graph, a, b);
                }
            }
        }
        // Começo: a linha das ruas que encostam no lote, nos blocos em frente a ele.
        Deque<Long> queue = new ArrayDeque<>();
        Map<Long, Integer> distance = new LinkedHashMap<>();
        for (long k : startKeys(roads, lot)) {
            distance.put(k, 0);
            queue.add(k);
        }
        // Anda pelas linhas (cada passo = 1 bloco).
        while (!queue.isEmpty()) {
            long current = queue.poll();
            int d = distance.get(current);
            if (d >= reach) {
                continue;
            }
            for (long next : graph.getOrDefault(current, Set.of())) {
                if (!distance.containsKey(next)) {
                    distance.put(next, d + 1);
                    queue.add(next);
                }
            }
        }
        List<Cell> cells = new ArrayList<>();
        distance.forEach((k, d) -> cells.add(new Cell(xOf(k), zOf(k), d)));
        return cells;
    }

    // A construção com o lote "lot" está no ALCANCE? Sim se algum bloco da linha em frente a ela (os
    // mesmos em que o alcance dela mesma começaria) foi alcançado. Usado para marcar as casas com o "+".
    public static boolean reaches(List<Cell> cells, List<Road> roads, int[] lot) {
        Set<Long> reached = new HashSet<>();
        for (Cell cell : cells) {
            reached.add(key(cell.x(), cell.z()));
        }
        for (long k : startKeys(roads, lot)) {
            if (reached.contains(k)) {
                return true;
            }
        }
        return false;
    }

    // Os blocos da linha das ruas que encostam no lote, em frente a ele (encostou só na quina: o mais perto).
    private static Set<Long> startKeys(List<Road> roads, int[] lot) {
        Set<Long> keys = new LinkedHashSet<>();
        for (Road road : roads) {
            if (!touchesLot(road, lot)) {
                continue;
            }
            List<long[]> line = lineOf(road);
            List<long[]> front = new ArrayList<>();
            for (long[] cell : line) {
                long along = road.alongX() ? cell[0] : cell[1];
                if (road.alongX() ? along >= lot[0] && along < lot[2] : along >= lot[1] && along < lot[3]) {
                    front.add(cell);
                }
            }
            if (front.isEmpty()) {
                front.add(nearest(line, lot)); // encosta só pela quina: o bloco da linha mais perto do lote
            }
            for (long[] cell : front) {
                keys.add(key(cell[0], cell[1]));
            }
        }
        return keys;
    }

    // Os blocos da linha do meio da rua, de uma ponta à outra.
    private static List<long[]> lineOf(Road road) {
        List<long[]> line = new ArrayList<>();
        if (road.alongX()) {
            for (int x = Math.min(road.x1(), road.x2()); x <= Math.max(road.x1(), road.x2()); x++) {
                line.add(new long[]{x, road.z1()});
            }
        } else {
            for (int z = Math.min(road.z1(), road.z2()); z <= Math.max(road.z1(), road.z2()); z++) {
                line.add(new long[]{road.x1(), z});
            }
        }
        return line;
    }

    // a corre em X, b corre em Z, e os retângulos se encostam: liga o ponto de b mais perto da linha de a
    // até a linha de a, bloco a bloco (primeiro ao longo de b, depois ao longo de a, se precisar).
    private static void bridge(Map<Long, Set<Long>> graph, Road a, Road b) {
        int bx = b.x1();
        int az = a.z1();
        int qz = Math.clamp(az, Math.min(b.z1(), b.z2()), Math.max(b.z1(), b.z2())); // em b
        int px = Math.clamp(bx, Math.min(a.x1(), a.x2()), Math.max(a.x1(), a.x2())); // em a
        long[] previous = {bx, qz};
        int z = qz;
        while (z != az) {
            z += Integer.signum(az - z);
            long[] cell = {bx, z};
            link(graph, previous, cell);
            previous = cell;
        }
        int x = bx;
        while (x != px) {
            x += Integer.signum(px - x);
            long[] cell = {x, az};
            link(graph, previous, cell);
            previous = cell;
        }
    }

    // A rua encosta (ou entra) no lote, contando 1 bloco de folga em volta dele?
    private static boolean touchesLot(Road road, int[] lot) {
        return road.minX() <= lot[2] && lot[0] <= road.maxX() && road.minZ() <= lot[3] && lot[1] <= road.maxZ();
    }

    private static long[] nearest(List<long[]> line, int[] lot) {
        long[] best = line.getFirst();
        long bestDistance = Long.MAX_VALUE;
        for (long[] cell : line) {
            long dx = Math.max(0, Math.max(lot[0] - cell[0], cell[0] - (lot[2] - 1)));
            long dz = Math.max(0, Math.max(lot[1] - cell[1], cell[1] - (lot[3] - 1)));
            if (dx + dz < bestDistance) {
                bestDistance = dx + dz;
                best = cell;
            }
        }
        return best;
    }

    private static void link(Map<Long, Set<Long>> graph, long[] a, long[] b) {
        long ka = key(a[0], a[1]);
        long kb = key(b[0], b[1]);
        graph.computeIfAbsent(ka, k -> new HashSet<>()).add(kb);
        graph.computeIfAbsent(kb, k -> new HashSet<>()).add(ka);
    }

    // (x, z) num número só, para usar de chave.
    private static long key(long x, long z) {
        return (x << 32) | (z & 0xFFFFFFFFL);
    }

    private static int xOf(long key) {
        return (int) (key >> 32);
    }

    private static int zOf(long key) {
        return (int) key;
    }
}
