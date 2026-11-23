package com.villagemod.core.village;

import java.util.Locale;
import java.util.random.RandomGenerator;

// O tipo de morador. Java puro (enum = uma lista fixa de valores possíveis).
public enum SettlerKind {
    MAN(1.0),
    WOMAN(1.0),
    CHILD(0.6); // a criança é desenhada (e colide) com 60% do tamanho de um adulto

    // Quantas texturas cada tipo tem (man_1.png, man_2.png...). Aumente aqui ao desenhar mais.
    public static final int TEXTURE_VARIANTS = 2;

    private final double scale;

    SettlerKind(double scale) {
        this.scale = scale;
    }

    public double scale() {
        return scale;
    }

    // Nome em minúsculas, usado para salvar no mundo e no nome dos arquivos de textura.
    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    // Converte de volta o texto salvo. Se o texto for desconhecido (save antigo ou corrompido), vira MAN.
    public static SettlerKind fromId(String id) {
        for (SettlerKind kind : values()) {
            if (kind.id().equals(id)) {
                return kind;
            }
        }
        return MAN;
    }

    // Sorteio: 40% homem, 40% mulher, 20% criança.
    public static SettlerKind random(RandomGenerator random) {
        int roll = random.nextInt(10);
        if (roll < 4) {
            return MAN;
        }
        if (roll < 8) {
            return WOMAN;
        }
        return CHILD;
    }
}
