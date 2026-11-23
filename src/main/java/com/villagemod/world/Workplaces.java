package com.villagemod.world;

import com.villagemod.content.entity.SettlerEntity;
import com.villagemod.core.construction.Blueprint;
import com.villagemod.core.construction.BlueprintLibrary;
import com.villagemod.core.construction.Building;
import com.villagemod.core.construction.Workplace;
import com.villagemod.core.village.Village;
import com.villagemod.core.work.WorkplaceState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

// Os LOCAIS DE TRABALHO da vila no mundo (H5.2):
//  - onde fica o POSTO de cada local (o bloco "workstation" da planta, ex.: o Forno de Pão);
//  - a PRODUÇÃO: a cada segundo, cada trabalhador que está NO POSTO adianta o relógio do local;
//    quando completa, o item produzido vai direto para os baús da vila.
// Quem anda até o posto e fica lá é o WorkGoal do morador.
public final class Workplaces {
    private Workplaces() {
    }

    // O local de trabalho do prédio (vazio se a planta não tem "workplace").
    public static Optional<Workplace> of(Building building) {
        return BlueprintLibrary.get(building.blueprintId()).map(Blueprint::workplace);
    }

    // Onde fica o posto: o primeiro bloco "workstation" da planta. Se a planta não tem esse bloco
    // (ou não diz qual é), o posto é o meio do prédio, um bloco acima do piso.
    public static BlockPos postOf(MinecraftServer server, Building building, Workplace workplace) {
        BlockPos origin = new BlockPos(building.origin().x(), building.origin().y(), building.origin().z());
        Optional<ConstructionPlans.Plan> plan = ConstructionPlans.get(server, building.blueprintId());
        if (plan.isEmpty()) {
            return origin;
        }
        if (!workplace.workstation().isEmpty()) {
            for (Map.Entry<BlockPos, BlockState> entry : plan.get().target().entrySet()) {
                Identifier id = BuiltInRegistries.BLOCK.getKey(entry.getValue().getBlock());
                if (id.toString().equals(workplace.workstation())) {
                    return origin.offset(entry.getKey());
                }
            }
        }
        Vec3i size = plan.get().size();
        return origin.offset(size.getX() / 2, 1, size.getZ() / 2);
    }

    // Onde o trabalhador FICA EM PÉ para usar o posto: o bloco na FRENTE do posto (o lado da boca do
    // forno, pela propriedade FACING), descendo até achar chão; se a frente estiver bloqueada, outro lado.
    // Um lugar em pé = ar nos pés e na cabeça, e bloco sólido embaixo.
    // Sem nenhum lugar livre, devolve o próprio posto (o WorkGoal trabalha de onde conseguir chegar).
    public static BlockPos standingSpot(ServerLevel level, BlockPos post) {
        List<Direction> sides = new ArrayList<>();
        BlockState postState = level.getBlockState(post);
        if (postState.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
            sides.add(postState.getValue(BlockStateProperties.HORIZONTAL_FACING)); // a frente primeiro
        }
        for (Direction side : Direction.Plane.HORIZONTAL) {
            if (!sides.contains(side)) {
                sides.add(side);
            }
        }
        for (Direction side : sides) {
            BlockPos beside = post.relative(side);
            // Tenta na altura do posto e até 2 blocos abaixo (posto em cima de um balcão ou pedestal).
            for (int down = 0; down <= 2; down++) {
                BlockPos feet = beside.below(down);
                if (canStand(level, feet)) {
                    return feet;
                }
            }
        }
        return post;
    }

    private static boolean canStand(ServerLevel level, BlockPos feet) {
        return level.getBlockState(feet).getCollisionShape(level, feet).isEmpty()
                && level.getBlockState(feet.above()).getCollisionShape(level, feet.above()).isEmpty()
                && level.getBlockState(feet.below()).isFaceSturdy(level, feet.below(), Direction.UP);
    }

    // Chamado pelo VillageWork a cada segundo ("ticks" = quantos ticks se passaram), depois de
    // repartir o trabalho. Atualiza o status de cada local e faz a produção andar.
    public static void tick(ServerLevel level, Village village, int ticks) {
        VillageSavedData villages = VillageSavedData.get(level.getServer());
        boolean producedSomething = false;
        for (Building building : village.buildings()) {
            Optional<Workplace> found = of(building);
            if (found.isEmpty()) {
                continue;
            }
            Workplace workplace = found.get();
            WorkplaceState state = village.workplace(building);

            // Quantos dos trabalhadores deste local estão NO POSTO agora (os outros ainda estão a caminho).
            List<UUID> workers = village.workersOf(building.workKey());
            int atPost = 0;
            for (UUID worker : workers) {
                if (level.getEntity(worker) instanceof SettlerEntity settler && settler.isAtWorkstation()) {
                    atPost++;
                }
            }
            state.setStatus(atPost > 0 ? "working" : workers.isEmpty() ? "" : "walking");

            if (atPost == 0 || !workplace.produces()) {
                continue;
            }
            Optional<Item> output = BuiltInRegistries.ITEM.getOptional(Identifier.parse(workplace.output()));
            if (output.isEmpty()) {
                continue; // item que não existe (erro de digitação no JSON)
            }
            // O relógio anda 1 tick por trabalhador no posto: 2 trabalhadores = 2 vezes mais rápido.
            int perItem = workplace.ticksPerItem();
            int progress = state.progress() + ticks * atPost;
            int ready = progress / perItem;
            if (ready > 0) {
                int stored = VillageChests.putInVillage(level, village, output.get(), ready);
                progress -= stored * perItem;
                producedSomething |= stored > 0;
                if (stored < ready) {
                    // Baús cheios: o local PAUSA com o item pronto, esperando espaço.
                    state.setStatus("full");
                    progress = Math.min(progress, perItem);
                }
            }
            villages.setWorkProgress(village, building, progress);
        }
        if (producedSomething) {
            VillageChestScanner.scan(level.getServer(), village); // atualiza a cópia dos baús (painéis)
        }
    }
}
