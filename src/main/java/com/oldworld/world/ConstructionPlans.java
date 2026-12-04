package com.oldworld.world;

import net.minecraft.world.level.block.Rotation;

import com.oldworld.core.construction.Blueprint;
import com.oldworld.core.construction.BlueprintLibrary;
import com.oldworld.core.construction.ConstructionSite;
import com.oldworld.core.village.BlockCoord;
import com.oldworld.registry.ModBlocks;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

// Transforma uma planta (.nbt) numa LISTA DE PASSOS de obra, sempre na mesma ordem:
//
//   1) LIMPAR: cada posição da área do prédio (e um pouco acima, para pegar árvores),
//      de CIMA para BAIXO. Remove o que estiver no caminho (terra, grama, troncos, folhas...).
//   2) CONSTRUIR: cada bloco da planta, de BAIXO para CIMA (piso, paredes, telhado).
//
// A obra só guarda "em que passo estou" (ConstructionSite.progress). Como a lista é sempre igual,
// isso basta para continuar de onde parou depois de sair e voltar ao mundo.
public final class ConstructionPlans {
    private ConstructionPlans() {
    }

    // Quantos blocos ACIMA do prédio também são limpos (copas de árvores, por exemplo).
    private static final int CLEAR_EXTRA_HEIGHT = 3;

    // Um passo: colocar "state" na posição "relative" (relativa ao canto do prédio).
    // Na fase de limpar, o state é AR.
    public record Step(BlockPos relative, BlockState state) {
    }

    // O plano de uma planta: o tamanho, a ordem de limpeza e a ordem de construção.
    // "target" = o bloco que a planta quer em cada posição (para não "limpar" o que já está certo).
    // "bedHeads" = as cabeceiras das camas (posição relativa ao canto). Hoje só informativo (beds());
    // o que a casa dá para a vila é o "workforce" da planta.
    // "keepTerrain" = posições na altura do CHÃO onde a planta tem ar: a obra não mexe nelas e o terreno
    // do mapa continua ali (o prédio "se encaixa" no chão, em vez de cavar uma vala em volta). Veja build().
    // "entrance" = onde estava o Marcador de Frente na planta (relativa ao canto), ou null se a planta
    // não tem. É o lugar em pé na frente da porta; a rua vai ligar ali (no bloco de baixo).
    // "blockData" = os DADOS EXTRAS de blocos especiais (relativo ao canto): desenhos dos banners, texto das
    // placas, cacos dos vasos... O tipo do bloco (BlockState) não guarda isso; fica num "block entity".
    public record Plan(Vec3i size, List<BlockPos> clearOrder, List<Step> buildOrder, Map<BlockPos, BlockState> target,
                       List<BlockPos> bedHeads, Set<BlockPos> keepTerrain, @Nullable BlockPos entrance,
                       Map<BlockPos, CompoundTag> blockData) {
        // Quantas camas o prédio tem.
        public int beds() {
            return bedHeads.size();
        }

        public int totalSteps() {
            return clearOrder.size() + buildOrder.size();
        }
    }

    // A próxima coisa que o construtor precisa fazer.
    public record Action(BlockPos pos, BlockState state, boolean clearing) {
    }

    // Os planos ficam guardados depois de calculados (ler o .nbt toda hora seria desperdício).
    private static final Map<String, Plan> CACHE = new HashMap<>();

