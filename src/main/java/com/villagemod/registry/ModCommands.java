package com.villagemod.registry;

import com.villagemod.command.BlueprintCommand;
import com.villagemod.command.VillageCommand;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;

// Registra os comandos do mod.
public final class ModCommands {
    private ModCommands() {
    }

    public static void initialize() {
        // Evento do Fabric: avisa a hora certa de registrar comandos (cada vez que um servidor
        // é criado, inclusive ao abrir um mundo no single player).
        CommandRegistrationCallback.EVENT.register((dispatcher, buildContext, environment) -> {
            VillageCommand.register(dispatcher);
            BlueprintCommand.register(dispatcher);
        });
    }
}
