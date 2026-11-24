package com.villagemod.world;

import com.villagemod.core.construction.Building;
import com.villagemod.core.construction.Workplace;
import com.villagemod.core.economy.ProductionBalance;
import com.villagemod.core.economy.ProductionRecipe;
import com.villagemod.core.need.DailyMeal;
import com.villagemod.core.village.SettlerKind;
import com.villagemod.core.village.Village;
import com.villagemod.core.work.TaskType;
import com.villagemod.core.work.WorkScheduler;
import com.villagemod.core.work.WorkTask;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

// O SALDO DE COMIDA POR DIA da vila (H5.6):
//   produzido = comida que os locais de trabalho fazem num dia (com os adultos da vila distribuídos
//               nas vagas do jeito que o distribuidor faz: 1 em cada local, depois as vagas extras)
//   comido    = 1 por morador (crianças também comem)
//   saldo     = produzido - comido. Saldo +2 = a comida aguenta mais 2 moradores.
// É a produção "de um dia normal" (todo mundo no posto o dia todo), não a de agora: de noite, ou
// com alguém construindo, a produção real é menor, mas o saldo não fica pulando o tempo todo.
public record FoodBalance(int producedPerDay, int eatenPerDay) {

    public int balance() {
        return producedPerDay - eatenPerDay;
    }

    public static FoodBalance of(Village village) {
        int adults = (int) village.residents().stream()
                .filter(id -> !SettlerKind.CHILD.id().equals(village.residentKinds().get(id)))
                .count();
        // Só as tarefas de TRABALHO (construir é temporário).
        List<WorkTask> work = VillageWork.tasks(village, 0).stream()
                .filter(task -> task.type() == TaskType.WORK)
                .toList();
        Map<String, Integer> workers = WorkScheduler.slotTargets(work, adults);

        List<ProductionBalance.Line> lines = new ArrayList<>();
        for (Building building : village.buildings()) {
            Workplace workplace = Workplaces.of(building).orElse(null);
            int n = workers.getOrDefault(building.workKey(), 0);
            if (workplace == null || n <= 0) {
                continue;
            }
            List<ProductionRecipe> recipes = workplace.loadedRecipes();
            if (!recipes.isEmpty()) {
                lines.add(new ProductionBalance.Line(recipes.getFirst(), n)); // a receita principal do local
            }
        }
        double food = ProductionBalance.perDay(lines, Workplace.PRODUCTIVE_TICKS_PER_DAY).entrySet().stream()
                .filter(entry -> VillageNeeds.isFood(entry.getKey()))
                .mapToDouble(entry -> Math.max(0, entry.getValue()))
                .sum();
        // + 0.0001: 9000 / 2250 * 1 pode dar 3.9999999 por arredondamento do double.
        return new FoodBalance((int) Math.floor(food + 0.0001),
                village.residents().size() * DailyMeal.FOOD_PER_RESIDENT);
    }
}
