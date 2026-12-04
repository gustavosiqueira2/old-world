package com.oldworld.core.dialogue;

import java.util.List;

// As falas dos NPCs. Java puro (sem Fabric), como todo o pacote core.
//
// Cada fala é uma CHAVE DE TRADUÇÃO, não o texto: o servidor escolhe as chaves e o cliente
// traduz no idioma do jogador (pt_br ou en_us). Assim o servidor nunca precisa saber o idioma de ninguém.
public final class NpcDialogue {
    private NpcDialogue() {
    }

    // Falas fixas de teste, mostradas em sequência (Enter ou clique passa para a próxima).
    // Por enquanto todo NPC fala estas; um sistema de diálogos de verdade fica para outra história.
    public static final List<String> TEST_LINES = List.of(
            "dialogue.oldworld.test.1",
            "dialogue.oldworld.test.2",
            "dialogue.oldworld.test.3");
}
