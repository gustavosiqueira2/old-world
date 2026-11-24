package com.villagemod.world;

import java.util.UUID;
import net.minecraft.world.entity.Entity;
import com.villagemod.content.entity.SettlerEntity;
import com.villagemod.core.need.DailyMeal;
import com.villagemod.core.need.NeedReport;
import com.villagemod.core.need.NeedType;
import com.villagemod.core.village.DailySchedule;
import com.villagemod.core.village.Village;
import com.villagemod.registry.ModTags;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

// As NECESSIDADES da vila no mundo (H5.1): a refeição do dia e o estado de cada necessidade.
//
// REFEIÇÃO: uma vez por dia, na hora da reunião (DailySchedule.GATHER_START), cada morador come
// 1 comida tirada dos baús da vila. Quem não comeu fica "com fome" (Village.hungryDays).
// Para não comer duas vezes no mesmo dia, a vila guarda o número do dia da última refeição.
public final class VillageNeeds {
    private VillageNeeds() {
    }

    private static final int INTERVAL = 20; // confere a hora a cada segundo
    // O aviso de fome vai para quem está até esta distância além do raio da vila.
    private static final int NEARBY_MESSAGE_RANGE = 64;

    public static void initialize() {
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (server.getTickCount() % INTERVAL == 0) {
                for (Village village : VillageSavedData.get(server).all()) {
                    tick(server, village);
                }
            }
        });
    }

    // ---- Comida ----

    // O item é comida que a vila come? (a lista fica na tag villagemod:village_food)
    public static boolean isFood(ItemStack stack) {
        return stack.is(ModTags.VILLAGE_FOOD);
    }

    public static boolean isFood(String itemId) {
        Identifier id = Identifier.tryParse(itemId);
        return id != null && BuiltInRegistries.ITEM.containsKey(id)
                && isFood(new ItemStack(BuiltInRegistries.ITEM.getValue(id)));
    }

    // ---- Estado das necessidades ----

    // Como está cada necessidade da vila. Usa a CÓPIA dos baús (VillageChestScanner), então funciona
    // mesmo com a vila longe do jogador.
    public static List<NeedReport> reports(Village village) {
        List<NeedReport> reports = new ArrayList<>();
        for (NeedType type : NeedType.values()) {
            reports.add(report(village, type));
        }
        return reports;
    }

    public static NeedReport report(Village village, NeedType type) {
        return switch (type) {
            case FOOD -> {
                int supply = 0;
                for (Map.Entry<String, Integer> entry : village.totalItems().entrySet()) {
                    if (isFood(entry.getKey())) {
                        supply += entry.getValue();
                    }
                }
                yield new NeedReport(type, supply, village.residents().size() * DailyMeal.FOOD_PER_RESIDENT);
            }
        };
    }

    // "para 3 dias", "para 1 dia", "menos de 1 dia"; sem ninguém para consumir, "ninguém precisa".
    // (Usado pelo painel Necessidades e pelo /village info.)
    public static Component daysText(NeedReport report) {
        if (report.perDay() <= 0) {
            return Component.translatable("need_days.villagemod.none");
        }
        int days = report.days();
        if (days == 0) {
            return Component.translatable("need_days.villagemod.less");
        }
        return days == 1
                ? Component.translatable("need_days.villagemod.one")
                : Component.translatable("need_days.villagemod.many", days);
    }

    // ---- Refeição do dia ----

    private static void tick(MinecraftServer server, Village village) {
        ServerLevel level = VillageWork.levelOf(server, village);
        if (level == null) {
            return;
        }
        // Tempo do mundo -> número do dia e hora do dia (0 a 23999).
        long time = level.getOverworldClockTime();
        long day = Math.floorDiv(time, DailySchedule.TICKS_PER_DAY);
        long hour = Math.floorMod(time, DailySchedule.TICKS_PER_DAY);

        VillageSavedData villages = VillageSavedData.get(server);
        if (village.lastMealDay() < 0) {
            // Vila nova (ou de antes da H5.1): o primeiro dia é por conta da casa. A primeira refeição
            // é amanhã, assim ninguém fica com fome logo que a vila é fundada com o baú vazio.
            villages.setLastMealDay(village, day);
            return;
        }
        // "!=" e não ">": se alguém voltar o tempo (/time set), a vila come de novo na reunião.
        if (day == village.lastMealDay() || hour < DailySchedule.GATHER_START) {
            return;
        }
        // Só com o centro da vila carregado (perto de um jogador): os baús de verdade precisam estar
        // carregados para tirar a comida. Se ninguém está perto, a refeição espera o jogador chegar.
        // (A simulação de vilas longe do jogador é o épico 7.)
        if (!level.isLoaded(new BlockPos(village.x(), village.y(), village.z()))) {
            return;
        }
        serveMeal(level, village, day);
    }

    // Depois de quantos dias SEGUIDOS sem comer o morador vai embora (H5.6).
    public static final int LEAVE_AFTER_HUNGRY_DAYS = 3;

    // Quem passou LEAVE_AFTER_HUNGRY_DAYS dias sem comer vai embora da vila (e o chat avisa quem está perto).
    private static void leaveIfStarving(ServerLevel level, Village village) {
        VillageSavedData villages = VillageSavedData.get(level.getServer());
        List<UUID> leaving = village.hungryDays().entrySet().stream()
                .filter(entry -> entry.getValue() >= LEAVE_AFTER_HUNGRY_DAYS)
                .map(Map.Entry::getKey)
                .toList();
        for (UUID resident : leaving) {
            Entity entity = level.getEntity(resident);
            // Sem a entidade carregada, ela descobre sozinha que saiu da vila (SettlerEntity.tick).
            Component name = entity != null ? entity.getName() : Component.translatable("message.villagemod.someone");
            villages.removeResident(resident);
            if (entity instanceof SettlerEntity settler) {
                settler.leaveForever();
            }
            sendNearby(level, village, Component.translatable("message.villagemod.settler_left_hungry",
                    name, village.name(), LEAVE_AFTER_HUNGRY_DAYS));
        }
    }

    // Manda a mensagem só para quem está PERTO da vila (dentro do raio + 64 blocos).
    public static void sendNearby(ServerLevel level, Village village, Component message) {
        double range = village.radius() + NEARBY_MESSAGE_RANGE;
        level.players().stream()
                .filter(player -> player.distanceToSqr(village.x() + 0.5, player.getY(), village.z() + 0.5) <= range * range)
                .forEach(player -> player.sendSystemMessage(message));
    }

    // Serve a refeição AGORA: conta a comida dos baús, decide quem come, tira os itens e
    // guarda quem ficou com fome.
    public static DailyMeal.Result serveMeal(ServerLevel level, Village village, long day) {
        MinecraftServer server = level.getServer();
        int available = VillageChests.count(level, village, VillageNeeds::isFood);
        DailyMeal.Result result = DailyMeal.serve(village.residents(), village.hungryDays(), available);
        VillageChests.takeMatching(level, village, VillageNeeds::isFood,
                result.fed().size() * DailyMeal.FOOD_PER_RESIDENT);
        VillageSavedData.get(server).recordMeal(village, result.fed(), result.hungry(), day);
        VillageChestScanner.scan(server, village); // atualiza a cópia dos baús (o painel mostra na hora)

        if (!result.hungry().isEmpty()) {
            Component message = Component.translatable("message.villagemod.village_hungry",
                    village.name(), result.hungry().size(), village.residents().size());
            // Só para quem está PERTO da vila (dentro do raio + 64 blocos): antes ia para todos os
            // jogadores da dimensão, e o aviso de uma vila distante parecia ser da vila onde o jogador estava.
            double range = village.radius() + NEARBY_MESSAGE_RANGE;
            level.players().stream()
                    .filter(player -> player.distanceToSqr(village.x() + 0.5, player.getY(), village.z() + 0.5) <= range * range)
                    .forEach(player -> player.sendSystemMessage(message));
        }
        leaveIfStarving(level, village); // depois do aviso de fome, para a conta "X de Y" ficar certa
        return result;
    }
}
