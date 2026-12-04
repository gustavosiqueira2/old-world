package com.oldworld.core.construction;

import com.oldworld.core.village.Village;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

// Todas as plantas conhecidas. Java puro.
// Quem enche esta biblioteca é o BlueprintLoader (fora do core), que lê os JSONs do mod
// quando o mundo abre e a cada /reload.
public final class BlueprintLibrary {
    private BlueprintLibrary() {
    }

    // TreeMap: mantém as plantas em ordem alfabética pelo id (bom para listas e sugestões).
    // "volatile": quem troca a lista (o carregamento) e quem lê (comandos) podem estar em threads diferentes.
    private static volatile Map<String, Blueprint> blueprints = Map.of();

    // Troca TODAS as plantas de uma vez (usado a cada carregamento).
    public static void replaceAll(Collection<Blueprint> loaded) {
        Map<String, Blueprint> map = new TreeMap<>();
        loaded.forEach(blueprint -> map.put(blueprint.id(), blueprint));
        blueprints = Collections.unmodifiableMap(map);
    }

    public static Optional<Blueprint> get(String id) {
        return Optional.ofNullable(blueprints.get(id));
    }

    public static Collection<Blueprint> all() {
        return blueprints.values();
    }

    // ---- Grupos de variações (as 6 casas) ----

    // As plantas que o jogador pode ter escolhido com este id, em ordem alfabética:
    //  - id de um GRUPO ("oldworld:e_house") -> todas as variações dele (e_house_1..6);
    //  - id de uma planta ("oldworld:e_fac_bread") -> só ela;
    //  - nada com esse id -> lista vazia.
    public static List<Blueprint> variants(String choiceId) {
        Blueprint single = blueprints.get(choiceId);
        if (single != null) {
            return List.of(single);
        }
        return blueprints.values().stream()
                .filter(blueprint -> choiceId.equals(blueprint.group()))
                .sorted(Comparator.comparing(Blueprint::id))
                .toList();
    }

    // O PRÓXIMO modelo do grupo (o pincel do painel): e_house_3 -> e_house_4, e a última volta para a primeira.
    // Vazio = a planta não tem variações (não é de um grupo, ou o grupo só tem ela).
    public static Optional<Blueprint> nextVariant(String blueprintId) {
        Blueprint blueprint = blueprints.get(blueprintId);
        if (blueprint == null || blueprint.group() == null) {
            return Optional.empty();
        }
        List<Blueprint> variants = variants(blueprint.group());
        if (variants.size() < 2) {
            return Optional.empty();
        }
        return Optional.of(variants.get((variants.indexOf(blueprint) + 1) % variants.size()));
    }

    // Uma casa sorteada NÃO se repete nas próximas 2: quantas casas para trás cada sorteio olha.
    public static final int NO_REPEAT = 2;

