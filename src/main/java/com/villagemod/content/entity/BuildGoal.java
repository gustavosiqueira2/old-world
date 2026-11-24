package com.villagemod.content.entity;

import com.villagemod.core.construction.BlueprintLibrary;
import com.villagemod.core.construction.ConstructionSite;
import com.villagemod.core.village.BlockCoord;
import com.villagemod.core.village.DailySchedule;
import com.villagemod.core.village.Village;
import com.villagemod.world.BuildMaterials;
import com.villagemod.world.ConstructionPlans;
import com.villagemod.world.VillageChests;
import com.villagemod.world.VillageSavedData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

// IA do CONSTRUTOR. De dia, ele toca a obra da vila em etapas:
//
//   LIMPAR      -> remove o que estiver no caminho (não precisa de material)
//   BUSCAR      -> não tem o bloco que precisa? Monta uma "lista de compras" com os próximos
//                  blocos da obra (até 64 itens), vai até um baú da vila e PEGA esses itens
//   CONSTRUIR   -> coloca os blocos gastando o que carrega; quando acaba, volta a BUSCAR
//   ESPERAR     -> nenhum baú tem o bloco que ele precisa: avisa no painel o que falta e TRAVA
//                  a obra por um tempo (ela sai do quadro de tarefas e ele recebe outra tarefa)
//   DEVOLVER    -> ficou sem obra e ainda tem material: guarda no baú da vila
//
// Qual obra? A que o quadro de tarefas deu para ELE (Village.taskOf, decidido pelo VillageWork).
// Assim cada morador pode tocar uma obra diferente, na ordem das prioridades.
public class BuildGoal extends Goal {

    // Um bloco a cada 8 ticks = 2,5 blocos por segundo.
    private static final int WORK_INTERVAL = 8;
    // Alcance para colocar blocos (um pouco maior que o do jogador, 4,5) e para mexer no baú.
    private static final double REACH = 6.0;
    // Quantos blocos À FRENTE ele olha ao escolher onde ficar: quanto mais blocos seguidos ele alcança
    // de um lugar, menos ele anda.
    private static final int LOOKAHEAD = 48;
    // Lugar escolhido sem ele chegar mais perto por este tempo = caminho ruim (parede, buraco):
    // ele desiste desse lugar e escolhe outro.
    private static final int NO_PROGRESS_TICKS = 60;
    // Quantos lugares ele testa com o pathfinding (o teste é caro) antes de desistir.
    private static final int MAX_PATH_CHECKS = 12;
    private static final double CHEST_REACH = 2.5;
    // Se não conseguir chegar perto em 10 segundos (caminho bloqueado), age assim mesmo,
    // para a obra nunca travar para sempre.
    private static final int STUCK_TICKS = 200;
    // Baús cheios na hora de devolver: tenta de novo depois de 5 segundos.
    private static final int RETRY_TICKS = 100;
    // Faltou material: a obra fica travada por 10 segundos antes de alguém tentar de novo.
    private static final int BLOCKED_TICKS = 200;

    private final SettlerEntity settler;
    @Nullable
    private ConstructionSite site;
    private int workCooldown;
    private int repathCooldown;
    private int ticksWithoutReach;
    // Antes deste momento (tempo do jogo) ele não volta a trabalhar (baús cheios ao devolver).
    private long retryAt;

    // ONDE ELE FICA PARA TRABALHAR. Escolhido para alcançar o máximo de blocos seguidos da obra.
    @Nullable
    private BlockPos workSpot;
    // "Plano B": nenhum lugar alcança o bloco (ex.: o meio de um telhado largo). Então ele vai ao lugar
    // mais perto do bloco e trabalha de lá mesmo, ao chegar.
    private boolean workSpotFallback;
    @Nullable
    private BlockPos fallbackTarget;
    // Lugares que não deram certo (sem caminho, ou ele travou no caminho). Ele não tenta de novo.
    private final Set<BlockPos> badSpots = new HashSet<>();
    // Para perceber que travou: a menor distância até o lugar até agora e há quanto tempo não melhora.
    private double bestDistanceToSpot;
    private int ticksWithoutProgress;

    public BuildGoal(SettlerEntity settler) {
        this.settler = settler;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        if (!canWork()) {
            return false;
        }
        site = findMySite((ServerLevel) settler.level());
        // Sem obra, mas com material sobrando na mão: também roda (para devolver ao baú).
        return site != null || settler.carriedCount() > 0;
    }

