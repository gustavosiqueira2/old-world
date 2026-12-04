package com.oldworld.world;

import com.oldworld.core.construction.Blueprint;
import com.oldworld.core.construction.BlueprintLibrary;
import com.oldworld.core.construction.ConstructionSite;
import com.oldworld.core.village.BlockCoord;
import com.oldworld.core.village.Road;
import com.oldworld.core.village.RoadType;
import com.oldworld.core.village.Village;
import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ThreadLocalRandom;

import org.slf4j.Logger;

// A VILA INICIAL: ao colocar o Marco da Vila, ela já nasce PRONTA, como se o jogador tivesse achado uma vila
// no mundo (pedido do usuário). Ainda não é a geração no mundo (épico futuro): é o exemplo de como vai ser.
//
// O que nasce, tudo construído na hora e de graça:
//  1) o CENTRO (e_center_main) no lugar do marco (o marco fica no meio do desenho e some).
//  2) UMA RUA reta passando na FRENTE do centro (encostada nele), mais comprida que ele dos dois lados.
//     Uma rua só, e não uma em cada lado: assim todas as ruas da vila ficam ligadas (pedido do usuário).
//  3) duas CASAS sorteadas do grupo, do outro lado da rua (de frente para o centro), com a frente virada para ela.
// Se algo não cabe (terreno irregular, água...), aquela parte é pulada: a vila nasce mesmo assim.
public final class StarterVillage {
    private StarterVillage() {
    }

    private static final Logger LOGGER = LogUtils.getLogger();

    public static final String CENTER = "oldworld:e_center_main";
    public static final String HOUSE_GROUP = "oldworld:e_house";
    // Motivo das obras da fundação (elas acabam na hora, então ninguém chega a ver).
    private static final String REASON = "founding";
    // Quanto a rua passa do centro em cada ponta, em blocos.
    public static final int ROAD_EXTRA = 20;
    // Distância (ao longo da rua) do meio do centro até o meio de cada casa: uma à esquerda, outra à direita.
    private static final int HOUSE_SPREAD = 12;

    // Monta a vila inicial em volta do marco (a obra do centro tira o marco: ali a planta tem ar).
    public static void generate(ServerLevel level, Village village, BlockPos marker) {
        MinecraftServer server = level.getServer();
        VillageSavedData villages = VillageSavedData.get(server);
        Optional<Blueprint> center = BlueprintLibrary.get(CENTER);
        Optional<ConstructionPlans.Plan> plan = ConstructionPlans.get(server, CENTER);
        if (center.isEmpty() || plan.isEmpty()) {
            LOGGER.warn("Starter village: blueprint {} not found, founding without it", CENTER);
            return;
        }

        // 1) O CENTRO, com o marco no meio do desenho. O marco está no primeiro bloco livre acima do chão, então
        // o canto fica no y do marco mais o y_offset da planta (como em qualquer obra).
        int sizeX = plan.get().size().getX();
        int sizeZ = plan.get().size().getZ();
        BlockCoord origin = new BlockCoord(marker.getX() - sizeX / 2, marker.getY() + center.get().yOffset(),
                marker.getZ() - sizeZ / 2);
        ConstructionSite site = villages.startConstruction(village, CENTER, origin, REASON, 0, null);
        villages.markStarted(site);
        if (!VillageWork.buildQuietly(level, villages, village, site)) {
            village.removeSite(site); // não deu (terreno não carregado): tira da fila e segue sem o centro
            villages.setDirty();
            LOGGER.warn("Starter village: could not build the center at {}", origin);
            return;
        }

        // 2) A RUA na frente do centro.
        RoadType type = RoadType.defaultType().orElse(null);
        if (type == null) {
            return;
        }
        Front front = frontRoad(plan.get(), origin, type.width());
        Roads.Check check = Roads.check(level, village, type, front.x1(), front.z1(), front.x2(), front.z2());
        if (!check.ok()) {
            LOGGER.info("Starter village: no room for the road in front of the center ({})", check.problem());
            return;
        }
        Roads.place(level, village, check.road());

        // 3) As CASAS, do outro lado da rua, uma de cada lado do meio do centro.
        List<Blueprint> variants = BlueprintLibrary.variants(HOUSE_GROUP);
        if (variants.isEmpty()) {
            return;
        }
        List<int[]> offsets = List.of(new int[]{0, 0}, new int[]{32, 0}); // lotes "longe": o sorteio não repete
        List<Blueprint> picked = BlueprintLibrary.pickVariants(variants, ThreadLocalRandom.current().nextLong(), offsets,
                List.of());
        for (int i = 0; i < picked.size(); i++) {
            int along = i == 0 ? -HOUSE_SPREAD : HOUSE_SPREAD;
            placeHouse(level, villages, village, picked.get(i), front, along);
        }
    }