    public static void initialize() {
        // Ao recarregar os data packs (/reload) ou fechar o mundo, esquece os planos guardados,
        // para pegar plantas novas ou alteradas.
        ServerLifecycleEvents.END_DATA_PACK_RELOAD.register((server, resourceManager, success) -> CACHE.clear());
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> CACHE.clear());
    }

    public static Optional<Plan> get(MinecraftServer server, String blueprintId) {
        Plan cached = CACHE.get(blueprintId);
        if (cached != null) {
            return Optional.of(cached);
        }
        Optional<Plan> plan = BlueprintLibrary.get(blueprintId)
                .flatMap(blueprint -> server.getStructureTemplateManager().get(Identifier.parse(blueprint.structure()))
                        .map(template -> build(template, blueprint.yOffset())));
        plan.ifPresent(p -> CACHE.put(blueprintId, p));
        return plan;
    }

    // ---- GIRO (ruas) ----
    // O prédio pode ser construído GIRADO em quartos de volta (sentido horário, visto de cima), para a frente
    // ficar virada para a rua. O plano girado é o mesmo plano com cada posição girada DENTRO da caixa (o
    // canto continua sendo o menor x/z) e cada bloco girado (BlockState.rotate: portas, escadas, camas...).

    // O plano da planta com o giro "rotation" (0 a 3). Giro 0 = o plano normal.
    public static Optional<Plan> get(MinecraftServer server, String blueprintId, int rotation) {
        int r = Math.floorMod(rotation, 4);
        if (r == 0) {
            return get(server, blueprintId);
        }
        String key = blueprintId + "#" + r;
        Plan cached = CACHE.get(key);
        if (cached != null) {
            return Optional.of(cached);
        }
        Optional<Plan> plan = get(server, blueprintId).map(base -> rotate(base, r));
        plan.ifPresent(p -> CACHE.put(key, p));
        return plan;
    }

    // Gira uma posição (relativa ao canto) dentro de uma caixa sx x sz. Vale também para posições fora
    // da caixa (a conta é a mesma: girar e deslocar), o que é usado para o canto das melhorias.
    public static BlockPos rotatePos(BlockPos p, int sx, int sz, int rotation) {
        return switch (Math.floorMod(rotation, 4)) {
            case 1 -> new BlockPos(sz - 1 - p.getZ(), p.getY(), p.getX());
            case 2 -> new BlockPos(sx - 1 - p.getX(), p.getY(), sz - 1 - p.getZ());
            case 3 -> new BlockPos(p.getZ(), p.getY(), sx - 1 - p.getX());
            default -> p;
        };
    }

    // O giro do Minecraft que corresponde a "rotation" quartos de volta no sentido horário.
    public static Rotation minecraftRotation(int rotation) {
        return switch (Math.floorMod(rotation, 4)) {
            case 1 -> Rotation.CLOCKWISE_90;
            case 2 -> Rotation.CLOCKWISE_180;
            case 3 -> Rotation.COUNTERCLOCKWISE_90;
            default -> Rotation.NONE;
        };
    }

    private static Plan rotate(Plan base, int r) {
        int sx = base.size().getX();
        int sz = base.size().getZ();
        Rotation rotation = minecraftRotation(r);
        Vec3i size = r % 2 == 1 ? new Vec3i(sz, base.size().getY(), sx) : base.size();
        List<BlockPos> clearOrder = base.clearOrder().stream().map(p -> rotatePos(p, sx, sz, r)).toList();
        List<Step> buildOrder = base.buildOrder().stream()
                .map(step -> new Step(rotatePos(step.relative(), sx, sz, r), step.state().rotate(rotation)))
                .sorted(Comparator.comparingInt((Step s) -> s.relative().getY())
                        .thenComparingInt(s -> s.relative().getZ())
                        .thenComparingInt(s -> s.relative().getX()))
                .toList();
        Map<BlockPos, BlockState> target = new HashMap<>();
        base.target().forEach((p, state) -> target.put(rotatePos(p, sx, sz, r), state.rotate(rotation)));
        List<BlockPos> bedHeads = base.bedHeads().stream().map(p -> rotatePos(p, sx, sz, r)).toList();
        Set<BlockPos> keepTerrain = new HashSet<>();
        base.keepTerrain().forEach(p -> keepTerrain.add(rotatePos(p, sx, sz, r)));
        BlockPos entrance = base.entrance() == null ? null : rotatePos(base.entrance(), sx, sz, r);
        Map<BlockPos, CompoundTag> blockData = new HashMap<>();
        base.blockData().forEach((p, tag) -> blockData.put(rotatePos(p, sx, sz, r), tag));
        return new Plan(size, clearOrder, buildOrder, Map.copyOf(target), bedHeads, Set.copyOf(keepTerrain), entrance,
                Map.copyOf(blockData));
    }

    // Lado da caixa onde fica a FRENTE (o Marcador de Frente) da planta com este plano: 0 = norte (z menor),
    // 1 = leste (x maior), 2 = sul (z maior), 3 = oeste (x menor). Planta sem marcador: norte.
    public static int frontSide(Plan plan) {
        BlockPos e = plan.entrance();
        if (e == null) {
            return 0;
        }
        int sx = plan.size().getX();
        int sz = plan.size().getZ();
        // O lado mais perto do marcador (ele fica na beirada).
        int[] distances = {e.getZ(), sx - 1 - e.getX(), sz - 1 - e.getZ(), e.getX()};
        int best = 0;
        for (int side = 1; side < 4; side++) {
            if (distances[side] < distances[best]) {
                best = side;
            }
        }
        return best;
    }

    // Onde fica o canto da MELHORIA de um prédio com canto "origin" e giro "rotation": o deslocamento da
    // planta ("upgrade.offset", desenhado sem giro) girado junto com o prédio. Vazio se não tem melhoria.
    public static Optional<BlockCoord> upgradeOrigin(MinecraftServer server, String blueprintId, BlockCoord origin,
                                                     int rotation) {
        return upgradeDelta(server, blueprintId, rotation)
                .map(d -> new BlockCoord(origin.x() + d.getX(), origin.y() + d.getY(), origin.z() + d.getZ()));
    }

    // O deslocamento (já girado) do canto do próximo nível em relação ao canto deste.
    // Girar e deslocar: a posição p do nível 2 fica em f1(offset + p) = f1(offset) - f2(0) + f2(p), onde f1 e
    // f2 giram dentro das caixas do nível 1 e do nível 2. Então o canto novo = f1(offset) - f2(0).
    public static Optional<BlockPos> upgradeDelta(MinecraftServer server, String blueprintId, int rotation) {
        Blueprint.Upgrade upgrade = BlueprintLibrary.get(blueprintId).map(Blueprint::upgrade).orElse(null);
        if (upgrade == null) {
            return Optional.empty();
        }
        Optional<Plan> from = get(server, blueprintId);
        Optional<Plan> to = get(server, upgrade.blueprintId());
        if (from.isEmpty() || to.isEmpty()) {
            return Optional.empty();
        }
        BlockPos offset = new BlockPos(upgrade.offset().x(), upgrade.offset().y(), upgrade.offset().z());
        BlockPos a = rotatePos(offset, from.get().size().getX(), from.get().size().getZ(), rotation);
        BlockPos b = rotatePos(BlockPos.ZERO, to.get().size().getX(), to.get().size().getZ(), rotation);
        return Optional.of(a.subtract(b));
    }

    // Monta o plano a partir da estrutura. Usamos o save() da estrutura (que devolve o mesmo
    // formato do arquivo .nbt) porque a lista interna de blocos não é pública.
    // "yOffset" = o da planta (JSON): diz qual camada da planta fica na altura do chão do mapa.
    private static Plan build(StructureTemplate template, int yOffset) {
        CompoundTag tag = template.save(new CompoundTag());

        // Paleta: a lista de "tipos de bloco" da planta. Cada bloco aponta para um número dela.
        // (Estruturas com várias paletas, como naufrágios, usam "palettes"; pegamos a primeira.)
        ListTag paletteTag = tag.getListOrEmpty("palette");
        if (paletteTag.size() == 0 && tag.getListOrEmpty("palettes").size() > 0) {
            paletteTag = tag.getListOrEmpty("palettes").getListOrEmpty(0);
        }
        List<BlockState> palette = new ArrayList<>();
        for (int i = 0; i < paletteTag.size(); i++) {
            palette.add(NbtUtils.readBlockState(BuiltInRegistries.BLOCK, paletteTag.getCompoundOrEmpty(i)));
        }

        Map<BlockPos, BlockState> target = new HashMap<>();
        Map<BlockPos, CompoundTag> blockData = new HashMap<>();
        BlockPos entrance = null;
        ListTag blocksTag = tag.getListOrEmpty("blocks");
        for (int i = 0; i < blocksTag.size(); i++) {
            CompoundTag block = blocksTag.getCompoundOrEmpty(i);
            ListTag pos = block.getListOrEmpty("pos");
            int stateIndex = block.getIntOr("state", 0);
            if (stateIndex >= 0 && stateIndex < palette.size()) {
                BlockPos relative = new BlockPos(pos.getIntOr(0, 0), pos.getIntOr(1, 0), pos.getIntOr(2, 0));
                BlockState state = palette.get(stateIndex);
                if (state.is(ModBlocks.FRONT_MARKER)) {
                    // O Marcador de Frente não é construído: anota a posição e, para a obra, ali é AR.
                    // (Se a planta tiver mais de um, vale o primeiro.)
                    if (entrance == null) {
                        entrance = relative;
                    }
                    state = Blocks.AIR.defaultBlockState();
                }
                target.put(relative, state);
                // Os dados extras do bloco (o "nbt" dele na planta), se tiver: banner, placa, vaso...
                block.getCompound("nbt").ifPresent(nbt -> blockData.put(relative, nbt));
            }
        }

        Vec3i size = template.getSize();

        // TERRENO QUE FICA: as plantas só têm os blocos necessários; o resto é ar. Sem isto, o ar da
        // camada do chão virava "cavar": o construtor abria uma vala em volta do prédio.
        // Regra, para cada coluna (x, z) da planta: o ar ABAIXO do bloco construído mais baixo dela, e até a
        // altura do chão, fica com o que já está no mapa. Coluna sem nenhum bloco = só a camada do chão.
        // "groundY" = camada da planta que fica no lugar do bloco de chão (yOffset -1 -> camada 0;
        // yOffset 0 -> -1, ou seja, nenhuma: o prédio fica todo em cima do chão e nada é mantido).
        int groundY = -yOffset - 1;
        Map<Long, Integer> lowestBuilt = new HashMap<>(); // coluna (x, z) -> y do bloco mais baixo
        for (Map.Entry<BlockPos, BlockState> entry : target.entrySet()) {
            if (!entry.getValue().isAir()) {
                BlockPos p = entry.getKey();
                lowestBuilt.merge(columnKey(p.getX(), p.getZ()), p.getY(), Math::min);
            }
        }
        Set<BlockPos> keepTerrain = new HashSet<>();
        for (int z = 0; z < size.getZ(); z++) {
            for (int x = 0; x < size.getX(); x++) {
                int lowest = lowestBuilt.getOrDefault(columnKey(x, z), Integer.MAX_VALUE);
                for (int y = 0; y <= groundY && y < lowest && y < size.getY(); y++) {
                    BlockPos p = new BlockPos(x, y, z);
                    keepTerrain.add(p);
                    target.remove(p); // não é "ar que a planta quer": é "tanto faz, deixa o do mapa"
                }
            }
        }

        // 1) Limpeza: de cima para baixo, toda a caixa do prédio (+ um pouco acima), menos o terreno que fica.
        List<BlockPos> clearOrder = new ArrayList<>();
        for (int y = size.getY() - 1 + CLEAR_EXTRA_HEIGHT; y >= 0; y--) {
            for (int z = 0; z < size.getZ(); z++) {
                for (int x = 0; x < size.getX(); x++) {
                    BlockPos p = new BlockPos(x, y, z);
                    if (!keepTerrain.contains(p)) {
                        clearOrder.add(p);
                    }
                }
            }
        }

        // 2) Construção: só os blocos que não são ar, de baixo para cima (y, depois z, depois x).
        List<Step> buildOrder = target.entrySet().stream()
                .filter(entry -> !entry.getValue().isAir())
                .map(entry -> new Step(entry.getKey(), entry.getValue()))
                .sorted(Comparator.comparingInt((Step s) -> s.relative().getY())
                        .thenComparingInt(s -> s.relative().getZ())
                        .thenComparingInt(s -> s.relative().getX()))
                .toList();

        List<BlockPos> bedHeads = target.entrySet().stream()
                .filter(entry -> entry.getValue().hasProperty(BlockStateProperties.BED_PART)
                        && entry.getValue().getValue(BlockStateProperties.BED_PART) == BedPart.HEAD)
                .map(Map.Entry::getKey)
                .sorted(Comparator.comparingInt((BlockPos p) -> p.getY()).thenComparingInt(p -> p.getZ())
                        .thenComparingInt(p -> p.getX()))
                .toList();
        return new Plan(size, clearOrder, buildOrder, Map.copyOf(target), bedHeads, Set.copyOf(keepTerrain), entrance,
                Map.copyOf(blockData));
    }

    // COLOCA um grupo de blocos da obra (placementGroup) sem avisar os vizinhos (QuietBlocks) e, em cada um,
    // os dados extras da planta (desenhos do banner, texto da placa...). Sem isso o banner saía liso.
    public static void place(ServerLevel level, ConstructionSite site, Plan plan, Map<BlockPos, BlockState> group) {
        BlockCoord o = site.origin();
        BlockPos origin = new BlockPos(o.x(), o.y(), o.z());
        group.forEach((pos, state) -> {
            QuietBlocks.set(level, pos, state);
            CompoundTag data = plan.blockData().get(pos.subtract(origin));
            BlockEntity blockEntity = data == null ? null : level.getBlockEntity(pos);
            if (blockEntity != null) {
                // Mesmo jeito que o jogo usa ao colocar uma estrutura: o block entity lê os dados salvos.
                blockEntity.loadWithComponents(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), data));
                blockEntity.setChanged();
                level.sendBlockUpdated(pos, state, state, Block.UPDATE_CLIENTS); // os jogadores veem o desenho
            }
        });
    }

    // Junta x e z num número só, para usar como chave de coluna.
    private static long columnKey(int x, int z) {
        return ((long) x << 32) | (z & 0xFFFFFFFFL);
    }

    // Descobre o próximo passo que AINDA PRECISA ser feito, pulando os que já estão prontos
    // (bloco já certo, ou nada para limpar). Atualiza o progresso da obra enquanto pula.
    // Devolve null quando a obra terminou.
    @Nullable
    public static Action nextAction(ServerLevel level, VillageSavedData villages, ConstructionSite site, Plan plan) {
        BlockCoord o = site.origin();
        BlockPos origin = new BlockPos(o.x(), o.y(), o.z());
        int progress = site.progress();
        Action action = null;

        while (progress < plan.totalSteps()) {
            if (progress < plan.clearOrder().size()) {
                BlockPos relative = plan.clearOrder().get(progress);
                BlockPos pos = origin.offset(relative);
                BlockState current = level.getBlockState(pos);
                BlockState wanted = plan.target().getOrDefault(relative, Blocks.AIR.defaultBlockState());
                // Nada a limpar se já é ar, ou se já é exatamente o bloco que a planta quer.
                if (!current.isAir() && !current.equals(wanted)) {
                    action = new Action(pos, Blocks.AIR.defaultBlockState(), true);
                    break;
                }
            } else {
                Step step = plan.buildOrder().get(progress - plan.clearOrder().size());
                BlockPos pos = origin.offset(step.relative());
                if (!level.getBlockState(pos).equals(step.state())) {
                    action = new Action(pos, step.state(), false);
                    break;
                }
            }
            progress++; // este passo já está pronto: vai para o próximo
        }

        villages.setProgress(site, progress);
        return action;
    }

    // ESPIA as próximas "limit" posições onde ainda há trabalho (limpar ou colocar), na ordem da obra,
    // SEM mudar o progresso. O construtor usa para escolher um lugar de onde alcance VÁRIOS blocos
    // seguidos, em vez de andar de novo a cada bloco.
    public static List<BlockPos> upcomingPositions(ServerLevel level, ConstructionSite site, Plan plan, int limit) {
        BlockCoord o = site.origin();
        BlockPos origin = new BlockPos(o.x(), o.y(), o.z());
        List<BlockPos> positions = new ArrayList<>();
        for (int i = site.progress(); i < plan.totalSteps() && positions.size() < limit; i++) {
            if (i < plan.clearOrder().size()) {
                BlockPos relative = plan.clearOrder().get(i);
                BlockPos pos = origin.offset(relative);
                BlockState current = level.getBlockState(pos);
                if (!current.isAir() && !current.equals(plan.target().getOrDefault(relative, Blocks.AIR.defaultBlockState()))) {
                    positions.add(pos);
                }
            } else {
                Step step = plan.buildOrder().get(i - plan.clearOrder().size());
                BlockPos pos = origin.offset(step.relative());
                if (!level.getBlockState(pos).equals(step.state())) {
                    positions.add(pos);
                }
            }
        }
        return positions;
    }

    // O que colocar AGORA para a ação de construir "action". Normalmente é só o bloco da ação.
    // Blocos de DUAS PARTES (porta, cama, flor alta) vão com as duas metades juntas, na mesma hora:
    // antes, a cabeceira da cama (que não gasta item) vinha antes do pé na ordem da obra e era
    // colocada sozinha; se faltava cama no baú, ficava meia cama. A ordem devolvida é: metade
    // principal (de baixo / pé) primeiro, depois a outra.
    public static Map<BlockPos, BlockState> placementGroup(ServerLevel level, ConstructionSite site, Plan plan, Action action) {
        Map<BlockPos, BlockState> group = new LinkedHashMap<>();
        BlockPos offset = BuildMaterials.partnerOffset(action.state());
        if (offset != null) {
            BlockCoord o = site.origin();
            BlockPos partnerPos = action.pos().offset(offset);
            BlockState partner = plan.target().get(partnerPos.subtract(new BlockPos(o.x(), o.y(), o.z())));
            // Só junta se a planta tiver mesmo a outra metade ali e ela ainda não estiver pronta.
            if (partner != null && partner.is(action.state().getBlock()) && !level.getBlockState(partnerPos).equals(partner)) {
                if (BuildMaterials.isPrimaryHalf(action.state())) {
                    group.put(action.pos(), action.state());
                    group.put(partnerPos, partner);
                } else {
                    group.put(partnerPos, partner);
                    group.put(action.pos(), action.state());
                }
                return group;
            }
        }
        group.put(action.pos(), action.state());
        return group;
    }

    // A "LISTA DE COMPRAS" do construtor: os itens dos próximos blocos que ainda faltam colocar,
    // na ordem da obra, até somar "limit" itens. Ex.: {pedregulho: 49, tábua: 15}.
    public static Map<Item, Integer> upcomingNeeds(ServerLevel level, ConstructionSite site, Plan plan, int limit) {
        BlockCoord o = site.origin();
        BlockPos origin = new BlockPos(o.x(), o.y(), o.z());
        Map<Item, Integer> needs = new LinkedHashMap<>();
        int total = 0;
        int start = Math.max(0, site.progress() - plan.clearOrder().size());
        for (int i = start; i < plan.buildOrder().size() && total < limit; i++) {
            Step step = plan.buildOrder().get(i);
            if (level.getBlockState(origin.offset(step.relative())).equals(step.state())) {
                continue; // já está pronto
            }
            Optional<Item> item = BuildMaterials.requiredItem(step.state());
            if (item.isPresent()) {
                needs.merge(item.get(), 1, Integer::sum);
                total++;
            }
        }
        return needs;
    }

    // TODOS os itens que a planta gasta, sem olhar o mundo (como se nada estivesse pronto).
    // Usado no "kit inicial" do baú da vila, na fundação.
    public static Map<Item, Integer> totalNeeds(Plan plan) {
        Map<Item, Integer> needs = new LinkedHashMap<>();
        for (Step step : plan.buildOrder()) {
            BuildMaterials.requiredItem(step.state()).ifPresent(item -> needs.merge(item, 1, Integer::sum));
        }
        return needs;
    }

    // Planta que existe? (Usado pelo comando para avisar erros antes de criar a obra.)
    public static boolean exists(MinecraftServer server, Blueprint blueprint) {
        return get(server, blueprint.id()).isPresent();
    }
}
