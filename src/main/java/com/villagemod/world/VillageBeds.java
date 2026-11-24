package com.villagemod.world;

import com.villagemod.content.entity.SettlerEntity;
import com.villagemod.core.construction.Building;
import com.villagemod.core.village.Village;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.BedBlock;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

// As CAMAS da vila (pedido do usuário): toda cama dos prédios prontos procura um morador sem cama.
// Roda de tempos em tempos (VillageWork), então vale para:
//  - a casa que acabou de ficar pronta (as camas novas ganham dono);
//  - morador novo, ou que perdeu a cama (quebrada, ou a melhoria da casa mudou a cama de lugar);
//  - cama que ficou livre porque o dono morreu.
// O dono fica salvo no próprio morador ("bed" no SettlerEntity), como no Marcador de Cama.
public final class VillageBeds {
    private VillageBeds() {
    }

    // Distribui as camas livres para os moradores sem cama. Devolve quantas camas foram dadas.
    // Só faz a conta com TODOS os moradores carregados: um morador longe (não carregado) pode ser
    // dono de uma cama, e a cama dele pareceria livre.
    public static int assign(ServerLevel level, Village village) {
        List<SettlerEntity> residents = new ArrayList<>();
        for (UUID id : village.residents()) {
            if (!(level.getEntity(id) instanceof SettlerEntity settler)) {
                return 0;
            }
            residents.add(settler);
        }

        // Quem já tem cama (que ainda existe) e quem não tem.
        Set<BlockPos> owned = new HashSet<>();
        List<SettlerEntity> homeless = new ArrayList<>();
        for (SettlerEntity settler : residents) {
            BlockPos bed = settler.getBedPos();
            if (bed != null && isBed(level, bed)) {
                owned.add(bed);
            } else {
                homeless.add(settler);
            }
        }
        if (homeless.isEmpty()) {
            return 0;
        }

        // As camas livres dos prédios prontos, na ordem dos prédios (a casa mais antiga primeiro).
        int given = 0;
        for (BlockPos bed : bedsOf(level, village)) {
            if (given >= homeless.size()) {
                break;
            }
            if (!owned.contains(bed) && isBed(level, bed)) {
                homeless.get(given).assignBed(bed);
                owned.add(bed);
                given++;
            }
        }
        return given;
    }

    // As cabeceiras das camas de todos os prédios prontos da vila, já na posição do mundo.
    public static List<BlockPos> bedsOf(ServerLevel level, Village village) {
        List<BlockPos> beds = new ArrayList<>();
        for (Building building : village.buildings()) {
            BlockPos origin = new BlockPos(building.origin().x(), building.origin().y(), building.origin().z());
            ConstructionPlans.get(level.getServer(), building.blueprintId()).ifPresent(plan ->
                    plan.bedHeads().forEach(head -> beds.add(origin.offset(head))));
        }
        return beds;
    }

    private static boolean isBed(ServerLevel level, BlockPos pos) {
        return level.isLoaded(pos) && level.getBlockState(pos).getBlock() instanceof BedBlock;
    }
}