    // SORTEIA a variação de cada lote de uma área, de um jeito que sempre dá o mesmo resultado:
    //  seed    -> a "semente" do sorteio (o cliente escolhe uma ao clicar na planta no menu)
    //  offsets -> {dx, dz} de cada lote, contados a partir do primeiro lote do arraste
    //  recent  -> as últimas casas do grupo que a vila já tem (a mais nova primeiro), para não repetir
    // Por que não um sorteio de verdade a cada vez? Porque o fantasma é recalculado a cada movimento do
    // mouse: com um sorteio novo, as casas já desenhadas trocariam de modelo enquanto o jogador arrasta.
    //
    // Regra "não repete nas próximas 2": os lotes viram uma grade (coluna i, linha j, contando a partir do
    // primeiro lote). Cada lote evita as casas dos 2 lotes antes dele na mesma linha e dos 2 antes dele na
    // mesma coluna. A grade é preenchida a partir do primeiro lote, e cada lote só depende dos que vêm antes:
    // por isso, aumentando a área, os lotes já desenhados continuam com a mesma casa.
    public static List<Blueprint> pickVariants(List<Blueprint> variants, long seed, List<int[]> offsets,
                                               List<String> recent) {
        if (variants.size() == 1) {
            return offsets.stream().map(offset -> variants.getFirst()).toList();
        }
        // Coluna/linha de cada lote: a posição da distância dele na lista das distâncias diferentes.
        List<Integer> columns = offsets.stream().map(offset -> Math.abs(offset[0])).distinct().sorted().toList();
        List<Integer> rows = offsets.stream().map(offset -> Math.abs(offset[1])).distinct().sorted().toList();
        int[][] grid = new int[columns.size()][rows.size()]; // o índice da variação de cada lote
        // As casas recentes da vila entram como se fossem os lotes ANTES do primeiro, na primeira linha.
        List<Integer> before = new ArrayList<>();
        for (int k = Math.min(NO_REPEAT, recent.size()) - 1; k >= 0; k--) {
            before.add(indexOf(variants, recent.get(k)));
        }
        for (int j = 0; j < rows.size(); j++) {
            for (int i = 0; i < columns.size(); i++) {
                List<Integer> avoid = new ArrayList<>();
                for (int back = 1; back <= NO_REPEAT; back++) {
                    if (i - back >= 0) {
                        avoid.add(grid[i - back][j]);
                    } else if (j == 0 && before.size() - (back - i) >= 0) {
                        avoid.add(before.get(before.size() - (back - i)));
                    }
                    if (j - back >= 0) {
                        avoid.add(grid[i][j - back]);
                    }
                }
                List<Integer> allowed = new ArrayList<>();
                for (int v = 0; v < variants.size(); v++) {
                    if (!avoid.contains(v)) {
                        allowed.add(v);
                    }
                }
                if (allowed.isEmpty()) { // poucas variações para a regra: aceita qualquer uma
                    for (int v = 0; v < variants.size(); v++) {
                        allowed.add(v);
                    }
                }
                grid[i][j] = allowed.get((int) Math.floorMod(mix(seed, i, j), (long) allowed.size()));
            }
        }
        List<Blueprint> picked = new ArrayList<>();
        for (int[] offset : offsets) {
            int i = columns.indexOf(Math.abs(offset[0]));
            int j = rows.indexOf(Math.abs(offset[1]));
            picked.add(variants.get(grid[i][j]));
        }
        return picked;
    }

    // As últimas casas do grupo que a vila já tem, a mais nova primeiro (obras em andamento, depois as prontas).
    public static List<String> recentOfGroup(Village village, String choiceId) {
        List<String> recent = new ArrayList<>();
        List<ConstructionSite> sites = village.sites();
        for (int k = sites.size() - 1; k >= 0 && recent.size() < NO_REPEAT; k--) {
            addIfInGroup(recent, sites.get(k).blueprintId(), choiceId);
        }
        List<Building> buildings = village.buildings();
        for (int k = buildings.size() - 1; k >= 0 && recent.size() < NO_REPEAT; k--) {
            addIfInGroup(recent, buildings.get(k).blueprintId(), choiceId);
        }
        return recent;
    }

    private static void addIfInGroup(List<String> recent, String blueprintId, String choiceId) {
        Blueprint blueprint = blueprints.get(blueprintId);
        if (blueprint != null && choiceId.equals(blueprint.group())) {
            recent.add(blueprintId);
        }
    }

    // A posição da planta na lista (-1 = não está: não evita nenhuma).
    private static int indexOf(List<Blueprint> variants, String id) {
        for (int v = 0; v < variants.size(); v++) {
            if (variants.get(v).id().equals(id)) {
                return v;
            }
        }
        return -1;
    }

    // Mistura os três números num só (as constantes só servem para espalhar bem os valores).
    private static long mix(long seed, int i, int j) {
        long mixed = seed * 0x9E3779B97F4A7C15L + i * 0xC2B2AE3D27D4EB4FL + j * 0x165667B19E3779F9L;
        mixed ^= mixed >>> 31;
        mixed *= 0xBF58476D1CE4E5B9L;
        mixed ^= mixed >>> 29;
        return mixed;
    }
}
