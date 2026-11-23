package com.villagemod.content.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.EnumSet;

// Passeio DENTRO da vila.
//
// Por que não usar o passeio do Minecraft (RandomStrollGoal)? Ele sorteia destinos a até
// 10 blocos de onde o mob ESTÁ, e a restrição de "casa" dele é fraca: perto da borda, os
// moradores iam escapando aos poucos. Aqui o destino é sorteado DENTRO do círculo da vila,
// então é impossível escolher um ponto fora.
public class VillageStrollGoal extends Goal {

    // Usa só 85% do raio, para não ficar batendo na borda.
    private static final double RADIUS_FRACTION = 0.85;
    // Em média, começa um passeio a cada 120 ticks (6 segundos) parado.
    private static final int AVERAGE_IDLE_TICKS = 120;

    private final SettlerEntity settler;

    public VillageStrollGoal(SettlerEntity settler) {
        this.settler = settler;
        setFlags(EnumSet.of(Flag.MOVE));
    }

    @Override
    public boolean canUse() {
        BlockPos center = settler.getVillageCenter();
        if (center == null || settler.isSleeping()) { // sem vila, ou deitado: não passeia
            return false; // sem vila: quem passeia é o passeio normal
        }
        // Sorteio: na maioria das checagens, ele continua parado (como as pessoas fazem).
        if (settler.getRandom().nextInt(reducedTickDelay(AVERAGE_IDLE_TICKS)) != 0) {
            return false;
        }

        // Ponto aleatório dentro do círculo. A raiz quadrada (sqrt) espalha os pontos por igual;
        // sem ela, eles ficariam amontoados perto do centro.
        double angle = settler.getRandom().nextDouble() * 2 * Math.PI;
        double distance = Math.sqrt(settler.getRandom().nextDouble()) * settler.getVillageRadius() * RADIUS_FRACTION;
        int x = center.getX() + (int) Math.round(Math.cos(angle) * distance);
        int z = center.getZ() + (int) Math.round(Math.sin(angle) * distance);

        // Não tenta andar até um pedaço do mundo que não está carregado.
        if (!settler.level().hasChunkAt(new BlockPos(x, center.getY(), z))) {
            return false;
        }
        int y = settler.level().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);

        // moveTo devolve false se o pathfinding não achou caminho; aí ele tenta de novo depois.
        return settler.getNavigation().moveTo(x + 0.5, y, z + 0.5, 1.0);
    }

    @Override
    public boolean canContinueToUse() {
        return !settler.getNavigation().isDone(); // continua até chegar (ou desistir do caminho)
    }

    @Override
    public void stop() {
        settler.getNavigation().stop();
    }
}
