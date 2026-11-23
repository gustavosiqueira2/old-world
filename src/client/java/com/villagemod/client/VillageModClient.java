package com.villagemod.client;

import net.fabricmc.api.ClientModInitializer;

// Código que só roda no cliente (o jogo com tela), nunca no servidor dedicado.
// Aqui vão entrar telas (GUI), renderizadores de entidade e outras coisas visuais.
// Ele fica num "source set" separado (src/client) para o Gradle impedir que o código comum
// use classes de cliente por engano, o que faria o servidor travar ao iniciar.
public class VillageModClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        // Ainda vazio. O primeiro uso será o renderizador do morador (H2.1).
    }
}
