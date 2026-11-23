package com.villagemod.command;

import com.mojang.brigadier.CommandDispatcher;
import com.villagemod.core.village.Village;
import com.villagemod.world.VillageSavedData;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;

import java.util.List;

// O comando /village. Os comandos do Minecraft usam a biblioteca "Brigadier":
// você monta uma árvore de palavras (literal) e diz o que roda (executes) no fim de cada caminho.
// Por enquanto: /village list
public final class VillageCommand {
    private VillageCommand() {
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("village")
                .then(Commands.literal("list")
                        .executes(context -> list(context.getSource()))));
    }

    // Devolve um número: quantas vilas listou. Comandos sempre devolvem um int
    // (usado por blocos de comando; 0 costuma significar "nada aconteceu").
    private static int list(CommandSourceStack source) {
        List<Village> villages = VillageSavedData.get(source.getServer()).all();

        if (villages.isEmpty()) {
            // sendSuccess(..., false): o "false" evita avisar os outros operadores no chat.
            source.sendSuccess(() -> Component.translatable("command.villagemod.village.list.empty"), false);
            return 0;
        }

        source.sendSuccess(() -> Component.translatable("command.villagemod.village.list.header", villages.size()), false);
        for (Village village : villages) {
            source.sendSuccess(() -> Component.translatable("command.villagemod.village.list.entry",
                    village.id(), village.name(), village.dimension(),
                    village.x(), village.y(), village.z(), village.radius()), false);
        }
        return villages.size();
    }
}
