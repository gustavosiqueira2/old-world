package com.villagemod.test;

import java.util.Arrays;
import java.util.Locale;

// Ajudantes comuns dos testes automáticos.
public final class GameTests {
    private GameTests() {
    }

    // Velocidade dos testes: 500 ticks por segundo (25x a velocidade normal, de 20).
    // Use runCommand(SPEED) logo depois de criar o mundo. NÃO use /tick sprint nos testes: o Fabric roda
    // o servidor no mesmo passo do cliente, e o sprint ficava a 20 ticks por segundo (medido).
    public static final String SPEED = "tick rate 500";

    // Este teste deve rodar? Sem -Ptests, roda todos. Com -Ptests=StarterChest,Construction, só os
    // testes cujo nome de classe começa com um desses nomes (sem diferença de maiúsculas).
    public static boolean shouldRun(Class<?> test) {
        String filter = System.getProperty("villagemod.tests");
        if (filter == null || filter.isBlank()) {
            return true;
        }
        String name = test.getSimpleName().toLowerCase(Locale.ROOT);
        boolean run = Arrays.stream(filter.split(","))
                .map(part -> part.trim().toLowerCase(Locale.ROOT))
                .anyMatch(part -> !part.isEmpty() && name.startsWith(part));
        if (!run) {
            System.out.println("[villagemod-test] skipped " + test.getSimpleName());
        }
        return run;
    }
}
