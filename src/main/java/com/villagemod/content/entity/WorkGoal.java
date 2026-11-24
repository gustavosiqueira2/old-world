package com.villagemod.content.entity;

import com.villagemod.core.construction.Building;
import com.villagemod.core.construction.Workplace;
import com.villagemod.core.village.DailySchedule;
import com.villagemod.core.village.Village;
import com.villagemod.world.VillageSavedData;
import com.villagemod.world.Workplaces;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

// IA do TRABALHADOR (H5.2). De dia, quem ganhou uma vaga num local de trabalho (Village.taskOf
// = a chave "work:..." do prédio) vai trabalhar lá, com o item do ofício na mão.
// Dois jeitos de trabalhar:
//  - POSTO (padaria): anda até a frente do posto (ex.: o Forno de Pão) e fica lá. Conta como
//    "no posto" enquanto está parado lá.
//  - CAMPO (H5.4, plantas com plantações): anda entre as plantações, colhe a madura e replanta,
//    ou só "cuida" (mexe o braço) se nada estiver maduro. É SÓ VISUAL (decisão do usuário): a
//    colheita não solta itens; a produção é a do relógio (Workplaces.tick). Conta como "no posto"
//    enquanto está dentro do campo.
//
// Se ele perde a vaga (dormiu, foi para uma tarefa mais urgente...), o canUse/canContinueToUse
// deixa de valer e o goal para; o distribuidor (VillageWork) já pôs outro morador no lugar.
public class WorkGoal extends Goal {

    // Chegou: está a menos de 1 bloco (na horizontal) do lugar em pé na frente do posto.
    private static final double REACH = 0.8;
    // Se não chegar em 20 segundos (caminho bloqueado), trabalha de onde estiver, para a
    // produção não travar para sempre.
    private static final int STUCK_TICKS = 400;

    // Campo: alcance para mexer numa plantação (pode ser do lado ou em cima dela).
    private static final double CROP_REACH = 1.6;
    // Campo: quanto tempo ele mexe numa plantação, e se não chegar nela em 10 s, escolhe outra.
    private static final int TEND_TICKS = 40;
    private static final int CROP_STUCK_TICKS = 200;

    private final SettlerEntity settler;
    @Nullable
    private Building building;
    @Nullable
    private Workplace workplace;
    @Nullable
    private BlockPos post;
    // Onde ele fica em pé: na frente do posto (Workplaces.standingSpot).
    @Nullable
    private BlockPos spot;
    // Campo: as plantações da planta (vazio = não é campo, trabalha no posto).
    private List<BlockPos> crops = List.of();
    // Campo: a área do campo (para saber se ele está "no trabalho").
    private int minX;
    private int maxX;
    private int minZ;
    private int maxZ;
    private int repathCooldown;
    private int ticksWithoutReach;
    private int swingCooldown;
    private int tendTicks;
    private int restTicks;

    public WorkGoal(SettlerEntity settler) {
        this.settler = settler;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        return findMyWorkplace();
    }

    @Override
    public boolean canContinueToUse() {
        Building before = building;
        return findMyWorkplace() && before != null && before.equals(building);
    }

