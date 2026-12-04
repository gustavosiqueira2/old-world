package com.oldworld.core.village;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

// A REDE DE RUAS da vila em TRECHOS (pedido do usuário: cada trecho entre dois encontros é uma peça que dá
// para selecionar e apagar; num L, clicar numa perna apaga só ela e sobra um I). Java puro.
//
// normalize() arruma a lista de ruas em 2 passos, sempre do zero (por isso o resultado é sempre o mesmo):
//  1) JUNTA ruas na mesma linha (mesmo eixo, mesma linha do meio, mesmo tipo e largura) que se sobrepõem ou
//     se encostam: viram uma rua só. Assim, depois de apagar a rua que cruzava, os dois pedaços voltam a ser um.
//  2) CORTA cada rua onde outra rua (de través) encosta ou cruza no MEIO dela. Os dois pedaços dividem a
//     coluna do encontro (um termina e o outro começa nela), então o chão do cruzamento continua coberto.
//     Uma rua que só ENCOSTA na ponta de outra (um L, um T visto pela perna) não corta: já é uma ponta.
public final class RoadNetwork {
    private RoadNetwork() {
    }

    public static List<Road> normalize(List<Road> roads) {
        List<Road> merged = merge(roads);
        List<Road> result = new ArrayList<>();
        for (Road road : merged) {
            result.addAll(split(road, merged));
        }
        return result;
    }

    // ---- 1) Juntar ----

    private static List<Road> merge(List<Road> roads) {
        // Agrupa pela "linha": eixo, linha do meio, tipo e largura.
        Map<String, List<Road>> lines = new LinkedHashMap<>();
        for (Road road : roads) {
            Road r = ordered(road);
            String key = r.alongX() + "|" + (r.alongX() ? r.z1() : r.x1()) + "|" + r.type() + "|" + r.width();
            lines.computeIfAbsent(key, k -> new ArrayList<>()).add(r);
        }
        List<Road> merged = new ArrayList<>();
        for (List<Road> line : lines.values()) {
            line.sort(Comparator.comparingInt(RoadNetwork::start));
            Road current = null;
            for (Road r : line) {
                if (current != null && start(r) <= end(current) + 1) {
                    current = withSpan(current, start(current), Math.max(end(current), end(r)));
                } else {
                    if (current != null) {
                        merged.add(current);
                    }
                    current = r;
                }
            }
            if (current != null) {
                merged.add(current);
            }
        }
        return merged;
    }

    // ---- 2) Cortar ----

    private static List<Road> split(Road road, List<Road> all) {
        TreeSet<Integer> cuts = new TreeSet<>();
        for (Road other : all) {
            if (other.alongX() == road.alongX() || !touches(road, other)) {
                continue; // na mesma direção não corta; de través, só se encosta ou cruza
            }
            int at = road.alongX() ? other.x1() : other.z1(); // a linha do meio da outra, ao longo desta
            if (at > start(road) && at < end(road)) {
                cuts.add(at);
            }
        }
        List<Road> pieces = new ArrayList<>();
        int from = start(road);
        for (int cut : cuts) {
            pieces.add(withSpan(road, from, cut));
            from = cut;
        }
        pieces.add(withSpan(road, from, end(road)));
        return pieces;
    }

    // Os retângulos se sobrepõem ou se encostam pelo lado (encostar só na quina não conta)?
    // (Também usado pelo RoadReach, para ligar ruas encostadas.)
    static boolean touches(Road a, Road b) {
        boolean overlapX = a.minX() < b.maxX() && b.minX() < a.maxX();
        boolean overlapZ = a.minZ() < b.maxZ() && b.minZ() < a.maxZ();
        boolean touchX = a.minX() <= b.maxX() && b.minX() <= a.maxX();
        boolean touchZ = a.minZ() <= b.maxZ() && b.minZ() <= a.maxZ();
        return (overlapX && touchZ) || (overlapZ && touchX);
    }

    // ---- Ajudantes ----

    // A rua com as pontas em ordem (x1 <= x2, z1 <= z2).
    private static Road ordered(Road r) {
        return withSpan(r, start(r), end(r));
    }

    private static int start(Road r) {
        return r.alongX() ? Math.min(r.x1(), r.x2()) : Math.min(r.z1(), r.z2());
    }

    private static int end(Road r) {
        return r.alongX() ? Math.max(r.x1(), r.x2()) : Math.max(r.z1(), r.z2());
    }

    // A mesma linha da rua, indo de "from" até "to" (ao longo do eixo dela).
    private static Road withSpan(Road r, int from, int to) {
        return r.alongX()
                ? new Road(r.type(), from, r.z1(), to, r.z1(), r.width())
                : new Road(r.type(), r.x1(), from, r.x1(), to, r.width());
    }
}
