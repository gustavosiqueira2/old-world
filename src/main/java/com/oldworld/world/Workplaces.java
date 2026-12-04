package com.oldworld.world;

import com.oldworld.core.construction.ConstructionSite;

import com.oldworld.core.construction.Blueprint;
import com.oldworld.core.construction.BlueprintLibrary;
import com.oldworld.core.construction.Building;
import com.oldworld.core.construction.BuildingCategory;
import com.oldworld.core.construction.Workplace;
import com.oldworld.core.economy.ProductionLibrary;
import com.oldworld.core.economy.ProductionRecipe;
import com.oldworld.core.economy.VillageStock;
import com.oldworld.core.village.Village;
import com.oldworld.core.work.WorkplaceState;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

// Os LOCAIS DE TRABALHO da vila no mundo (H5.2): a PRODUÇÃO. A cada segundo, cada ponto de
// WORKFORCE que o distribuidor pôs no local adianta o relógio dele; quando completa, o item produzido
// vai direto para os baús da vila. Não há ninguém andando até o posto: é tudo conta.
public final class Workplaces {
    private Workplaces() {
    }

    // O local de trabalho do prédio (vazio se a planta não tem "workplace").
    public static Optional<Workplace> of(Building building) {
        return BlueprintLibrary.get(building.blueprintId()).map(Blueprint::workplace);
    }

    // Chamado pelo VillageWork a cada segundo ("ticks" = quantos ticks se passaram), depois de
    // repartir o trabalho. Atualiza o status de cada local e faz a produção andar.
    public static void tick(ServerLevel level, Village village, int ticks) {
        VillageSavedData villages = VillageSavedData.get(level.getServer());
        boolean producedSomething = false;
        // ESTOQUE da vila (VillageStock): quanto já tem e quanto cabe. Anda junto com a produção deste segundo.
        int stock = stockUsed(level, village);
        int capacity = stockCapacity(village);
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

            // Quanto workforce está neste local agora. "effort" conta em MEIOS: 2 por ponto de workforce,
            // ou 1 com a vila com fome (com fome trabalha na metade da velocidade, H5.6).
            int workers = village.workforceOf(building.workKey());
            int effort = workers * (village.hungry() ? 1 : 2);
            state.setStatus(workers > 0 ? "working" : "");
            state.setMissing(Map.of());

            List<ProductionRecipe> recipes = workplace.loadedRecipes();
            if (workers == 0 || recipes.isEmpty()) {
                continue;
            }
            // O relógio anda 1 tick por ponto de workforce: 2 de workforce = 2 vezes mais rápido.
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
                int added = total(recipe.outputs()) - total(recipe.inputs());
                if (!VillageStock.fits(stock, capacity, added)) {
                    // ESTOQUE cheio: o local PAUSA com o ciclo pronto, esperando a vila gastar ou construir
                    // um armazém. O workforce continua aqui (não é liberado, pedido do usuário).
                    state.setStatus("stock_full");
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
                stock += added;
                progress -= recipe.workTicks();
                producedSomething = true;
            }
            villages.setWorkProgress(village, building, progress);
        }
        if (producedSomething) {
            VillageChestScanner.scan(level.getServer(), village); // atualiza a cópia dos baús (painéis)
        }
    }

    // Quanto CABE no estoque da vila: a base + cada armazém PRONTO (obra de armazém ainda não conta).
    public static int stockCapacity(Village village) {
        int storages = (int) village.buildings().stream()
                .filter(building -> BlueprintLibrary.get(building.blueprintId())
                        .map(blueprint -> blueprint.category() == BuildingCategory.STORAGE).orElse(false))
                .count();
        return VillageStock.capacity(storages);
    }

    // Quanto o estoque da vila tem agora: o material de construção + os itens que alguma receita produz
    // (trigo, pão...) guardados nos baús da vila. Outras coisas nos baús (as do jogador) não contam.
    public static int stockUsed(ServerLevel level, Village village) {
        Set<Item> produced = new HashSet<>();
        for (ProductionRecipe recipe : ProductionLibrary.all()) {
            for (String id : recipe.outputs().keySet()) {
                BuiltInRegistries.ITEM.getOptional(Identifier.parse(id)).ifPresent(produced::add);
            }
        }
        int items = produced.isEmpty() ? 0 : VillageChests.count(level, village, stack -> produced.contains(stack.getItem()));
        return village.material() + items;
    }

    // Soma das quantidades de uma lista de itens ({itemId: quantidade}).
    private static int total(Map<String, Integer> items) {
        return items.values().stream().mapToInt(Integer::intValue).sum();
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
    // A saída "oldworld:material" (a mina) não é item: soma no MATERIAL DE CONSTRUÇÃO da vila.
    private static void storeOutputs(ServerLevel level, Village village, Map<String, Integer> outputs) {
        outputs.forEach((id, amount) -> {
            if (id.equals(ConstructionSite.MISSING_MATERIAL)) {
                VillageSavedData.get(level.getServer()).addMaterial(village, amount);
                return;
            }
            BuiltInRegistries.ITEM.getOptional(Identifier.parse(id))
                    .ifPresent(item -> VillageChests.putInVillage(level, village, item, amount));
        });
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
}