    // A rua da frente: a linha do meio {x1, z1, x2, z2}, se ela corre no eixo X, e para que lado fica o
    // "outro lado" da rua (outX/outZ: o passo que se afasta do centro).
    record Front(int x1, int z1, int x2, int z2, boolean alongX, int outX, int outZ) {
    }

    // A FRENTE do centro é o lado do Marcador de Frente da planta (sem marcador: o norte, como em qualquer
    // prédio). A rua corre colada nesse lado, por fora da caixa: a linha do meio fica a meia largura de
    // distância, então a beirada da rua encosta no centro (a saída de terra do centro dá direto nela).
    static Front frontRoad(ConstructionPlans.Plan plan, BlockCoord origin, int width) {
        int sx = plan.size().getX();
        int sz = plan.size().getZ();
        int gap = width / 2 + 1; // da borda da caixa até a linha do meio da rua
        int minX = origin.x() - ROAD_EXTRA;
        int maxX = origin.x() + sx - 1 + ROAD_EXTRA;
        int minZ = origin.z() - ROAD_EXTRA;
        int maxZ = origin.z() + sz - 1 + ROAD_EXTRA;
        return switch (ConstructionPlans.frontSide(plan)) {
            case 1 -> { // leste
                int x = origin.x() + sx - 1 + gap;
                yield new Front(x, minZ, x, maxZ, false, 1, 0);
            }
            case 2 -> { // sul
                int z = origin.z() + sz - 1 + gap;
                yield new Front(minX, z, maxX, z, true, 0, 1);
            }
            case 3 -> { // oeste
                int x = origin.x() - gap;
                yield new Front(x, minZ, x, maxZ, false, -1, 0);
            }
            default -> { // norte
                int z = origin.z() - gap;
                yield new Front(minX, z, maxX, z, true, 0, -1);
            }
        };
    }

    // Uma casa do outro lado da rua, "along" blocos do meio da rua (para um lado ou para o outro). Se não cabe
    // ali, tenta do mesmo lado do centro, depois da ponta dele. Usa o mesmo alinhamento do jogador
    // (SiteFinder.alignToRoad: a frente virada para a rua, encostada nela) e as mesmas regras de terreno.
    private static void placeHouse(ServerLevel level, VillageSavedData villages, Village village, Blueprint house,
                                   Front front, int along) {
        double middleX = (front.x1() + front.x2()) / 2.0;
        double middleZ = (front.z1() + front.z2()) / 2.0;
        // Ao longo da rua: o passo "along" (no eixo dela). Para fora: "out" vezes a distância.
        int alongX = front.alongX() ? 1 : 0;
        int alongZ = front.alongX() ? 0 : 1;
        // Do outro lado da rua (perto dela); ou, se não der, do lado do centro, depois da ponta dele.
        double[][] tries = {
                {middleX + alongX * along + front.outX() * 6, middleZ + alongZ * along + front.outZ() * 6},
                {middleX + alongX * Math.signum(along) * (ROAD_EXTRA + 6) - front.outX() * 6,
                        middleZ + alongZ * Math.signum(along) * (ROAD_EXTRA + 6) - front.outZ() * 6},
        };
        for (double[] at : tries) {
            Optional<SiteFinder.Aligned> aligned = SiteFinder.alignToRoad(level.getServer(), village, house, at[0], at[1]);
            if (aligned.isEmpty()) {
                continue;
            }
            SiteFinder.Aligned a = aligned.get();
            SiteFinder.Spot spot = SiteFinder.checkSpot(level, village, house, a.x(), a.z(), a.rotation());
            if (!spot.ok()) {
                continue;
            }
            ConstructionSite site = villages.startConstruction(village, house.id(), new BlockCoord(a.x(), spot.y(), a.z()),
                    REASON, a.rotation(), null);
            villages.markStarted(site);
            if (VillageWork.buildQuietly(level, villages, village, site)) {
                return;
            }
            village.removeSite(site);
            villages.setDirty();
        }
        LOGGER.info("Starter village: no room for {} next to the front road", house.id());
    }
}
