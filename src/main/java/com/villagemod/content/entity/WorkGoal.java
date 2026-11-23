package com.villagemod.content.entity;

import com.villagemod.core.construction.Building;
import com.villagemod.core.construction.Workplace;
import com.villagemod.core.village.DailySchedule;
import com.villagemod.core.village.Village;
import com.villagemod.world.VillageSavedData;
import com.villagemod.world.Workplaces;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.EnumSet;

// IA do TRABALHADOR (H5.2). De dia, quem ganhou uma vaga num local de trabalho (Village.taskOf
// = a chave "work:..." do prédio) anda até o POSTO (ex.: o Forno de Pão) e fica lá trabalhando,
// com o item do ofício na mão. Enquanto ele está no posto, o local produz (veja Workplaces.tick).
//
// Se ele perde a vaga (dormiu, foi para uma tarefa mais urgente...), o canUse/canContinueToUse
// deixa de valer e o goal para; o distribuidor (VillageWork) já pôs outro morador no lugar.
public class WorkGoal extends Goal {

    // Chegou: está a menos de 1 bloco (na horizontal) do lugar em pé na frente do posto.
    private static final double REACH = 0.8;
    // Se não chegar em 20 segundos (caminho bloqueado), trabalha de onde estiver, para a
    // produção não travar para sempre.
    private static final int STUCK_TICKS = 400;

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
    private int repathCooldown;
    private int ticksWithoutReach;
    private int swingCooldown;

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
        // O item do ofício na mão (ex.: pão para o padeiro).
        if (workplace != null && !workplace.tool().isEmpty()) {
            BuiltInRegistries.ITEM.getOptional(Identifier.parse(workplace.tool()))
                    .ifPresent(tool -> settler.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(tool)));
        }
    }

    @Override
    public void stop() {
        settler.setAtWorkstation(false);
        settler.getNavigation().stop();
        settler.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        building = null;
        workplace = null;
        post = null;
        spot = null;
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void tick() {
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
            if (--swingCooldown <= 0) {
                settler.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
                swingCooldown = 30 + settler.getRandom().nextInt(30);
            }
            return;
        }
        // A caminho do posto.
        settler.setAtWorkstation(false);
        ticksWithoutReach++;
        if (--repathCooldown <= 0 || settler.getNavigation().isDone()) {
            // Precisão 0: o caminho vai até o bloco EXATO (o moveTo(x, y, z) aceita parar a 1 bloco
            // do destino, e aí ele ficava ao lado do lugar certo, sem nunca "chegar").
            Path path = settler.getNavigation().createPath(spot, 0);
            settler.getNavigation().moveTo(path, 1.0);
            repathCooldown = 20;
        }
    }

    // Procura a vaga deste morador no quadro de tarefas. Guarda o prédio, o local e o posto.
    // Devolve false se ele não tem vaga num local de trabalho (ou não pode trabalhar agora).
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
        }
        building = found;
        workplace = foundWorkplace;
        return true;
    }
}
