package com.oldworld.core.construction;

import java.util.Map;
import java.util.Set;

// Plantas que mudaram de nome ou foram apagadas (H6.1). Java puro.
//
// O save da vila guarda o id da planta de cada obra e de cada prédio. Quando uma planta muda de nome,
// o save antigo ainda tem o nome velho, e o jogo não acharia mais a planta. Ao CARREGAR o save, o
// VillageSavedData passa cada id por aqui: nome antigo vira o novo; planta apagada sai da vila.
// No próximo salvamento, o arquivo já fica com os nomes novos.
//
// Para renomear uma planta no futuro: renomeie os arquivos e adicione uma linha em RENAMED.
public final class BlueprintRenames {
    private BlueprintRenames() {
    }

    // Nome antigo -> nome novo.
    private static final Map<String, String> RENAMED = Map.of(
            "oldworld:test_house_1", "oldworld:e_house_simple_1",
            "oldworld:test_house_2", "oldworld:e_house_simple_2",
            // A fazenda nova (casa principal + campos 3x3 ligados a ela) toma o lugar do campo antigo.
            "oldworld:e_fac_wheat", "oldworld:e_fac_wheat_main",
            // A casa modular de teste deu lugar às 6 variações da casa (mesmo lote 9x9).
            "oldworld:e_house_modular_tst", "oldworld:e_house_1");

    // Plantas que não existem mais e não têm substituta (a casa gerada por script na H4.1).
    private static final Set<String> REMOVED = Set.of("oldworld:small_house",
            // As casas simples (não quadradas) saíram: o padrão agora é a casa modular (lote quadrado).
            "oldworld:e_house_simple_1", "oldworld:e_house_simple_2",
            // A praça saiu junto com a categoria "centro" (não servia para nada, pedido do usuário).
            "oldworld:e_center_main_1");

    // O id atual de uma planta: o nome novo se ela foi renomeada; senão, o mesmo id.
    public static String current(String blueprintId) {
        return RENAMED.getOrDefault(blueprintId, blueprintId);
    }

    // A planta foi apagada? (obras e prédios dela saem da vila ao carregar o save)
    public static boolean removed(String blueprintId) {
        return REMOVED.contains(blueprintId);
    }

    // Atualiza a planta dentro de uma CHAVE de tarefa ou de local de trabalho:
    // "work:oldworld:test_house_1@1,64,2" -> "work:oldworld:e_house_simple_1@1,64,2".
    public static String currentKey(String key) {
        int colon = key.indexOf(':');
        int at = key.lastIndexOf('@');
        if (colon < 0 || at < colon) {
            return key;
        }
        return key.substring(0, colon + 1) + current(key.substring(colon + 1, at)) + key.substring(at);
    }

    // A chave aponta para uma planta apagada?
    public static boolean removedKey(String key) {
        int colon = key.indexOf(':');
        int at = key.lastIndexOf('@');
        return colon >= 0 && at > colon && removed(key.substring(colon + 1, at));
    }
}
