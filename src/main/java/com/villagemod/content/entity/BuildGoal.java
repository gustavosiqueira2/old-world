package com.villagemod.content.entity;

import com.villagemod.core.construction.BlueprintLibrary;
import com.villagemod.core.construction.ConstructionSite;
import com.villagemod.core.village.BlockCoord;
import com.villagemod.core.village.DailySchedule;
import com.villagemod.core.village.Village;
import com.villagemod.world.ConstructionPlans;
import com.villagemod.world.VillageSavedData;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.EnumSet;
import java.util.Optional;

// IA do CONSTRUTOR: de dia, vai até a obra da vila e coloca os blocos, um de cada vez.
//
// Quem é o construtor? A vila guarda isso (Village.builder). Se a vila ainda não tem construtor
// e há uma obra, o primeiro morador livre que passar por aqui assume o posto.
public class BuildGoal extends Goal {

    // Um bloco a cada 8 ticks = 2,5 blocos por segundo.
    private static final int WORK_INTERVAL = 8;
    // Alcance: a que distância do bloco ele consegue colocar (como o braço do jogador, um pouco maior).
    private static final double REACH = 5.5;
    // Se não conseguir chegar perto em 10 segundos (caminho bloqueado), coloca assim mesmo,
    // para a obra nunca travar para sempre.
    private static final int STUCK_TICKS = 200;

    private final SettlerEntity settler;
    @Nullable
    private ConstructionSite site;
    private int workCooldown;
    private int repathCooldown;
    private int ticksWithoutReach;

    public BuildGoal(SettlerEntity settler) {
        this.settler = settler;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        if (settler.isSleeping() || !(settler.level() instanceof ServerLevel level) || !isWorkTime()) {
            return false;
        }
        site = findMySite(level);
        return site != null;
    }

    @Override
    public boolean canContinueToUse() {
        // Continua enquanto for hora de trabalhar e a obra ainda existir na vila.
        return !settler.isSleeping() && isWorkTime() && site != null
                && settler.level() instanceof ServerLevel level && findMySite(level) == site;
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
        site = null;
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void tick() {
        if (site == null || !(settler.level() instanceof ServerLevel level)) {
            return;
        }
        VillageSavedData villages = VillageSavedData.get(level.getServer());
        Optional<Village> village = villages.findById(settler.getVillageId());
        Optional<ConstructionPlans.Plan> plan = ConstructionPlans.get(level.getServer(), site.blueprintId());
        if (village.isEmpty() || plan.isEmpty()) {
            return; // planta sumiu (data pack removido?): fica parado, sem quebrar nada
        }

        ConstructionPlans.Action action = ConstructionPlans.nextAction(level, villages, site, plan.get());
        if (action == null) {
            finish(level, villages, village.get());
            return;
        }

        Vec3 target = Vec3.atCenterOf(action.pos());
        settler.getLookControl().setLookAt(target.x, target.y, target.z);
        boolean inReach = settler.getEyePosition().distanceToSqr(target) <= REACH * REACH;

        if (inReach || ticksWithoutReach >= STUCK_TICKS) {
            settler.getNavigation().stop();
            if (--workCooldown <= 0) {
                perform(level, action);
                workCooldown = adjustedTickDelay(WORK_INTERVAL);
                ticksWithoutReach = 0;
            }
        } else {
            ticksWithoutReach++;
            if (--repathCooldown <= 0) {
                BlockPos stand = standingSpot(level, action.pos(), plan.get());
                settler.getNavigation().moveTo(stand.getX() + 0.5, stand.getY(), stand.getZ() + 0.5, 1.0);
                repathCooldown = adjustedTickDelay(20);
            }
        }
    }

    // Faz um passo da obra: quebra (limpeza) ou coloca um bloco, com som e animação do braço.
    private void perform(ServerLevel level, ConstructionPlans.Action action) {
        settler.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
        if (action.clearing()) {
            // destroyBlock: quebra com partículas e som, sem soltar item (false).
            level.destroyBlock(action.pos(), false, settler);
        } else {
            // UPDATE_CLIENTS: avisa os jogadores, sem atualizar os vizinhos. Assim uma porta pela metade
            // ou uma tocha não "caem" enquanto o resto do prédio ainda não existe.
            level.setBlock(action.pos(), action.state(), Block.UPDATE_CLIENTS);
            SoundType sound = action.state().getSoundType();
            level.playSound(null, action.pos(), sound.getPlaceSound(), SoundSource.BLOCKS,
                    (sound.getVolume() + 1.0f) / 2.0f, sound.getPitch() * 0.8f);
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

    // A obra que ESTE morador deve tocar: a primeira obra da vila dele, se ele for o construtor.
    // Se a vila ainda não tem construtor, ele assume o posto.
    @Nullable
    private ConstructionSite findMySite(ServerLevel level) {
        if (settler.getVillageId() == SettlerEntity.NO_VILLAGE) {
            return null;
        }
        VillageSavedData villages = VillageSavedData.get(level.getServer());
        Village village = villages.findById(settler.getVillageId()).orElse(null);
        if (village == null || village.sites().isEmpty()) {
            return null;
        }
        if (village.builder() == null) {
            villages.setBuilder(village, settler.getUUID()); // vira o construtor da vila
        }
        if (!settler.getUUID().equals(village.builder())) {
            return null; // a vila já tem outro construtor
        }
        return village.sites().get(0);
    }

    // O construtor trabalha de dia; no fim da tarde vai para a reunião e, à noite, dormir.
    private boolean isWorkTime() {
        return !DailySchedule.isGatheringTime(settler.level().getOverworldClockTime());
    }
}
