package com.villagemod.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.villagemod.core.village.Village;
import com.villagemod.debug.VillageDebug;
import com.villagemod.world.VillageSavedData;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;

// O comando /village. Os comandos do Minecraft usam a biblioteca "Brigadier":
// você monta uma árvore de palavras (literal) e diz o que roda (executes) no fim de cada caminho.
// Por enquanto: /village list  e  /village debug true|false
public final class VillageCommand {
    private VillageCommand() {
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("village")
                .then(Commands.literal("list")
                        .executes(context -> list(context.getSource())))
                // /village debug true|false  ("argument" = uma parte que o jogador digita;
                // BoolArgumentType aceita só true ou false e já sugere os dois no TAB)
                .then(Commands.literal("debug")
                        .then(Commands.argument("enabled", BoolArgumentType.bool())
                                .executes(context -> debug(context.getSource(),
                                        BoolArgumentType.getBool(context, "enabled"))))));
    }

    // Liga ou desliga o desenho dos limites das vilas para quem digitou o comando.
    private static int debug(CommandSourceStack source, boolean enabled) throws CommandSyntaxException {
        // getPlayerOrException: o comando precisa vir de um jogador (não de um bloco de comando),
        // porque o desenho aparece na tela de alguém. Se não for jogador, o jogo mostra um erro.
        ServerPlayer player = source.getPlayerOrException();
        VillageDebug.setEnabled(player, enabled);
        source.sendSuccess(() -> Component.translatable(enabled
                ? "command.villagemod.village.debug.on"
                : "command.villagemod.village.debug.off"), false);
        return 1;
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
                    village.x(), village.y(), village.z(), village.radius(), village.residents().size()), false);
        }
        return villages.size();
    }
}