    @Override
    public boolean canContinueToUse() {
        if (!canWork()) {
            return false;
        }
        if (site != null) {
            return findMySite((ServerLevel) settler.level()) == site;
        }
        return settler.carriedCount() > 0;
    }

    @Override
    public void start() {
        workCooldown = 0;
        repathCooldown = 0;
        ticksWithoutReach = 0;
        workSpot = null;
        badSpots.clear();
    }

    @Override
    public void stop() {
        settler.getNavigation().stop();
        settler.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY); // guarda o bloco da mão
        site = null;
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void tick() {
        if (!(settler.level() instanceof ServerLevel level)) {
            return;
        }
        VillageSavedData villages = VillageSavedData.get(level.getServer());
        Village village = villages.findById(settler.getVillageId()).orElse(null);
        if (village == null) {
            return;
        }
        if (site == null) {
            returnLeftovers(level, village); // sem obra: só devolver o que sobrou
            return;
        }
        Optional<ConstructionPlans.Plan> plan = ConstructionPlans.get(level.getServer(), site.blueprintId());
        if (plan.isEmpty()) {
            return; // planta sumiu (data pack removido?): fica parado, sem quebrar nada
        }

        ConstructionPlans.Action action = ConstructionPlans.nextAction(level, villages, site, plan.get());
        if (action == null) {
            finish(level, villages, village);
            return;
        }

        // LIMPAR: não precisa de material.
        if (action.clearing()) {
            site.setStatus("clearing", Map.of());
            hold(null);
            workAt(level, action.pos(), plan.get(), () -> clear(level, action.pos()));
            return;
        }

        // O que colocar agora: o bloco, ou as DUAS metades de uma porta/cama juntas.
        // O item é o da metade principal (1 porta, 1 cama), gasto uma vez só pelo par.
        Map<BlockPos, BlockState> group = ConstructionPlans.placementGroup(level, site, plan.get(), action);
        Optional<Item> needed = group.values().stream()
                .map(BuildMaterials::requiredItem)
                .flatMap(Optional::stream)
                .findFirst();
        if (needed.isEmpty() || settler.carriedAmount(needed.get()) > 0) {
            // CONSTRUIR: tem o material (ou o bloco não gasta item).
            site.setStatus("building", Map.of());
            hold(needed.orElse(null));
            workAt(level, action.pos(), plan.get(), () -> place(level, group, needed.orElse(null)));
        } else {
            // BUSCAR (ou ESPERAR, se nenhum baú tem).
            fetch(level, village, plan.get(), needed.get());
        }
    }

    // Trabalha no bloco "target" (executa "work" no ritmo da obra), andando antes se precisar.
    //
    // Como ele escolhe onde ficar (chooseWorkSpot): olha os próximos blocos da obra e procura, na volta do
    // prédio, o lugar de onde alcança o MAIOR NÚMERO DE BLOCOS SEGUIDOS. Vai até lá e só sai quando o
    // próximo bloco ficar fora de alcance. Assim ele coloca vários blocos de cada parada, em vez de
    // alternar "anda, coloca 1, anda, coloca 1".
    private void workAt(ServerLevel level, BlockPos target, ConstructionPlans.Plan plan, Runnable work) {
        Vec3 center = Vec3.atCenterOf(target);
        settler.getLookControl().setLookAt(center.x, center.y, center.z);

        // O bloco é bem onde ele está (pés ou cabeça)? Não coloca em cima de si mesmo: vai para outro lugar.
        boolean inMyWay = new AABB(target).intersects(settler.getBoundingBox());
        boolean atSpot = workSpot != null && arrivedAt(workSpot) && spotServes(workSpot, target);
        if (!inMyWay && (reaches(settler.getEyePosition(), target) || atSpot || ticksWithoutReach >= STUCK_TICKS)) {
            settler.getNavigation().stop();
            ticksWithoutReach = 0;
            if (--workCooldown <= 0) {
                work.run();
                // Com fome, trabalha na metade da velocidade (H5.6): o dobro do tempo entre blocos.
                workCooldown = adjustedTickDelay(settler.isHungry() ? WORK_INTERVAL * 2 : WORK_INTERVAL);
            }
            return;
        }

        ticksWithoutReach++;
        // O lugar escolhido ainda serve para este bloco? Se não, escolhe outro.
        if (workSpot == null || !spotServes(workSpot, target) || (inMyWay && arrivedAt(workSpot))) {
            if (inMyWay && workSpot != null) {
                badSpots.add(workSpot);
            }
            chooseWorkSpot(level, target, plan);
        }
        if (workSpot != null) {
            walkTo(workSpot);
        }
    }

