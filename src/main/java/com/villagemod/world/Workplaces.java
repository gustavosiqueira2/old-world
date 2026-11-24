package com.villagemod.world;

import com.villagemod.content.entity.SettlerEntity;
import com.villagemod.core.construction.Blueprint;
import com.villagemod.core.construction.BlueprintLibrary;
import com.villagemod.core.construction.Building;
import com.villagemod.core.construction.Workplace;
import com.villagemod.core.economy.ProductionRecipe;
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
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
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
        // Primeiro os locais que produzem do nada (campo), depois os que gastam insumos (padaria):
        // assim o trigo que acabou de sair já serve para o pão no mesmo segundo.
        List<Building> ordered = new ArrayList<>(village.buildings());
        ordered.sort(Comparator.comparing(b -> of(b).map(Workplace::needsInputs).orElse(false)));
        for (Building building : ordered) {
            Optional<Workplace> found = of(building);
            if (found.isEmpty()) {
                continue;
            }
            Workplace workplace = found.get();
            WorkplaceState state = village.workplace(building);

            // Quantos dos trabalhadores deste local estão NO POSTO agora (os outros ainda estão a caminho).
            // "effort" conta em MEIOS: 2 por trabalhador bem alimentado, 1 por quem está com fome
            // (com fome trabalha na metade da velocidade, H5.6).
            List<UUID> workers = village.workersOf(building.workKey());
            int atPost = 0;
            int effort = 0;
            for (UUID worker : workers) {
                if (level.getEntity(worker) instanceof SettlerEntity settler && settler.isAtWorkstation()) {
                    atPost++;
                    effort += village.isHungry(worker) ? 1 : 2;
                }
            }
            state.setStatus(atPost > 0 ? "working" : workers.isEmpty() ? "" : "walking");
            state.setMissing(Map.of());

            List<ProductionRecipe> recipes = workplace.loadedRecipes();
            if (atPost == 0 || recipes.isEmpty()) {
                continue;
            }
            // O relógio anda 1 tick por trabalhador no posto: 2 trabalhadores = 2 vezes mais rápido.
            int progress = state.progress() + ticks * effort / 2;
            // Cada vez que o relógio completa um CICLO da receita: gasta os insumos e guarda as saídas.
            while (true) {
                ProductionRecipe recipe = currentRecipe(level, village, workplace);
                if (progress < recipe.workTicks()) {
                    break;
                }
                Map<String, Integer> missing = missingInputs(level, village, recipe.inputs());
                if (!missing.isEmpty()) {
                    // Nenhuma receita tem os insumos (ex.: sem trigo): o local PAUSA com o ciclo
                    // "quase pronto", esperando. O painel mostra o que falta da primeira receita.
                    state.setStatus("no_input");
                    state.setMissing(missing);
                    progress = recipe.workTicks();
                    break;
                }
                if (!fits(level, village, recipe.outputs())) {
                    // Baús cheios: o local PAUSA com o ciclo pronto, esperando espaço.
                    state.setStatus("full");
                    progress = recipe.workTicks();
                    break;
                }
                takeInputs(level, village, recipe.inputs());
                storeOutputs(level, village, recipe.outputs());
                progress -= recipe.workTicks();
                producedSomething = true;
            }
            villages.setWorkProgress(village, building, progress);
        }
        if (producedSomething) {
            VillageChestScanner.scan(level.getServer(), village); // atualiza a cópia dos baús (painéis)
        }
    }

    // A receita que o local está fazendo agora: a PRIMEIRA da lista que tem todos os insumos nos baús;
    // se nenhuma tem, a primeira da lista (é dela que o painel mostra o tempo e o que falta).
    // Só chame com workplace.produces() == true.
    public static ProductionRecipe currentRecipe(ServerLevel level, Village village, Workplace workplace) {
        List<ProductionRecipe> recipes = workplace.loadedRecipes();
        for (ProductionRecipe recipe : recipes) {
            if (missingInputs(level, village, recipe.inputs()).isEmpty()) {
                return recipe;
            }
        }
        return recipes.getFirst();
    }

    // Todas as saídas de um ciclo cabem nos baús? (cada uma conferida sozinha: com 2 saídas
    // diferentes disputando o último espaço vazio, pode sobrar 1 pilha; é raro e aceitável por enquanto)
    private static boolean fits(ServerLevel level, Village village, Map<String, Integer> outputs) {
        for (Map.Entry<String, Integer> output : outputs.entrySet()) {
            Optional<Item> item = BuiltInRegistries.ITEM.getOptional(Identifier.parse(output.getKey()));
            if (item.isPresent() && VillageChests.roomFor(level, village, item.get()) < output.getValue()) {
                return false;
            }
        }
        return true;
    }

    // Guarda as saídas de um ciclo nos baús da vila (chamado depois de conferir com fits).
    private static void storeOutputs(ServerLevel level, Village village, Map<String, Integer> outputs) {
        outputs.forEach((id, amount) -> BuiltInRegistries.ITEM.getOptional(Identifier.parse(id))
                .ifPresent(item -> VillageChests.putInVillage(level, village, item, amount)));
    }

    // Quais insumos de 1 ciclo ainda faltam nos baús da vila ({itemId: quanto falta}). Vazio = tem tudo.
    private static Map<String, Integer> missingInputs(ServerLevel level, Village village, Map<String, Integer> inputs) {
        Map<String, Integer> missing = new LinkedHashMap<>();
        for (Map.Entry<String, Integer> input : inputs.entrySet()) {
            Optional<Item> item = BuiltInRegistries.ITEM.getOptional(Identifier.parse(input.getKey()));
            int have = item.map(i -> VillageChests.count(level, village, stack -> stack.is(i))).orElse(0);
            if (have < input.getValue()) {
                missing.put(input.getKey(), input.getValue() - have);
            }
        }
        return missing;
    }

    // Tira dos baús os insumos de 1 item (chamado só depois de conferir que tem tudo).
    private static void takeInputs(ServerLevel level, Village village, Map<String, Integer> inputs) {
        inputs.forEach((id, amount) -> BuiltInRegistries.ITEM.getOptional(Identifier.parse(id))
                .ifPresent(item -> VillageChests.takeMatching(level, village, stack -> stack.is(item), amount)));
    }

    // H5.4: as PLANTAÇÕES da planta (blocos de trigo, cenoura...), já na posição do mundo.
    // Um local com plantações é um CAMPO: o trabalhador anda entre elas colhendo e replantando
    // (só visual: a produção continua sendo a do relógio, no tick acima).
    public static List<BlockPos> cropsOf(MinecraftServer server, Building building) {
        BlockPos origin = new BlockPos(building.origin().x(), building.origin().y(), building.origin().z());
        List<BlockPos> crops = new ArrayList<>();
        ConstructionPlans.get(server, building.blueprintId()).ifPresent(plan -> {
            for (Map.Entry<BlockPos, BlockState> entry : plan.target().entrySet()) {
                if (entry.getValue().getBlock() instanceof CropBlock) {
                    crops.add(origin.offset(entry.getKey()));
                }
            }
        });
        crops.sort(Comparator.comparingInt((BlockPos p) -> p.getZ()).thenComparingInt(p -> p.getX())); // ordem fixa
        return crops;
    }

    // A plantação que a planta tem nesta posição do mundo, recém-plantada (idade 0), ou null.
    @Nullable
    public static BlockState plantAt(MinecraftServer server, Building building, BlockPos pos) {
        BlockPos relative = pos.subtract(new BlockPos(building.origin().x(), building.origin().y(), building.origin().z()));
        return ConstructionPlans.get(server, building.blueprintId())
                .map(plan -> plan.target().get(relative))
                .filter(state -> state.getBlock() instanceof CropBlock)
                .map(state -> ((CropBlock) state.getBlock()).getStateForAge(0))
                .orElse(null);
    }
}
