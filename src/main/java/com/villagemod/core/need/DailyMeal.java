package com.villagemod.core.need;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// A REFEIÇÃO DO DIA (H5.1): decide QUEM come quando não tem comida para todos. Java puro.
//
// Regra: cada morador come 1 comida por dia. Se faltar, comem primeiro os que estão há mais dias
// sem comer (empate: a ordem da lista de moradores, para ser sempre a mesma).
public final class DailyMeal {
    private DailyMeal() {
    }

    // Quanto cada morador come por dia.
    public static final int FOOD_PER_RESIDENT = 1;

    // Quem comeu e quem ficou sem comer.
    public record Result(List<UUID> fed, List<UUID> hungry) {
    }

    // residents  -> os moradores da vila
    // hungryDays -> há quantos dias cada um está sem comer (quem não está aqui comeu ontem)
    // available  -> quantas comidas existem no estoque
    public static Result serve(List<UUID> residents, Map<UUID, Integer> hungryDays, int available) {
        List<UUID> order = new ArrayList<>(residents);
        // sort "estável": com o mesmo número de dias, mantém a ordem da lista.
        order.sort(Comparator.comparingInt((UUID resident) -> hungryDays.getOrDefault(resident, 0)).reversed());

        int meals = Math.max(0, available) / FOOD_PER_RESIDENT;
        int fedCount = Math.min(meals, order.size());
        return new Result(List.copyOf(order.subList(0, fedCount)), List.copyOf(order.subList(fedCount, order.size())));
    }
}
