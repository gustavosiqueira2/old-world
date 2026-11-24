package com.villagemod.world;

import com.villagemod.core.construction.Blueprint;
import com.villagemod.core.construction.BlueprintLibrary;
import com.villagemod.core.construction.ConstructionSite;
import com.villagemod.core.village.BlockCoord;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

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
    // "bedHeads" = as cabeceiras das camas (posição relativa ao canto): a vila usa para saber se falta
    // casa (beds()) e para dar cada cama a um morador quando o prédio fica pronto (VillageBeds).
    public record Plan(Vec3i size, List<BlockPos> clearOrder, List<Step> buildOrder, Map<BlockPos, BlockState> target,
                       List<BlockPos> bedHeads) {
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
                .flatMap(blueprint -> server.getStructureTemplateManager().get(Identifier.parse(blueprint.structure())))
                .map(ConstructionPlans::build);
        plan.ifPresent(p -> CACHE.put(blueprintId, p));
        return plan;
    }

    // Monta o plano a partir da estrutura. Usamos o save() da estrutura (que devolve o mesmo
    // formato do arquivo .nbt) porque a lista interna de blocos não é pública.
    private static Plan build(StructureTemplate template) {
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
        ListTag blocksTag = tag.getListOrEmpty("blocks");
        for (int i = 0; i < blocksTag.size(); i++) {
            CompoundTag block = blocksTag.getCompoundOrEmpty(i);
            ListTag pos = block.getListOrEmpty("pos");
            int stateIndex = block.getIntOr("state", 0);
            if (stateIndex >= 0 && stateIndex < palette.size()) {
                target.put(new BlockPos(pos.getIntOr(0, 0), pos.getIntOr(1, 0), pos.getIntOr(2, 0)), palette.get(stateIndex));
            }
        }

        Vec3i size = template.getSize();

        // 1) Limpeza: de cima para baixo, toda a caixa do prédio (+ um pouco acima).
        List<BlockPos> clearOrder = new ArrayList<>();
        for (int y = size.getY() - 1 + CLEAR_EXTRA_HEIGHT; y >= 0; y--) {
            for (int z = 0; z < size.getZ(); z++) {
                for (int x = 0; x < size.getX(); x++) {
                    clearOrder.add(new BlockPos(x, y, z));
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
        return new Plan(size, clearOrder, buildOrder, Map.copyOf(target), bedHeads);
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
