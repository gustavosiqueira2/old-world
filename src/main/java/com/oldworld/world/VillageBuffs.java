package com.oldworld.world;

import com.oldworld.core.construction.Blueprint;
import com.oldworld.core.construction.BlueprintLibrary;
import com.oldworld.core.construction.Building;
import com.oldworld.core.construction.BuildingCategory;
import com.oldworld.core.village.BlockCoord;
import com.oldworld.core.village.HouseBuffs;
import com.oldworld.core.village.RoadReach;
import com.oldworld.core.village.Village;
import net.minecraft.server.MinecraftServer;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

// Os BUFFS das casas e os números que saem deles (hoje: a FELICIDADE).
//
// Cada prédio pronto com ALCANCE ("reach" no JSON: o mercado, o bar) dá o buff dele para cada CASA PRONTA cuja
// rua em frente o alcance pega (a mesma linha verde -> vermelho e os mesmos "+" de quando o jogador clica nele).
// O buff é o TIPO de prédio (o id que o jogador escolhe no menu): dois bares na mesma casa = um buff só
// (pedido do usuário: efeito não repete). Ex.: casa 3 -> {bar, mercado}.
//
// FELICIDADE = para cada casa, a soma do "happiness" de cada buff dela (o bar = 1, o mercado = 0 por enquanto).
// Nada disso é salvo: é calculado na hora a partir dos prédios e das ruas (nunca fica desatualizado).
public final class VillageBuffs {
    private VillageBuffs() {
    }

    // Os buffs de cada casa pronta da vila.
    public static HouseBuffs of(MinecraftServer server, Village village) {
        HouseBuffs buffs = new HouseBuffs();
        for (Building source : village.buildings()) {
            Blueprint blueprint = BlueprintLibrary.get(source.blueprintId()).orElse(null);
            if (blueprint == null || blueprint.reach() <= 0) {
                continue;
            }
            List<RoadReach.Cell> reached = reached(server, village, source.blueprintId(), source.origin(),
                    source.rotation(), blueprint.reach());
            if (reached.isEmpty()) {
                continue;
            }
            for (Building house : village.buildings()) {
                if (isHouseInReach(server, village, reached, house.blueprintId(), house.origin(), house.rotation())) {
                    buffs.add(house.id(), blueprint.choiceId());
                }
            }
        }
        return buffs;
    }

    // A FELICIDADE da vila: o "happiness" de cada buff de cada casa (sem repetidos por casa).
    public static int happiness(MinecraftServer server, Village village) {
        Map<String, Integer> valueOf = new HashMap<>(); // buff -> happiness (procura a planta uma vez só)
        return of(server, village).total(buff -> valueOf.computeIfAbsent(buff, VillageBuffs::happinessOf));
    }

    // O "happiness" de um buff: o da planta (ou da primeira variação, se o buff é um grupo).
    private static int happinessOf(String buff) {
        return BlueprintLibrary.get(buff)
                .or(() -> BlueprintLibrary.variants(buff).stream().findFirst())
                .map(Blueprint::happiness).orElse(0);
    }

    // Os blocos de rua que o alcance de um prédio (ou obra) pega, a partir das ruas que encostam no lote dele.
    public static List<RoadReach.Cell> reached(MinecraftServer server, Village village, String blueprintId,
                                               BlockCoord origin, int rotation, int reach) {
        return SiteFinder.chainArea(server, blueprintId, rotation).map(area -> {
            SiteFinder.Area lot = area.offset(origin.x(), origin.z());
            return RoadReach.compute(village.roads(), new int[]{lot.minX(), lot.minZ(), lot.maxX(), lot.maxZ()}, reach);
        }).orElse(List.of());
    }

    // É uma CASA e a rua em frente ao lote dela foi alcançada?
    public static boolean isHouseInReach(MinecraftServer server, Village village, List<RoadReach.Cell> reached,
                                         String blueprintId, BlockCoord origin, int rotation) {
        boolean house = BlueprintLibrary.get(blueprintId).map(b -> b.category() == BuildingCategory.HOUSE).orElse(false);
        if (!house) {
            return false;
        }
        return SiteFinder.chainArea(server, blueprintId, rotation).map(area -> {
            SiteFinder.Area lot = area.offset(origin.x(), origin.z());
            return RoadReach.reaches(reached, village.roads(), new int[]{lot.minX(), lot.minZ(), lot.maxX(), lot.maxZ()});
        }).orElse(false);
    }
}
