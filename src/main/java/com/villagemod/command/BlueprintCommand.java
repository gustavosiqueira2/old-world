package com.villagemod.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.villagemod.core.construction.Blueprint;
import com.villagemod.core.construction.BlueprintLibrary;
import com.villagemod.core.economy.ResourceType;
import com.villagemod.core.village.BlockCoord;
import com.villagemod.core.village.Village;
import com.villagemod.world.ConstructionPlans;
import com.villagemod.world.VillageSavedData;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.IdentifierArgument;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;

import java.util.Map;
import java.util.Optional;

// Comandos das plantas (H4.1):
//   /village blueprints                  -> lista as plantas carregadas
//   /village build <planta> [posição]    -> TESTE: coloca a planta inteira de uma vez
//   /village construct <planta> [posição] -> cria uma OBRA: o construtor da vila faz bloco a bloco (H4.2)
public final class BlueprintCommand {
    private BlueprintCommand() {
    }

    // Sugestões do TAB: os ids de todas as plantas carregadas.
    private static final SuggestionProvider<CommandSourceStack> BLUEPRINT_SUGGESTIONS = (context, builder) ->
            SharedSuggestionProvider.suggestResource(
                    BlueprintLibrary.all().stream().map(blueprint -> Identifier.parse(blueprint.id())), builder);

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        // Registrar "village" de novo não apaga o que o VillageCommand registrou:
        // o Brigadier junta os dois (é a mesma palavra, só ganha mais "galhos").
        dispatcher.register(Commands.literal("village")
                .then(Commands.literal("blueprints")
                        .executes(context -> list(context.getSource())))
                // /village construct <planta> [posição]: cria uma OBRA na vila; o construtor faz bloco a bloco.
                .then(Commands.literal("construct")
                        .then(Commands.argument("blueprint", IdentifierArgument.id())
                                .suggests(BLUEPRINT_SUGGESTIONS)
                                .executes(context -> construct(context.getSource(),
                                        IdentifierArgument.getId(context, "blueprint"),
                                        BlockPos.containing(context.getSource().getPosition())))
                                .then(Commands.argument("pos", BlockPosArgument.blockPos())
                                        .executes(context -> construct(context.getSource(),
                                                IdentifierArgument.getId(context, "blueprint"),
                                                BlockPosArgument.getLoadedBlockPos(context, "pos"))))))
                .then(Commands.literal("build")
                        .then(Commands.argument("blueprint", IdentifierArgument.id())
                                .suggests(BLUEPRINT_SUGGESTIONS)
                                // Sem posição: constrói onde o jogador está.
                                .executes(context -> build(context.getSource(),
                                        IdentifierArgument.getId(context, "blueprint"),
                                        BlockPos.containing(context.getSource().getPosition())))
                                // Com posição: "/village build villagemod:small_house ~ ~ ~5"
                                .then(Commands.argument("pos", BlockPosArgument.blockPos())
                                        .executes(context -> build(context.getSource(),
                                                IdentifierArgument.getId(context, "blueprint"),
                                                BlockPosArgument.getLoadedBlockPos(context, "pos")))))));
    }

    private static int list(CommandSourceStack source) {
        if (BlueprintLibrary.all().isEmpty()) {
            source.sendFailure(Component.translatable("command.villagemod.blueprints.empty"));
            return 0;
        }
        source.sendSuccess(() -> Component.translatable("command.villagemod.blueprints.header", BlueprintLibrary.all().size()), false);
        for (Blueprint blueprint : BlueprintLibrary.all()) {
            source.sendSuccess(() -> Component.translatable("command.villagemod.blueprints.entry",
                    Component.translatable(blueprint.nameKey()), blueprint.id(), blueprint.level(), costText(blueprint.cost())), false);
        }
        return BlueprintLibrary.all().size();
    }

    private static int build(CommandSourceStack source, Identifier blueprintId, BlockPos pos) {
        Optional<Blueprint> blueprint = BlueprintLibrary.get(blueprintId.toString());
        if (blueprint.isEmpty()) {
            source.sendFailure(Component.translatable("command.villagemod.build.unknown_blueprint", blueprintId.toString()));
            return 0;
        }
        ServerLevel level = source.getLevel();
        // Carrega o .nbt da planta (data/<namespace>/structure/<nome>.nbt).
        Optional<StructureTemplate> template = level.getServer().getStructureTemplateManager()
                .get(Identifier.parse(blueprint.get().structure()));
        if (template.isEmpty()) {
            source.sendFailure(Component.translatable("command.villagemod.build.missing_structure", blueprint.get().structure()));
            return 0;
        }

        // Coloca tudo de uma vez. "pos" é o canto do prédio (o menor x, y e z).
        // UPDATE_CLIENTS: avisa os jogadores dos blocos novos (sem isso, eles não apareciam na tela).
        // placeInWorld devolve false quando não colocou nada (estrutura vazia, por exemplo).
        boolean placed = template.get().placeInWorld(level, pos, pos, new StructurePlaceSettings(), level.getRandom(), Block.UPDATE_CLIENTS);
        if (!placed) {
            source.sendFailure(Component.translatable("command.villagemod.build.failed", blueprint.get().structure()));
            return 0;
        }

        var size = template.get().getSize();
        source.sendSuccess(() -> Component.translatable("command.villagemod.build.done",
                Component.translatable(blueprint.get().nameKey()), pos.getX(), pos.getY(), pos.getZ(),
                size.getX(), size.getY(), size.getZ()), false);
        return 1;
    }

    // Cria uma obra na vila que contém a posição. Quem constrói é o construtor da vila (BuildGoal).
    private static int construct(CommandSourceStack source, Identifier blueprintId, BlockPos pos) {
        Optional<Blueprint> blueprint = BlueprintLibrary.get(blueprintId.toString());
        if (blueprint.isEmpty()) {
            source.sendFailure(Component.translatable("command.villagemod.build.unknown_blueprint", blueprintId.toString()));
            return 0;
        }
        if (!ConstructionPlans.exists(source.getServer(), blueprint.get())) {
            source.sendFailure(Component.translatable("command.villagemod.build.missing_structure", blueprint.get().structure()));
            return 0;
        }
        VillageSavedData villages = VillageSavedData.get(source.getServer());
        String dimension = source.getLevel().dimension().identifier().toString();
        Optional<Village> village = villages.findContaining(dimension, pos.getX(), pos.getZ());
        if (village.isEmpty()) {
            source.sendFailure(Component.translatable("command.villagemod.construct.not_in_village"));
            return 0;
        }
        villages.startConstruction(village.get(), blueprint.get().id(), new BlockCoord(pos.getX(), pos.getY(), pos.getZ()));
        source.sendSuccess(() -> Component.translatable("command.villagemod.construct.started",
                village.get().name(), Component.translatable(blueprint.get().nameKey()),
                pos.getX(), pos.getY(), pos.getZ()), false);
        return 1;
    }

    // "120 Madeira, 49 Pedra" (com os nomes traduzidos). Sem custo: "grátis".
    private static Component costText(Map<ResourceType, Integer> cost) {
        if (cost.isEmpty()) {
            return Component.translatable("command.villagemod.blueprints.free");
        }
        MutableComponent text = Component.empty();
        boolean first = true;
        for (Map.Entry<ResourceType, Integer> entry : cost.entrySet()) {
            if (!first) {
                text.append(", ");
            }
            text.append(entry.getValue() + " ").append(Component.translatable("resource.villagemod." + entry.getKey().id()));
            first = false;
        }
        return text;
    }
}