    @Override
    public void start() {
        repathCooldown = 0;
        ticksWithoutReach = 0;
        swingCooldown = 0;
        tendTicks = 0;
        restTicks = 0;
        settler.setWorkTarget(null);
        // O item do ofício na mão (ex.: pão para o padeiro, enxada para o fazendeiro).
        if (workplace != null && !workplace.tool().isEmpty()) {
            BuiltInRegistries.ITEM.getOptional(Identifier.parse(workplace.tool()))
                    .ifPresent(tool -> settler.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(tool)));
        }
    }

    @Override
    public void stop() {
        settler.setAtWorkstation(false);
        settler.setWorkTarget(null);
        settler.getNavigation().stop();
        settler.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        building = null;
        workplace = null;
        post = null;
        spot = null;
        crops = List.of();
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void tick() {
        if (!crops.isEmpty()) {
            tickField();
            return;
        }
        if (post == null || spot == null) {
            return;
        }
        Vec3 center = Vec3.atCenterOf(post);
        Vec3 stand = Vec3.atBottomCenterOf(spot);
        double dx = settler.getX() - stand.x;
        double dz = settler.getZ() - stand.z;
        boolean near = dx * dx + dz * dz <= REACH * REACH && Math.abs(settler.getY() - stand.y) <= 1.0;
        if (near || ticksWithoutReach >= STUCK_TICKS) {
            // No posto: para, olha para o posto e "trabalha" (mexe o braço de vez em quando).
            settler.getNavigation().stop();
            settler.getLookControl().setLookAt(center.x, center.y, center.z);
            settler.setAtWorkstation(true);
            swingNow();
            return;
        }
        // A caminho do posto.
        settler.setAtWorkstation(false);
        ticksWithoutReach++;
        walkTo(spot, 0);
    }

    // ---- Campo (H5.4) ----

    private void tickField() {
        // "No trabalho" = dentro da área do campo (a produção do relógio conta esse tempo).
        int x = settler.getBlockX();
        int z = settler.getBlockZ();
        settler.setAtWorkstation(x >= minX && x <= maxX && z >= minZ && z <= maxZ);

        if (restTicks > 0) { // pausa curta entre uma plantação e outra
            restTicks--;
            return;
        }
        BlockPos target = settler.getWorkTarget();
        if (target == null) {
            target = pickCrop();
            settler.setWorkTarget(target);
            ticksWithoutReach = 0;
            tendTicks = 0;
            if (target == null) {
                return;
            }
        }
        Vec3 center = Vec3.atCenterOf(target);
        double dx = settler.getX() - center.x;
        double dz = settler.getZ() - center.z;
        boolean near = dx * dx + dz * dz <= CROP_REACH * CROP_REACH && Math.abs(settler.getY() - target.getY()) <= 1.5;
        if (!near) {
            if (++ticksWithoutReach >= CROP_STUCK_TICKS) {
                settler.setWorkTarget(null); // não deu para chegar: escolhe outra
                return;
            }
            walkTo(target, 1);
            return;
        }
        // Mexendo na plantação: olha para ela e mexe o braço; no fim, colhe/replanta ou só cuida.
        settler.getNavigation().stop();
        settler.getLookControl().setLookAt(center.x, target.getY(), center.z);
        swingNow();
        if (++tendTicks >= TEND_TICKS) {
            finishCrop(target);
            settler.setWorkTarget(null);
            restTicks = 10 + settler.getRandom().nextInt(30);
        }
    }

    // Escolhe a próxima plantação: primeiro as maduras ou faltando (para colher/replantar); se não
    // houver, qualquer uma (só cuida). Pula as que outro fazendeiro do campo já escolheu.
    @Nullable
    private BlockPos pickCrop() {
        if (!(settler.level() instanceof ServerLevel level) || building == null) {
            return null;
        }
        Set<BlockPos> taken = takenByOthers(level);
        List<BlockPos> urgent = new ArrayList<>();
        List<BlockPos> any = new ArrayList<>();
        for (BlockPos crop : crops) {
            if (taken.contains(crop) || !level.isLoaded(crop)) {
                continue;
            }
            any.add(crop);
            BlockState state = level.getBlockState(crop);
            if (state.getBlock() instanceof CropBlock block ? block.isMaxAge(state) : state.isAir()) {
                urgent.add(crop);
            }
        }
        List<BlockPos> from = urgent.isEmpty() ? any : urgent;
        return from.isEmpty() ? null : from.get(settler.getRandom().nextInt(from.size()));
    }

    private Set<BlockPos> takenByOthers(ServerLevel level) {
        Set<BlockPos> taken = new HashSet<>();
        Village village = VillageSavedData.get(level.getServer()).findById(settler.getVillageId()).orElse(null);
        if (village == null || building == null) {
            return taken;
        }
        for (UUID worker : village.workersOf(building.workKey())) {
            if (!worker.equals(settler.getUUID()) && level.getEntity(worker) instanceof SettlerEntity other
                    && other.getWorkTarget() != null) {
                taken.add(other.getWorkTarget());
            }
        }
        return taken;
    }

    // Terminou de mexer na plantação:
    //  - madura: colhe (quebra SEM soltar itens, com o som e as partículas) e replanta na idade 0;
    //  - faltando (alguém pisou, quebrou): planta de novo, se ainda tem terra arada embaixo;
    //  - crescendo: só "cuidou" (partículas verdes).
    private void finishCrop(BlockPos pos) {
        if (!(settler.level() instanceof ServerLevel level)) {
            return;
        }
        BlockState state = level.getBlockState(pos);
        BlockState planted = plantedState(level, pos);
        if (state.getBlock() instanceof CropBlock block && block.isMaxAge(state)) {
            level.destroyBlock(pos, false, settler);
            level.setBlock(pos, block.getStateForAge(0), Block.UPDATE_ALL);
        } else if (state.isAir() && planted != null && level.getBlockState(pos.below()).is(Blocks.FARMLAND)) {
            level.setBlock(pos, planted, Block.UPDATE_ALL);
        } else {
            level.sendParticles(ParticleTypes.HAPPY_VILLAGER, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5,
                    4, 0.3, 0.2, 0.3, 0.0);
        }
    }

    // O que a planta manda plantar neste lugar (o trigo idade 0 da planta), ou null.
    @Nullable
    private BlockState plantedState(ServerLevel level, BlockPos pos) {
        if (building == null) {
            return null;
        }
        return Workplaces.plantAt(level.getServer(), building, pos);
    }

    // ---- Comum ----

    private void swingNow() {
        if (--swingCooldown <= 0) {
            settler.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
            swingCooldown = 30 + settler.getRandom().nextInt(30);
        }
    }

    // Anda até "target" (refaz o caminho a cada segundo ou quando o caminho acaba).
    private void walkTo(BlockPos target, int accuracy) {
        if (--repathCooldown <= 0 || settler.getNavigation().isDone()) {
            // Precisão 0 para o posto: o caminho vai até o bloco EXATO (o moveTo(x, y, z) aceita parar
            // a 1 bloco do destino, e aí ele ficava ao lado do lugar certo, sem nunca "chegar").
            Path path = settler.getNavigation().createPath(target, accuracy);
            settler.getNavigation().moveTo(path, 1.0);
            repathCooldown = 20;
        }
    }

    // Procura a vaga deste morador no quadro de tarefas. Guarda o prédio, o local e o posto
    // (ou as plantações, se for um campo). Devolve false se ele não tem vaga num local de trabalho
    // (ou não pode trabalhar agora).
    private boolean findMyWorkplace() {
        if (!(settler.level() instanceof ServerLevel level)
                || settler.isSleeping()
                || DailySchedule.isGatheringTime(level.getOverworldClockTime())
                || settler.getVillageId() == SettlerEntity.NO_VILLAGE) {
            return false;
        }
        Village village = VillageSavedData.get(level.getServer()).findById(settler.getVillageId()).orElse(null);
        String task = village == null ? null : village.taskOf(settler.getUUID());
        Building found = task == null ? null : village.findBuildingByWorkKey(task);
        Workplace foundWorkplace = found == null ? null : Workplaces.of(found).orElse(null);
        if (foundWorkplace == null) {
            return false;
        }
        if (!found.equals(building)) {
            post = Workplaces.postOf(level.getServer(), found, foundWorkplace);
            spot = Workplaces.standingSpot(level, post);
            crops = Workplaces.cropsOf(level.getServer(), found);
            if (!crops.isEmpty()) {
                minX = Integer.MAX_VALUE;
                maxX = Integer.MIN_VALUE;
                minZ = Integer.MAX_VALUE;
                maxZ = Integer.MIN_VALUE;
                for (BlockPos crop : crops) {
                    minX = Math.min(minX, crop.getX() - 1);
                    maxX = Math.max(maxX, crop.getX() + 1);
                    minZ = Math.min(minZ, crop.getZ() - 1);
                    maxZ = Math.max(maxZ, crop.getZ() + 1);
                }
            }
        }
        building = found;
        workplace = foundWorkplace;
        return true;
    }
}