    // O lugar escolhido serve para trabalhar em "target"? Alcança o bloco dali, ou é o "plano B" dele.
    private boolean spotServes(BlockPos spot, BlockPos target) {
        return workSpotFallback ? target.equals(fallbackTarget) : reaches(eyeAt(spot), target);
    }

    // Anda até o lugar escolhido. Se não chega mais perto por um tempo (travou numa parede, o caminho
    // não existe mais), marca o lugar como ruim; no próximo tick ele escolhe outro.
    private void walkTo(BlockPos spot) {
        double distance = settler.position().distanceTo(Vec3.atBottomCenterOf(spot));
        if (distance < bestDistanceToSpot - 0.3) {
            bestDistanceToSpot = distance;
            ticksWithoutProgress = 0;
        } else if (++ticksWithoutProgress > NO_PROGRESS_TICKS) {
            badSpots.add(spot);
            workSpot = null;
            settler.getNavigation().stop();
            return;
        }
        if (--repathCooldown <= 0 || settler.getNavigation().isDone()) {
            settler.getNavigation().moveTo(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5, 1.0);
            repathCooldown = adjustedTickDelay(20);
        }
    }

    // Escolhe ONDE FICAR para trabalhar em "target" e nos blocos seguintes.
    //  1) Candidatos: todo lugar onde dá para ficar EM PÉ na área do prédio e numa volta de 2 blocos:
    //     no chão de fora, no piso de dentro e em cima de blocos já colocados (veja candidateSpots).
    //  2) Nota de cada candidato: quantos blocos SEGUIDOS da obra (a partir de "target") ele alcança dali;
    //     empate: quantos dos próximos blocos ele alcança NO TOTAL (é isso que faz o meio do telhado
    //     ganhar da beirada); empate: o mais perto dele.
    //  3) Fica com o de maior nota que tenha CAMINHO de verdade (pathfinding). Assim um lugar dentro de
    //     uma casa fechada (sem porta ainda) é descartado e ele não fica preso.
    //  4) Nenhum alcança o bloco? Plano B: o lugar com caminho mais perto do bloco.
    private void chooseWorkSpot(ServerLevel level, BlockPos target, ConstructionPlans.Plan plan) {
        workSpot = null;
        List<BlockPos> upcoming = new ArrayList<>();
        upcoming.add(target);
        for (BlockPos pos : ConstructionPlans.upcomingPositions(level, site, plan, LOOKAHEAD)) {
            if (!pos.equals(target)) {
                upcoming.add(pos);
            }
        }

        List<BlockPos> candidates = candidateSpots(level, plan);
        Map<BlockPos, Integer> score = new HashMap<>();   // blocos seguidos
        Map<BlockPos, Integer> total = new HashMap<>();   // blocos no total
        for (BlockPos spot : candidates) {
            Vec3 eye = eyeAt(spot);
            int count = 0;
            while (count < upcoming.size() && reaches(eye, upcoming.get(count))) {
                count++;
            }
            int all = count;
            for (int i = count + 1; i < upcoming.size(); i++) {
                if (reaches(eye, upcoming.get(i))) {
                    all++;
                }
            }
            score.put(spot, count);
            total.put(spot, all);
        }

        // Os que alcançam o bloco, do melhor para o pior.
        List<BlockPos> reaching = candidates.stream()
                .filter(spot -> score.get(spot) > 0)
                .sorted(Comparator.comparingInt((BlockPos spot) -> -score.get(spot))
                        .thenComparingInt(spot -> -total.get(spot))
                        .thenComparingDouble(spot -> spot.distSqr(settler.blockPosition())))
                .toList();
        BlockPos chosen = firstWithPath(reaching);
        workSpotFallback = false;
        if (chosen == null) {
            // Plano B: o mais perto do bloco.
            List<BlockPos> closest = candidates.stream()
                    .sorted(Comparator.comparingDouble(spot -> spot.distSqr(target)))
                    .toList();
            chosen = firstWithPath(closest);
            workSpotFallback = true;
            fallbackTarget = target;
        }
        if (chosen == null) {
            badSpots.clear(); // nada serviu: esquece os lugares ruins e tenta tudo de novo mais tarde
            return;
        }
        workSpot = chosen;
        bestDistanceToSpot = Double.MAX_VALUE;
        ticksWithoutProgress = 0;
        repathCooldown = 0;
    }

