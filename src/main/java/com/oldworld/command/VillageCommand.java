package com.oldworld.command;

import com.oldworld.core.need.NeedReport;
import com.oldworld.world.VillageNeeds;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.oldworld.core.construction.BlueprintLibrary;
import com.oldworld.core.construction.Building;
import com.oldworld.core.economy.ResourceStock;
import com.oldworld.core.economy.ResourceType;
import com.oldworld.world.ResourceValues;
import com.oldworld.world.VillageChestScanner;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.oldworld.core.village.Village;
import com.oldworld.debug.VillageDebug;
import com.oldworld.world.VillageSavedData;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;
import java.util.Map;
import java.util.Optional;

// O comando /village. Os comandos do Minecraft usam a biblioteca "Brigadier":
// você monta uma árvore de palavras (literal) e diz o que roda (executes) no fim de cada caminho.
// Por enquanto: /village list, /village info [id] e /village debug true|false
public final class VillageCommand {
    private VillageCommand() {
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("village")
                .then(Commands.literal("list")
                        .executes(context -> list(context.getSource())))
                // /village info       -> a vila onde você está
                // /village info <id>  -> a vila com esse número (o # do /village list)
                .then(Commands.literal("info")
                        .executes(context -> infoHere(context.getSource()))
                        .then(Commands.argument("id", IntegerArgumentType.integer(1))
                                .executes(context -> infoById(context.getSource(),
                                        IntegerArgumentType.getInteger(context, "id")))))
                // /village debug true|false  ("argument" = uma parte que o jogador digita;
                // BoolArgumentType aceita só true ou false e já sugere os dois no TAB)
                .then(Commands.literal("debug")
                        .then(Commands.argument("enabled", BoolArgumentType.bool())
                                .executes(context -> debug(context.getSource(),
                                        BoolArgumentType.getBool(context, "enabled"))))));
    }

    private static int infoHere(CommandSourceStack source) {
        BlockPos pos = BlockPos.containing(source.getPosition());
        String dimension = source.getLevel().dimension().identifier().toString();
        Optional<Village> village = VillageSavedData.get(source.getServer()).findContaining(dimension, pos.getX(), pos.getZ());
        if (village.isEmpty()) {
            source.sendFailure(Component.translatable("command.oldworld.village.info.not_in_village"));
            return 0;
        }
        return info(source, village.get());
    }

    private static int infoById(CommandSourceStack source, int id) {
        Optional<Village> village = VillageSavedData.get(source.getServer()).findById(id);
        if (village.isEmpty()) {
            source.sendFailure(Component.translatable("command.oldworld.village.info.not_found", id));
            return 0;
        }
        return info(source, village.get());
    }

    // Mostra os dados de uma vila: nome, workforce, baús, tudo o que tem nos baús e o resumo em recursos.
    private static int info(CommandSourceStack source, Village village) {
        // Lê os baús agora (os que estiverem carregados), para mostrar o conteúdo atualizado.
        VillageChestScanner.scan(source.getServer(), village);

        source.sendSuccess(() -> Component.translatable("command.oldworld.village.info.header",
                village.id(), village.name(), village.workforce(), village.chests().size()), false);

        // Necessidades (H5.1): "  Comida: baixa (estoque 6, para 2 dias)".
        for (NeedReport report : VillageNeeds.reports(village)) {
            source.sendSuccess(() -> Component.translatable("command.oldworld.village.info.need",
                    Component.translatable(report.type().nameKey()), Component.translatable(report.status().nameKey()),
                    report.supply(), VillageNeeds.daysText(report)), false);
        }

        // Prédios prontos (H4.4): "  Casa de Teste (nível 1) em 10, 64, -3".
        if (!village.buildings().isEmpty()) {
            source.sendSuccess(() -> Component.translatable("command.oldworld.village.info.buildings"), false);
        }
        for (Building building : village.buildings()) {
            Component name = BlueprintLibrary.get(building.blueprintId())
                    .<Component>map(blueprint -> Component.translatable(blueprint.nameKey()))
                    .orElse(Component.literal(building.blueprintId()));
            source.sendSuccess(() -> Component.translatable("command.oldworld.village.info.building", name,
                    building.origin().x(), building.origin().y(), building.origin().z()), false);
        }

        source.sendSuccess(() -> Component.translatable("command.oldworld.village.info.chests"), false);
        Map<String, Integer> items = village.totalItems();
        if (items.isEmpty()) {
            source.sendSuccess(() -> Component.translatable("command.oldworld.village.info.empty"), false);
            return 1;
        }
        // Um item por linha: "  40x Tronco de Carvalho" (o nome vem traduzido no idioma do jogador).
        items.forEach((id, count) -> source.sendSuccess(() -> Component.translatable(
                "command.oldworld.village.info.item", count, itemName(id)), false));

        // Resumo: quanto tudo isso vale em recursos da vila.
        ResourceStock summary = ResourceValues.summarize(items);
        for (ResourceType type : ResourceType.values()) {
            source.sendSuccess(() -> Component.translatable("command.oldworld.village.info.resource",
                    Component.translatable("resource.oldworld." + type.id()), summary.get(type)), false);
        }
        return 1;
    }

    // O nome de um item a partir do id ("minecraft:oak_log" -> "Tronco de Carvalho").
    private static Component itemName(String id) {
        Identifier identifier = Identifier.tryParse(id);
        if (identifier == null || !BuiltInRegistries.ITEM.containsKey(identifier)) {
            return Component.literal(id); // item de um mod que não está mais instalado: mostra o id
        }
        return new ItemStack(BuiltInRegistries.ITEM.getValue(identifier)).getHoverName();
    }

    // Liga ou desliga o desenho dos limites das vilas para quem digitou o comando.
    private static int debug(CommandSourceStack source, boolean enabled) throws CommandSyntaxException {
        // getPlayerOrException: o comando precisa vir de um jogador (não de um bloco de comando),
        // porque o desenho aparece na tela de alguém. Se não for jogador, o jogo mostra um erro.
        ServerPlayer player = source.getPlayerOrException();
        VillageDebug.setEnabled(player, enabled);
        source.sendSuccess(() -> Component.translatable(enabled
                ? "command.oldworld.village.debug.on"
                : "command.oldworld.village.debug.off"), false);
        return 1;
    }

    // Devolve um número: quantas vilas listou. Comandos sempre devolvem um int
    // (usado por blocos de comando; 0 costuma significar "nada aconteceu").
    private static int list(CommandSourceStack source) {
        List<Village> villages = VillageSavedData.get(source.getServer()).all();

        if (villages.isEmpty()) {
            // sendSuccess(..., false): o "false" evita avisar os outros operadores no chat.
            source.sendSuccess(() -> Component.translatable("command.oldworld.village.list.empty"), false);
            return 0;
        }

        source.sendSuccess(() -> Component.translatable("command.oldworld.village.list.header", villages.size()), false);
        for (Village village : villages) {
            source.sendSuccess(() -> Component.translatable("command.oldworld.village.list.entry",
                    village.id(), village.name(), village.dimension(),
                    village.x(), village.y(), village.z(), village.radius(), village.workforce()), false);
        }
        return villages.size();
    }
}
