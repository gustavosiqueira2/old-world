package com.villagemod.world;

import com.villagemod.content.block.VillageMarkerBlock;
import com.villagemod.content.entity.SettlerEntity;
import com.villagemod.core.village.DailySchedule;
import com.villagemod.core.village.SettlerKind;
import com.villagemod.core.village.Village;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

// A vila CRESCE (H5.6): chega um morador novo (adulto) quando
//   - há CAMA LIVRE nos prédios prontos (mais camas que moradores), E
//   - o SALDO de comida por dia cobre mais uma pessoa (FoodBalance >= 1).
// No máximo 1 por dia por vila, só com o centro carregado (perto de um jogador), e de dia.
// O morador novo nasce perto do marco; o VillageBeds dá a cama livre para ele sozinho.
public final class VillageGrowth {
    private VillageGrowth() {
    }

    private static final int INTERVAL = 200; // confere a cada 10 segundos

    // O dia da última chegada de cada vila (id -> dia). Não é salvo: ao reabrir o mundo, no máximo
    // chega 1 a mais naquele dia.
    private static final Map<Integer, Long> lastArrivalDay = new HashMap<>();

    public static void initialize() {
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (server.getTickCount() % INTERVAL == 0) {
                for (Village village : VillageSavedData.get(server).all()) {
                    tryArrival(server, village);
                }
            }
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> lastArrivalDay.clear());
    }

    // O motivo de não chegar ninguém (ou ARRIVED). O teste usa para saber o que aconteceu.
    public enum Result { UNLOADED, NIGHT, ALREADY_TODAY, NO_FREE_BED, NO_FOOD, ARRIVED }

    public static Result tryArrival(MinecraftServer server, Village village) {
        ServerLevel level = VillageWork.levelOf(server, village);
        BlockPos center = new BlockPos(village.x(), village.y(), village.z());
        if (level == null || !level.isLoaded(center)) {
            return Result.UNLOADED;
        }
        long time = level.getOverworldClockTime();
        if (DailySchedule.isGatheringTime(time)) {
            return Result.NIGHT; // ninguém chega de noite
        }
        long day = Math.floorDiv(time, DailySchedule.TICKS_PER_DAY);
        Long last = lastArrivalDay.get(village.id());
        if (last != null && last == day) {
            return Result.ALREADY_TODAY;
        }
        if (VillageBeds.bedsOf(level, village).size() <= village.residents().size()) {
            return Result.NO_FREE_BED;
        }
        if (FoodBalance.of(village).balance() < 1) {
            return Result.NO_FOOD;
        }
        SettlerKind kind = ThreadLocalRandom.current().nextBoolean() ? SettlerKind.MAN : SettlerKind.WOMAN;
        SettlerEntity settler = VillageMarkerBlock.spawnResident(level, village, center, kind);
        if (settler == null) {
            return Result.NO_FREE_BED; // não conseguiu nascer (raro): tenta de novo depois
        }
        lastArrivalDay.put(village.id(), day);
        VillageNeeds.sendNearby(level, village,
                Component.translatable("message.villagemod.settler_arrived", settler.getName(), village.name()));
        VillageWork.schedule(server, village); // já entra no quadro de tarefas
        return Result.ARRIVED;
    }
}