    // O primeiro lugar da lista até onde existe um caminho completo. Os sem caminho viram "ruins".
    @Nullable
    private BlockPos firstWithPath(List<BlockPos> spots) {
        int checks = 0;
        for (BlockPos spot : spots) {
            if (arrivedAt(spot)) {
                return spot; // já está nele
            }
            if (checks++ >= MAX_PATH_CHECKS) {
                return null;
            }
            Path path = settler.getNavigation().createPath(spot, 0);
            if (path != null && path.canReach()) {
                return spot;
            }
            badSpots.add(spot);
        }
        return null;
    }

    // Os lugares possíveis para ficar: todo bloco da área do prédio (e de uma volta de 2 blocos), em
    // qualquer altura da obra, onde dá para ficar EM PÉ:
    //  - embaixo tem chão firme (face de cima sólida) e ele NÃO vai mudar na obra (ser removido);
    //  - pés e cabeça livres (sem colisão, sem água/lava);
    //  - a planta NÃO vai colocar bloco nos pés nem na cabeça (senão ele ficaria emparedado);
    //  - não deu errado antes (badSpots).
    private List<BlockPos> candidateSpots(ServerLevel level, ConstructionPlans.Plan plan) {
        BlockCoord o = site.origin();
        BlockPos origin = new BlockPos(o.x(), o.y(), o.z());
        List<BlockPos> spots = new ArrayList<>();
        for (int x = -2; x < plan.size().getX() + 2; x++) {
            for (int z = -2; z < plan.size().getZ() + 2; z++) {
                if (!level.isLoaded(origin.offset(x, 0, z))) {
                    continue;
                }
                for (int y = -1; y <= plan.size().getY(); y++) {
                    BlockPos spot = origin.offset(x, y, z);
                    if (!badSpots.contains(spot) && canStand(level, plan, origin, spot)) {
                        spots.add(spot);
                    }
                }
            }
        }
        return spots;
    }

    private static boolean canStand(ServerLevel level, ConstructionPlans.Plan plan, BlockPos origin, BlockPos spot) {
        BlockPos below = spot.below();
        BlockState floor = level.getBlockState(below);
        if (!floor.isFaceSturdy(level, below, Direction.UP) || willChange(level, plan, origin, below)) {
            return false;
        }
        for (BlockPos body : new BlockPos[]{spot, spot.above()}) {
            BlockState state = level.getBlockState(body);
            if (!state.getCollisionShape(level, body).isEmpty() || !state.getFluidState().isEmpty()) {
                return false;
            }
            BlockState planned = plan.target().get(body.subtract(origin));
            if (planned != null && !planned.isAir()) {
                return false; // a planta vai pôr um bloco aqui
            }
        }
        return true;
    }

    // Esta posição ainda vai MUDAR na obra (o bloco de agora não é o da planta)? Só vale dentro da área
    // do prédio (x/z) e da altura dele para cima (a limpeza vai até um pouco acima do telhado).
    private static boolean willChange(ServerLevel level, ConstructionPlans.Plan plan, BlockPos origin, BlockPos pos) {
        BlockPos relative = pos.subtract(origin);
        boolean insideX = relative.getX() >= 0 && relative.getX() < plan.size().getX();
        boolean insideZ = relative.getZ() >= 0 && relative.getZ() < plan.size().getZ();
        if (!insideX || !insideZ || relative.getY() < 0 || plan.keepTerrain().contains(relative)) {
            return false; // fora da obra, ou terreno que a obra não mexe
        }
        BlockState wanted = plan.target().getOrDefault(relative, Blocks.AIR.defaultBlockState());
        return !level.getBlockState(pos).equals(wanted);
    }

    // Chegou ao lugar? (a menos de 1 bloco do centro dele)
    private boolean arrivedAt(BlockPos spot) {
        return settler.position().distanceToSqr(Vec3.atBottomCenterOf(spot)) < 1.0;
    }

