package com.villagemod.content.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.level.block.AbstractBedBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.EnumSet;

// Objetivo (goal) de IA: à noite, ir até a própria cama e dormir. De manhã, levantar.
//
// Como um goal funciona (o GoalSelector chama estes métodos sozinho):
//   canUse()            -> "posso começar agora?"         (checado de tempos em tempos)
//   start()             -> roda uma vez ao começar
//   tick()              -> roda a cada tick enquanto o goal está ativo (20 vezes por segundo)
//   canContinueToUse()  -> "devo continuar?"              (se false, o goal para)
//   stop()              -> roda uma vez ao parar
public class SleepInBedGoal extends Goal {

    // Distância (ao quadrado) da cama em que ele já consegue deitar: 2,5 blocos.
    // Comparar distâncias ao quadrado evita calcular raiz quadrada, que é mais lento.
    private static final double SLEEP_DISTANCE_SQR = 2.5 * 2.5;

    private final SettlerEntity settler;
    private int repathCooldown;

    public SleepInBedGoal(SettlerEntity settler) {
        this.settler = settler;
        // Flags dizem o que este goal "ocupa". Enquanto ele roda, goals de prioridade menor
        // que também usam MOVE ou LOOK ficam parados (ele não passeia nem olha em volta dormindo).
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP));
    }

    @Override
    public boolean canUse() {
        BlockPos bed = settler.getBedPos();
        // "isSleepingIn": o mundo foi reaberto com ele JÁ deitado nesta cama. O jogo salva a pose e a
        // cama ocupada, mas não salva os goals; sem esta checagem, a cama parecia "ocupada" (por ele
        // mesmo!), o goal não voltava, e outros goals arrastavam ele deitado pelo chão.
        return isNight() && bed != null && (isBedFree(bed) || isSleepingIn(bed));
    }

    @Override
    public boolean canContinueToUse() {
        // Continua enquanto for noite e a cama existir. (Aqui não checamos "livre",
        // porque depois que ele deita a cama fica ocupada... por ele mesmo.)
        return isNight() && settler.getBedPos() != null && isBed(settler.getBedPos());
    }

    @Override
    public void start() {
        repathCooldown = 0;
    }

    @Override
    public void tick() {
        BlockPos bed = settler.getBedPos();
        if (bed == null || settler.isSleeping()) {
            return; // já está dormindo: não faz nada até amanhecer
        }

        if (settler.position().distanceToSqr(Vec3.atBottomCenterOf(bed)) < SLEEP_DISTANCE_SQR) {
            // Chegou: para de andar e deita. startSleeping é do próprio jogo: coloca o mob na pose
            // de dormir em cima da cama e marca a cama como ocupada.
            settler.getNavigation().stop();
            settler.startSleeping(bed);
        } else if (--repathCooldown <= 0) {
            // Ainda longe: pede ao pathfinding um caminho até a cama.
            // Refaz o caminho a cada 2 segundos, caso algo tenha mudado no caminho.
            settler.getNavigation().moveTo(bed.getX() + 0.5, bed.getY(), bed.getZ() + 0.5, 1.0);
            repathCooldown = adjustedTickDelay(40);
        }
    }

    @Override
    public void stop() {
        // Amanheceu (ou ele levou um susto, ou a cama sumiu): levanta.
        if (settler.isSleeping()) {
            settler.stopSleeping();
        }
        settler.getNavigation().stop();
    }

    // tick() a cada tick do jogo (e não de 2 em 2), para ele não passar direto pela cama.
    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    private boolean isNight() {
        return settler.level().isDarkOutside();
    }

    private boolean isBed(BlockPos pos) {
        return settler.level().getBlockState(pos).getBlock() instanceof AbstractBedBlock;
    }

    // Ele já está deitado nesta cama?
    private boolean isSleepingIn(BlockPos bed) {
        return settler.isSleeping() && settler.getSleepingPos().map(bed::equals).orElse(false);
    }

    // A cama existe e ninguém está deitado nela.
    private boolean isBedFree(BlockPos pos) {
        BlockState state = settler.level().getBlockState(pos);
        return state.getBlock() instanceof AbstractBedBlock && !state.getValue(AbstractBedBlock.OCCUPIED);
    }
}
