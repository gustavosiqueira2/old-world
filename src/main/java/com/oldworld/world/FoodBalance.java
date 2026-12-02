package com.oldworld.world;

import com.oldworld.core.construction.Building;
import com.oldworld.core.construction.Workplace;
import com.oldworld.core.economy.ProductionBalance;
import com.oldworld.core.economy.ProductionRecipe;
import com.oldworld.core.need.DailyMeal;
import com.oldworld.core.village.Village;
import com.oldworld.core.work.TaskType;
import com.oldworld.core.work.WorkScheduler;
import com.oldworld.core.work.WorkTask;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

// O SALDO DE COMIDA POR DIA da vila (H5.6):
//   produzido = comida que os locais de trabalho fazem num dia (com o WORKFORCE da vila distribuído
//               nas vagas do jeito que o distribuidor faz: 1 em cada local, depois as vagas extras)
//   comido    = 1 por ponto de workforce
//   saldo     = produzido - comido. Saldo +2 = a comida aguenta mais 2 de workforce.
// É a produção "de um dia normal" (todo mundo no posto o dia todo), não a de agora: de noite, ou
// com alguém construindo, a produção real é menor, mas o saldo não fica pulando o tempo todo.
public record FoodBalance(int producedPerDay, int eatenPerDay) {

    public int balance() {
        return producedPerDay - eatenPerDay;
    }

    public static FoodBalance of(Village village) {
        // Só as tarefas de TRABALHO (construir é temporário).
        List<WorkTask> work = VillageWork.tasks(village, 0).stream()
                .filter(task -> task.type() == TaskType.WORK)
                .toList();
        Map<String, Integer> workers = WorkScheduler.slotTargets(work, village.workforce());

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
                DailyMeal.perDay(village.workforce()));
    }
}