    // Onde estariam os olhos dele se estivesse em pé em "spot".
    private Vec3 eyeAt(BlockPos spot) {
        return new Vec3(spot.getX() + 0.5, spot.getY() + settler.getEyeHeight(), spot.getZ() + 0.5);
    }

    private static boolean reaches(Vec3 eye, BlockPos block) {
        return eye.distanceToSqr(Vec3.atCenterOf(block)) <= REACH * REACH;
    }

    // BUSCAR: vai a um baú que tenha o bloco que falta e pega a "lista de compras" inteira que couber.
    private void fetch(ServerLevel level, Village village, ConstructionPlans.Plan plan, Item needed) {
        hold(null);
        // Carregando coisas que não servem para agora (sobra de outra obra)? Devolve primeiro.
        if (settler.carriedCount() >= SettlerEntity.CARRY_CAPACITY) {
            returnLeftovers(level, village);
            return;
        }
        Map<Item, Integer> shopping = shoppingList(level, plan);
        VillageChests.LoadedChest chest = VillageChests.findWith(level, village, needed);
        if (chest == null) {
            waitForMaterials(level, village, shopping);
            return;
        }

        site.setStatus("fetching", Map.of());
        Vec3 chestCenter = Vec3.atCenterOf(chest.pos());
        settler.getLookControl().setLookAt(chestCenter.x, chestCenter.y, chestCenter.z);
        if (settler.position().distanceToSqr(chestCenter) <= CHEST_REACH * CHEST_REACH || ticksWithoutReach >= STUCK_TICKS) {
            // Chegou no baú: pega cada item da lista (o que tiver nele), até encher as mãos.
            settler.getNavigation().stop();
            shopping.forEach((item, amount) -> {
                int free = SettlerEntity.CARRY_CAPACITY - settler.carriedCount();
                int taken = VillageChests.take(chest.container(), item, Math.min(amount, free));
                settler.addCarried(item, taken);
            });
            settler.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
            ticksWithoutReach = 0;
        } else {
            ticksWithoutReach++;
            if (--repathCooldown <= 0) {
                settler.getNavigation().moveTo(chestCenter.x, chest.pos().getY(), chestCenter.z, 1.0);
                repathCooldown = adjustedTickDelay(20);
            }
        }
    }

    // ESPERAR: avisa no painel o que falta nos baús e TRAVA a obra por alguns segundos. Travada, ela
    // sai do quadro de tarefas: o canContinueToUse fica false e o distribuidor dá outra tarefa a ele.
    private void waitForMaterials(ServerLevel level, Village village, Map<Item, Integer> shopping) {
        Map<Item, Integer> available = VillageChests.totals(level, village);
        Map<String, Integer> missing = new LinkedHashMap<>();
        shopping.forEach((item, amount) -> {
            int lacking = amount - available.getOrDefault(item, 0);
            if (lacking > 0) {
                missing.put(BuiltInRegistries.ITEM.getKey(item).toString(), lacking);
            }
        });
        site.setStatus("waiting", missing);
        site.blockUntil(level.getGameTime() + BLOCKED_TICKS);
        settler.getNavigation().stop();
    }

    // A lista de compras: os próximos blocos da obra, menos o que ele já carrega, até a capacidade.
    private Map<Item, Integer> shoppingList(ServerLevel level, ConstructionPlans.Plan plan) {
        Map<Item, Integer> needs = ConstructionPlans.upcomingNeeds(level, site, plan, SettlerEntity.CARRY_CAPACITY);
        Map<Item, Integer> shopping = new LinkedHashMap<>();
        needs.forEach((item, amount) -> {
            int toBuy = amount - settler.carriedAmount(item);
            if (toBuy > 0) {
                shopping.put(item, toBuy);
            }
        });
        return shopping;
    }

