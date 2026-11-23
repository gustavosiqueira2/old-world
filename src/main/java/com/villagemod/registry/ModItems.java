package com.villagemod.registry;

// Todos os itens do mod (que não são blocos) ficam listados aqui.
// Ainda está vazio: as moedas da H1.1 vão entrar aqui, por exemplo:
//   public static final Item COPPER_COIN = ModRegistry.registerItem("copper_coin", new Item.Properties());
// Os itens dos blocos são criados automaticamente pelo ModRegistry.registerBlock.
public final class ModItems {
    private ModItems() {
    }

    // Mesmo truque do ModBlocks: chamar este método faz a classe carregar e registrar os itens.
    public static void initialize() {
    }
}
