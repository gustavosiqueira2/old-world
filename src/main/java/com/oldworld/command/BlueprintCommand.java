package com.oldworld.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.oldworld.core.construction.Blueprint;
import com.oldworld.core.construction.BlueprintLibrary;
import com.oldworld.core.construction.Building;
import com.oldworld.core.economy.ResourceType;
import com.oldworld.core.village.BlockCoord;
import com.oldworld.core.village.Village;
import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.oldworld.registry.ModBlocks;
import com.oldworld.world.ConstructionPlans;
import com.oldworld.world.VillagePlanner;
import com.oldworld.world.VillageWork;
import com.oldworld.world.ModSettings;
import com.oldworld.world.VillageSavedData;
import net.minecraft.ChatFormatting;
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
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.BlockIgnoreProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

// Comandos das plantas (H4.1):
//   /village blueprints                  -> lista as plantas carregadas
//   /village build <planta> [posição]    -> TESTE: coloca a planta inteira de uma vez
//   /village construct <planta> [posição] -> cria uma OBRA: o construtor da vila faz bloco a bloco (H4.2)
//   /village upgrade [posição]           -> MELHORA o prédio pronto que está na posição (H4.4)
//   /village autobuild true|false        -> liga/desliga a vila escolher obras sozinha (H4.5)
//   /village plan                        -> a vila escolhe a próxima obra AGORA (sem esperar 30 s)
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
                // /village autobuild true|false: na vila onde você está.
                .then(Commands.literal("autobuild")
                        .then(Commands.argument("enabled", BoolArgumentType.bool())
                                .executes(context -> autoBuild(context.getSource(), BoolArgumentType.getBool(context, "enabled")))))
                // /village give material <quantidade>: dá (ou tira, com número negativo) material de construção
                // para a vila onde você está. Para testar, até a vila ter como produzir material.
                .then(Commands.literal("give")
                        .then(Commands.literal("material")
                                .then(Commands.argument("amount", IntegerArgumentType.integer())
                                        .executes(context -> material(context.getSource(),
                                                IntegerArgumentType.getInteger(context, "amount"))))))
                // /village instantbuild true|false: toda obra fica pronta na hora em que começa (todas as vilas).
                .then(Commands.literal("instantbuild")
                        .then(Commands.argument("enabled", BoolArgumentType.bool())
                                .executes(context -> instantBuild(context.getSource(),
                                        BoolArgumentType.getBool(context, "enabled")))))
                // /village plan: a vila onde você está escolhe a próxima obra agora.
                .then(Commands.literal("plan")
                        .executes(context -> plan(context.getSource())))
                // /village upgrade [posição]: melhora o prédio onde você está (ou o da posição).
                .then(Commands.literal("upgrade")
                        .executes(context -> upgrade(context.getSource(), BlockPos.containing(context.getSource().getPosition())))
                        .then(Commands.argument("pos", BlockPosArgument.blockPos())
                                .executes(context -> upgrade(context.getSource(),
                                        BlockPosArgument.getLoadedBlockPos(context, "pos")))))
                .then(Commands.literal("build")
                        .then(Commands.argument("blueprint", IdentifierArgument.id())
                                .suggests(BLUEPRINT_SUGGESTIONS)
                                // Sem posição: constrói onde o jogador está.
                                .executes(context -> build(context.getSource(),
                                        IdentifierArgument.getId(context, "blueprint"),
                                        BlockPos.containing(context.getSource().getPosition())))
                                // Com posição: "/village build oldworld:e_house_simple_1 ~ ~ ~5"
                                .then(Commands.argument("pos", BlockPosArgument.blockPos())
                                        .executes(context -> build(context.getSource(),
                                                IdentifierArgument.getId(context, "blueprint"),
                                                BlockPosArgument.getLoadedBlockPos(context, "pos")))))));
    }

    private static int list(CommandSourceStack source) {
        if (BlueprintLibrary.all().isEmpty()) {
            source.sendFailure(Component.translatable("command.oldworld.blueprints.empty"));
            return 0;
        }
        source.sendSuccess(() -> Component.translatable("command.oldworld.blueprints.header", BlueprintLibrary.all().size()), false);
        for (Blueprint blueprint : BlueprintLibrary.all()) {
            source.sendSuccess(() -> Component.translatable("command.oldworld.blueprints.entry",
                    Component.translatable(blueprint.nameKey()), blueprint.id(), blueprint.level(), costText(blueprint.cost()),
                    frontText(source, blueprint)), false);
            // H6.1: o nome segue o padrão (cultura)_(função)_(nome) e combina com a categoria?
            Component warning = namingWarning(blueprint);
            if (warning != null) {
                source.sendSuccess(() -> warning, false);
            }
        }
        return BlueprintLibrary.all().size();
    }

    // O aviso (em vermelho) quando o nome da planta não combina com a categoria, ou null se está tudo certo.
    private static Component namingWarning(Blueprint blueprint) {
        String problem = blueprint.namingProblem();
        if (problem == null) {
            return null;
        }
        if (problem.equals("bad_name")) {
            return Component.translatable("command.oldworld.blueprints.bad_name", blueprint.id())
                    .withStyle(ChatFormatting.RED);
        }
        // "mismatch": mostra a categoria que o nome indica e a do JSON, já traduzidas ("Casa", "Local de trabalho").
        return Component.translatable("command.oldworld.blueprints.mismatch", blueprint.id(),
                Component.translatable("building_category.oldworld." + blueprint.nameCategory().orElseThrow().id()),
                Component.translatable("building_category.oldworld." + blueprint.category().id()))
                .withStyle(ChatFormatting.RED);
    }

    // "frente: x y z" (posição do Marcador de Frente, relativa ao canto da planta) ou "sem frente".
    private static Component frontText(CommandSourceStack source, Blueprint blueprint) {
        BlockPos entrance = ConstructionPlans.get(source.getServer(), blueprint.id())
                .map(ConstructionPlans.Plan::entrance).orElse(null);
        if (entrance == null) {
            return Component.translatable("command.oldworld.blueprints.no_front");
        }
        return Component.translatable("command.oldworld.blueprints.front", entrance.getX(), entrance.getY(), entrance.getZ());
    }

    private static int build(CommandSourceStack source, Identifier blueprintId, BlockPos feet) {
        Optional<Blueprint> blueprint = BlueprintLibrary.get(blueprintId.toString());
        if (blueprint.isEmpty()) {
            source.sendFailure(Component.translatable("command.oldworld.build.unknown_blueprint", blueprintId.toString()));
            return 0;
        }
        ServerLevel level = source.getLevel();
        // Carrega o .nbt da planta (data/<namespace>/structure/<nome>.nbt).
        Optional<StructureTemplate> template = level.getServer().getStructureTemplateManager()
                .get(Identifier.parse(blueprint.get().structure()));
        if (template.isEmpty()) {
            source.sendFailure(Component.translatable("command.oldworld.build.missing_structure", blueprint.get().structure()));
            return 0;
        }

        // Coloca tudo de uma vez. "feet" é onde o jogador está (os pés); o canto do prédio (menor x, y, z)
        // fica "yOffset" blocos acima/abaixo disso (-1 = o piso da planta entra no lugar do chão).
        BlockPos pos = feet.offset(0, blueprint.get().yOffset(), 0);
        // UPDATE_CLIENTS: avisa os jogadores dos blocos novos (sem isso, eles não apareciam na tela).
        // placeInWorld devolve false quando não colocou nada (estrutura vazia, por exemplo).
        // O Marcador de Frente é só para desenhar plantas: o BlockIgnoreProcessor pula ele (fica o que já
        // estava no mundo naquele lugar), igual a obra, que também nunca coloca o marcador.
        StructurePlaceSettings settings = new StructurePlaceSettings()
                .addProcessor(new BlockIgnoreProcessor(List.of(ModBlocks.FRONT_MARKER)));
        // O placeInWorld também coloca o AR da planta, o que cavaria o chão em volta do prédio. Por isso
        // guardamos antes o terreno que a obra manteria (Plan.keepTerrain) e devolvemos depois.
        Map<BlockPos, BlockState> terrain = new HashMap<>();
        ConstructionPlans.get(level.getServer(), blueprint.get().id()).ifPresent(plan -> {
            for (BlockPos relative : plan.keepTerrain()) {
                terrain.put(pos.offset(relative), level.getBlockState(pos.offset(relative)));
            }
        });
        boolean placed = template.get().placeInWorld(level, pos, pos, settings, level.getRandom(), Block.UPDATE_CLIENTS);
        if (!placed) {
            source.sendFailure(Component.translatable("command.oldworld.build.failed", blueprint.get().structure()));
            return 0;
        }
        terrain.forEach((at, state) -> level.setBlock(at, state, Block.UPDATE_CLIENTS));

        var size = template.get().getSize();
        source.sendSuccess(() -> Component.translatable("command.oldworld.build.done",
                Component.translatable(blueprint.get().nameKey()), pos.getX(), pos.getY(), pos.getZ(),
                size.getX(), size.getY(), size.getZ()), false);

        // Dentro de uma vila, o prédio colocado passa a ser dela (assim dá para testar o /village upgrade
        // sem esperar o construtor levantar o nível 1).
        VillageSavedData villages = VillageSavedData.get(source.getServer());
        villages.findContaining(level.dimension().identifier().toString(), pos.getX(), pos.getZ()).ifPresent(village -> {
            villages.addBuilding(village, new Building(blueprint.get().id(), new BlockCoord(pos.getX(), pos.getY(), pos.getZ())));
            source.sendSuccess(() -> Component.translatable("command.oldworld.build.registered", village.name()), false);
        });
        return 1;
    }

    // Cria uma obra na vila que contém a posição. Quem constrói é o workforce da vila (SiteBuilder).
    private static int construct(CommandSourceStack source, Identifier blueprintId, BlockPos pos) {
        Optional<Blueprint> blueprint = BlueprintLibrary.get(blueprintId.toString());
        if (blueprint.isEmpty()) {
            source.sendFailure(Component.translatable("command.oldworld.build.unknown_blueprint", blueprintId.toString()));
            return 0;
        }
        if (!ConstructionPlans.exists(source.getServer(), blueprint.get())) {
            source.sendFailure(Component.translatable("command.oldworld.build.missing_structure", blueprint.get().structure()));
            return 0;
        }
        VillageSavedData villages = VillageSavedData.get(source.getServer());
        String dimension = source.getLevel().dimension().identifier().toString();
        Optional<Village> village = villages.findContaining(dimension, pos.getX(), pos.getZ());
        if (village.isEmpty()) {
            source.sendFailure(Component.translatable("command.oldworld.construct.not_in_village"));
            return 0;
        }
        // O canto do prédio fica "yOffset" blocos acima/abaixo dos pés (veja o build).
        BlockPos origin = pos.offset(0, blueprint.get().yOffset(), 0);
        villages.startConstruction(village.get(), blueprint.get().id(), new BlockCoord(origin.getX(), origin.getY(), origin.getZ()));
        source.sendSuccess(() -> Component.translatable("command.oldworld.construct.started",
                village.get().name(), Component.translatable(blueprint.get().nameKey()),
                origin.getX(), origin.getY(), origin.getZ()), false);
        return 1;
    }

    // Melhoria (H4.4): acha o prédio pronto da vila que contém a posição e cria a obra do PRÓXIMO
    // nível no lugar dele. Não derruba nada: o construtor pula os blocos que já estão certos
    // (veja ConstructionPlans.nextAction) e só troca o que é diferente na planta nova.
    private static int upgrade(CommandSourceStack source, BlockPos pos) {
        VillageSavedData villages = VillageSavedData.get(source.getServer());
        String dimension = source.getLevel().dimension().identifier().toString();
        Optional<Village> village = villages.findContaining(dimension, pos.getX(), pos.getZ());
        if (village.isEmpty()) {
            source.sendFailure(Component.translatable("command.oldworld.construct.not_in_village"));
            return 0;
        }
        Optional<Building> building = village.get().buildings().stream()
                .filter(b -> isInside(source, b, pos))
                .findFirst();
        if (building.isEmpty()) {
            source.sendFailure(Component.translatable("command.oldworld.upgrade.no_building"));
            return 0;
        }
        Optional<Blueprint> current = BlueprintLibrary.get(building.get().blueprintId());
        if (current.isEmpty()) {
            source.sendFailure(Component.translatable("command.oldworld.build.unknown_blueprint", building.get().blueprintId()));
            return 0;
        }
        Blueprint.Upgrade upgrade = current.get().upgrade();
        if (upgrade == null) {
            source.sendFailure(Component.translatable("command.oldworld.upgrade.max_level",
                    Component.translatable(current.get().nameKey())));
            return 0;
        }
        Optional<Blueprint> next = BlueprintLibrary.get(upgrade.blueprintId());
        if (next.isEmpty()) {
            source.sendFailure(Component.translatable("command.oldworld.build.unknown_blueprint", upgrade.blueprintId()));
            return 0;
        }
        if (!ConstructionPlans.exists(source.getServer(), next.get())) {
            source.sendFailure(Component.translatable("command.oldworld.build.missing_structure", next.get().structure()));
            return 0;
        }
        // O canto do próximo nível, com o deslocamento girado junto com o prédio (ruas).
        BlockCoord origin = ConstructionPlans.upgradeOrigin(source.getServer(), building.get().blueprintId(),
                building.get().origin(), building.get().rotation()).orElse(upgrade.originFrom(building.get().origin()));
        boolean alreadyQueued = village.get().sites().stream()
                .anyMatch(site -> site.blueprintId().equals(next.get().id()) && site.origin().equals(origin));
        if (alreadyQueued) {
            source.sendFailure(Component.translatable("command.oldworld.upgrade.already_queued",
                    Component.translatable(current.get().nameKey())));
            return 0;
        }
        villages.startConstruction(village.get(), next.get().id(), origin, "", building.get().rotation(),
                building.get().origin());
        source.sendSuccess(() -> Component.translatable("command.oldworld.upgrade.started", village.get().name(),
                Component.translatable(current.get().nameKey()), Component.translatable(next.get().nameKey())), false);
        return 1;
    }

    // A vila onde está quem digitou o comando (ou vazio, com o aviso no chat).
    private static Optional<Village> villageHere(CommandSourceStack source) {
        BlockPos pos = BlockPos.containing(source.getPosition());
        Optional<Village> village = VillageSavedData.get(source.getServer())
                .findContaining(source.getLevel().dimension().identifier().toString(), pos.getX(), pos.getZ());
        if (village.isEmpty()) {
            source.sendFailure(Component.translatable("command.oldworld.construct.not_in_village"));
        }
        return village;
    }

    private static int autoBuild(CommandSourceStack source, boolean enabled) {
        Optional<Village> village = villageHere(source);
        if (village.isEmpty()) {
            return 0;
        }
        VillageSavedData.get(source.getServer()).setAutoBuild(village.get(), enabled);
        source.sendSuccess(() -> Component.translatable(enabled
                ? "command.oldworld.autobuild.on" : "command.oldworld.autobuild.off", village.get().name()), false);
        return 1;
    }

    private static int material(CommandSourceStack source, int amount) {
        Optional<Village> village = villageHere(source);
        if (village.isEmpty()) {
            return 0;
        }
        VillageSavedData.get(source.getServer()).addMaterial(village.get(), amount);
        int total = village.get().material(); // antes de alguma obra da fila pagar
        source.sendSuccess(() -> Component.translatable("command.oldworld.material",
                village.get().name(), total), false);
        VillageWork.schedule(source.getServer(), village.get()); // obra esperando material já começa
        return 1;
    }

    private static int instantBuild(CommandSourceStack source, boolean enabled) {
        ModSettings.setInstantBuild(source.getServer(), enabled); // o mesmo da tela de configurações
        source.sendSuccess(() -> Component.translatable(enabled
                ? "command.oldworld.instantbuild.on" : "command.oldworld.instantbuild.off"), true);
        return 1;
    }

    // Roda o planejamento da vila agora. Se começou uma obra, o aviso vai para todos no chat;
    // senão, diz por quê.
    private static int plan(CommandSourceStack source) {
        Optional<Village> village = villageHere(source);
        if (village.isEmpty()) {
            return 0;
        }
        VillagePlanner.Result result = VillagePlanner.plan(source.getServer(), village.get());
        if (result == VillagePlanner.Result.STARTED) {
            return 1;
        }
        source.sendFailure(Component.translatable("command.oldworld.plan." + result.name().toLowerCase(java.util.Locale.ROOT)));
        return 0;
    }

    // A posição está dentro da área (x e z) do prédio? A altura não importa, assim funciona
    // tanto em pé dentro da casa quanto em cima do telhado.
    private static boolean isInside(CommandSourceStack source, Building building, BlockPos pos) {
        return ConstructionPlans.get(source.getServer(), building.blueprintId(), building.rotation()).map(plan -> {
            BlockCoord o = building.origin();
            return pos.getX() >= o.x() && pos.getX() < o.x() + plan.size().getX()
                    && pos.getZ() >= o.z() && pos.getZ() < o.z() + plan.size().getZ();
        }).orElse(false);
    }

    // "120 Madeira, 49 Pedra" (com os nomes traduzidos). Sem custo: "grátis".
    private static Component costText(Map<ResourceType, Integer> cost) {
        if (cost.isEmpty()) {
            return Component.translatable("command.oldworld.blueprints.free");
        }
        MutableComponent text = Component.empty();
        boolean first = true;
        for (Map.Entry<ResourceType, Integer> entry : cost.entrySet()) {
            if (!first) {
                text.append(", ");
            }
            text.append(entry.getValue() + " ").append(Component.translatable("resource.oldworld." + entry.getKey().id()));
            first = false;
        }
        return text;
    }
}