    // DEVOLVER: leva o que sobrou para um baú da vila com espaço.
    private void returnLeftovers(ServerLevel level, Village village) {
        hold(null);
        VillageChests.LoadedChest chest = VillageChests.findWithSpace(level, village);
        if (chest == null) {
            retryAt = level.getGameTime() + RETRY_TICKS; // todos os baús cheios: tenta depois
            return;
        }
        Vec3 chestCenter = Vec3.atCenterOf(chest.pos());
        if (settler.position().distanceToSqr(chestCenter) <= CHEST_REACH * CHEST_REACH || ticksWithoutReach >= STUCK_TICKS) {
            settler.getNavigation().stop();
            // Copia a lista antes, porque vamos mexer nela dentro do laço.
            new LinkedHashMap<>(settler.carriedItems()).forEach((item, amount) ->
                    settler.removeCarried(item, VillageChests.put(chest.container(), item, amount)));
            settler.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
            ticksWithoutReach = 0;
            if (settler.carriedCount() > 0) {
                retryAt = level.getGameTime() + RETRY_TICKS; // o baú encheu no meio: tenta depois
            }
        } else {
            ticksWithoutReach++;
            if (--repathCooldown <= 0) {
                settler.getNavigation().moveTo(chestCenter.x, chest.pos().getY(), chestCenter.z, 1.0);
                repathCooldown = adjustedTickDelay(20);
            }
        }
    }

    // LIMPAR um bloco: quebra com partículas e som, sem soltar item (false).
    private void clear(ServerLevel level, BlockPos pos) {
        settler.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
        level.destroyBlock(pos, false, settler);
    }

    // COLOCAR: o bloco (ou as duas metades de uma porta/cama, na mesma hora), gastando 1 item.
    private void place(ServerLevel level, Map<BlockPos, BlockState> group, @Nullable Item item) {
        settler.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
        if (item != null) {
            settler.removeCarried(item, 1); // gasta o item que estava carregando
        }
        // UPDATE_CLIENTS: avisa os jogadores, sem atualizar os vizinhos. Assim uma tocha não "cai"
        // enquanto a parede dela ainda não existe.
        group.forEach((pos, state) -> level.setBlock(pos, state, Block.UPDATE_CLIENTS));
        BlockPos first = group.keySet().iterator().next();
        SoundType sound = group.get(first).getSoundType();
        level.playSound(null, first, sound.getPlaceSound(), SoundSource.BLOCKS,
                (sound.getVolume() + 1.0f) / 2.0f, sound.getPitch() * 0.8f);
    }

    // Mostra na mão do construtor o bloco que ele vai colocar (ou mão vazia).
    private void hold(@Nullable Item item) {
        ItemStack inHand = settler.getItemBySlot(EquipmentSlot.MAINHAND);
        if (item == null ? !inHand.isEmpty() : !inHand.is(item)) {
            settler.setItemSlot(EquipmentSlot.MAINHAND, item == null ? ItemStack.EMPTY : new ItemStack(item));
        }
    }

    // A obra acabou: tira da vila e avisa os jogadores da dimensão.
    private void finish(ServerLevel level, VillageSavedData villages, Village village) {
        ConstructionSite done = site;
        if (done == null) {
            return;
        }
        villages.finishConstruction(village, done);
        site = null;
        hold(null);
        // Nome traduzido da planta ("Casa Pequena"); se a planta sumiu, mostra o id.
        Component blueprintName = BlueprintLibrary.get(done.blueprintId())
                .<Component>map(blueprint -> Component.translatable(blueprint.nameKey()))
                .orElse(Component.literal(done.blueprintId()));
        Component message = Component.translatable("message.villagemod.construction_finished",
                blueprintName, village.name(), settler.getName());
        level.players().forEach(player -> player.sendSystemMessage(message));
    }

    // A obra que ESTE morador deve tocar: a tarefa que o quadro de tarefas deu para ele
    // (null = ele não tem tarefa de construir agora, ou a obra está travada por falta de material).
    @Nullable
    private ConstructionSite findMySite(ServerLevel level) {
        if (settler.getVillageId() == SettlerEntity.NO_VILLAGE) {
            return null;
        }
        Village village = VillageSavedData.get(level.getServer()).findById(settler.getVillageId()).orElse(null);
        if (village == null) {
            return null;
        }
        String task = village.taskOf(settler.getUUID());
        ConstructionSite mine = task == null ? null : village.findSite(task);
        return mine == null || mine.isBlocked(level.getGameTime()) ? null : mine;
    }

    // Pode trabalhar agora? Acordado, no servidor, de dia e sem estar esperando material.
    private boolean canWork() {
        return !settler.isSleeping()
                && settler.level() instanceof ServerLevel level
                && !DailySchedule.isGatheringTime(level.getOverworldClockTime())
                && level.getGameTime() >= retryAt;
    }
}
