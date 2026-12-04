package com.oldworld.core.economy;

// ESTOQUE da vila (pedido do usuário): quanto a vila consegue guardar do que ela PRODUZ.
// Conta o material de construção + os itens que as receitas fazem (trigo, pão...) que estão nos baús da vila.
// Sem armazém cabem BASE; cada ARMAZÉM pronto soma PER_STORAGE (1 armazém = 210, 2 = 410...).
// Estoque cheio: os locais de trabalho PAUSAM (status "stock_full"), mas o workforce continua neles
// (não é liberado para outras tarefas). Java puro.
public final class VillageStock {
    private VillageStock() {
    }

    public static final int BASE = 10;
    public static final int PER_STORAGE = 200;

    // Quanto cabe com "storages" armazéns prontos.
    public static int capacity(int storages) {
        return BASE + PER_STORAGE * Math.max(0, storages);
    }

    // Um ciclo de produção que AUMENTA o estoque em "added" cabe? (Ciclo que diminui ou mantém o estoque,
    // como o pão que gasta 3 trigos para fazer 1 pão, sempre pode rodar: ele abre espaço.)
    public static boolean fits(int used, int capacity, int added) {
        return added <= 0 || used + added <= capacity;
    }
}
