package com.villagemod.content.entity;

import com.villagemod.core.village.DailySchedule;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.phys.Vec3;

import java.util.EnumSet;

// No fim da tarde, os moradores se reúnem no centro da vila (perto do marco) e ficam lá
// até amanhecer. Quem tem cama sai da roda quando escurece: o SleepInBedGoal tem prioridade
// maior e "toma a vez" deste goal.
public class GatherAtCenterGoal extends Goal {

    // Quão perto do marco eles ficam (em blocos). Cada um escolhe um lugar diferente nesse raio,
    // para não ficarem todos empilhados no mesmo bloco.
    private static final int GATHER_SPREAD = 3;
    // Se estiver a mais que isto do lugar escolhido, anda até lá.
    private static final double ARRIVED_DISTANCE_SQR = 1.5 * 1.5;

    private final SettlerEntity settler;
    private BlockPos spot = BlockPos.ZERO;
    private int repathCooldown;

    public GatherAtCenterGoal(SettlerEntity settler) {
        this.settler = settler;
        // Só MOVE: enquanto ele está na roda, os goals de OLHAR (para o jogador, em volta)
        // continuam funcionando, então eles ficam virando a cabeça como numa conversa.
        setFlags(EnumSet.of(Flag.MOVE));
    }

    @Override
    public boolean canUse() {
        // Nunca anda deitado (senão ele "escorrega" pelo chão na pose de dormir).
        return !settler.isSleeping() && settler.getVillageCenter() != null && isGatheringTime();
    }

    @Override
    public boolean canContinueToUse() {
        return canUse();
    }

    @Override
    public void start() {
        // Escolhe um lugar ao lado do marco (nunca em cima dele).
        BlockPos center = settler.getVillageCenter();
        int dx;
        int dz;
        do {
            dx = settler.getRandom().nextInt(-GATHER_SPREAD, GATHER_SPREAD + 1);
            dz = settler.getRandom().nextInt(-GATHER_SPREAD, GATHER_SPREAD + 1);
        } while (dx == 0 && dz == 0);
        spot = center.offset(dx, 0, dz);
        repathCooldown = 0;
    }

    @Override
    public void tick() {
        boolean arrived = settler.position().distanceToSqr(Vec3.atBottomCenterOf(spot)) < ARRIVED_DISTANCE_SQR;
        if (!arrived && settler.getNavigation().isDone() && --repathCooldown <= 0) {
            // Ainda longe e parado: pede (de novo) o caminho. Repete a cada 2 segundos,
            // porque outro morador pode estar bloqueando o caminho.
            settler.getNavigation().moveTo(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5, 1.0);
            repathCooldown = adjustedTickDelay(40);
        }
    }

    @Override
    public void stop() {
        settler.getNavigation().stop();
    }

    private boolean isGatheringTime() {
        // getOverworldClockTime: a hora do dia (no Minecraft 26 o tempo é controlado por "relógios").
        return DailySchedule.isGatheringTime(settler.level().getOverworldClockTime());
    }
}
