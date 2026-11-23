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
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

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
    // Alcance para colocar blocos (como o braço do jogador, um pouco maior) e para mexer no baú.
    private static final double REACH = 5.5;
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

    // Anda até perto de "target" e, quando alcança, executa "work" no ritmo da obra.
    private void workAt(ServerLevel level, BlockPos target, ConstructionPlans.Plan plan, Runnable work) {
        Vec3 center = Vec3.atCenterOf(target);
        settler.getLookControl().setLookAt(center.x, center.y, center.z);
        boolean inReach = settler.getEyePosition().distanceToSqr(center) <= REACH * REACH;

        if (inReach || ticksWithoutReach >= STUCK_TICKS) {
            settler.getNavigation().stop();
            if (--workCooldown <= 0) {
                work.run();
                workCooldown = adjustedTickDelay(WORK_INTERVAL);
                ticksWithoutReach = 0;
            }
        } else {
            ticksWithoutReach++;
            if (--repathCooldown <= 0) {
                BlockPos stand = standingSpot(level, target, plan);
                settler.getNavigation().moveTo(stand.getX() + 0.5, stand.getY(), stand.getZ() + 0.5, 1.0);
                repathCooldown = adjustedTickDelay(20);
            }
        }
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

    // Onde ficar em pé para trabalhar: o ponto mais perto do bloco, mas FORA da área do prédio
    // (uma "volta" de 1 bloco em torno dele). Assim ele não fica preso dentro das paredes que levanta.
    private BlockPos standingSpot(ServerLevel level, BlockPos target, ConstructionPlans.Plan plan) {
        BlockCoord o = site.origin();
        int minX = o.x() - 1;
        int minZ = o.z() - 1;
        int maxX = o.x() + plan.size().getX();
        int maxZ = o.z() + plan.size().getZ();
        int x = Math.clamp(target.getX(), minX, maxX);
        int z = Math.clamp(target.getZ(), minZ, maxZ);
        // Ainda dentro da área? Empurra para a borda mais próxima.
        if (x > minX && x < maxX && z > minZ && z < maxZ) {
            int toWest = x - minX;
            int toEast = maxX - x;
            int toNorth = z - minZ;
            int toSouth = maxZ - z;
            int smallest = Math.min(Math.min(toWest, toEast), Math.min(toNorth, toSouth));
            if (smallest == toWest) {
                x = minX;
            } else if (smallest == toEast) {
                x = maxX;
            } else if (smallest == toNorth) {
                z = minZ;
            } else {
                z = maxZ;
            }
        }
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
        return new BlockPos(x, y, z);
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
