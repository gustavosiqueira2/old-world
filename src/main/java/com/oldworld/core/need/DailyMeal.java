package com.oldworld.core.need;

// A REFEIÇÃO DO DIA (H5.1). Java puro.
//
// Regra: cada ponto de WORKFORCE come 1 comida por dia. Se faltar comida para todos, a vila come o
// que tem e fica COM FOME (a produção e as obras andam na metade da velocidade até a próxima refeição).
public final class DailyMeal {
    private DailyMeal() {
    }

    // Quanto cada ponto de workforce come por dia.
    public static final int FOOD_PER_WORKFORCE = 1;

    // eaten  -> quanta comida sai do estoque
    // hungry -> quantos pontos de workforce ficaram sem comer (0 = todos comeram)
    public record Result(int eaten, int hungry) {
        public boolean anyHungry() {
            return hungry > 0;
        }
    }

    // Quanta comida o workforce come por dia.
    public static int perDay(int workforce) {
        return Math.max(0, workforce) * FOOD_PER_WORKFORCE;
    }

    // workforce -> o workforce da vila
    // available -> quantas comidas existem no estoque
    public static Result serve(int workforce, int available) {
        int fed = Math.min(Math.max(0, workforce), Math.max(0, available) / FOOD_PER_WORKFORCE);
        return new Result(fed * FOOD_PER_WORKFORCE, Math.max(0, workforce) - fed);
    }
}
