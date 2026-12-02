package com.oldworld.world;

import com.oldworld.core.need.DailyMeal;
import com.oldworld.core.need.NeedReport;
import com.oldworld.core.need.NeedType;
import com.oldworld.core.village.DailySchedule;
import com.oldworld.core.village.Village;
import com.oldworld.registry.ModTags;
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
// REFEIÇÃO: uma vez por dia, na hora da reunião (DailySchedule.GATHER_START), cada ponto de WORKFORCE
// come 1 comida tirada dos baús da vila. Se faltar, a vila fica "com fome" (Village.hungry) até a
// próxima refeição: a produção e as obras andam na metade da velocidade.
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

    // O item é comida que a vila come? (a lista fica na tag oldworld:village_food)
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
                yield new NeedReport(type, supply, DailyMeal.perDay(village.workforce()));
            }
        };
    }

    // "para 3 dias", "para 1 dia", "menos de 1 dia"; sem ninguém para consumir, "ninguém precisa".
    // (Usado pelo painel Necessidades e pelo /village info.)
    public static Component daysText(NeedReport report) {
        if (report.perDay() <= 0) {
            return Component.translatable("need_days.oldworld.none");
        }
        int days = report.days();
        if (days == 0) {
            return Component.translatable("need_days.oldworld.less");
        }
        return days == 1
                ? Component.translatable("need_days.oldworld.one")
                : Component.translatable("need_days.oldworld.many", days);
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

    // Manda a mensagem só para quem está PERTO da vila (dentro do raio + 64 blocos).
    public static void sendNearby(ServerLevel level, Village village, Component message) {
        double range = village.radius() + NEARBY_MESSAGE_RANGE;
        level.players().stream()
                .filter(player -> player.distanceToSqr(village.x() + 0.5, player.getY(), village.z() + 0.5) <= range * range)
                .forEach(player -> player.sendSystemMessage(message));
    }

    // Serve a refeição AGORA: conta a comida dos baús, o workforce come o que tem, tira os itens e
    // guarda se a vila ficou com fome.
    public static DailyMeal.Result serveMeal(ServerLevel level, Village village, long day) {
        MinecraftServer server = level.getServer();
        int available = VillageChests.count(level, village, VillageNeeds::isFood);
        DailyMeal.Result result = DailyMeal.serve(village.workforce(), available);
        VillageChests.takeMatching(level, village, VillageNeeds::isFood, result.eaten());
        VillageSavedData.get(server).recordMeal(village, result.anyHungry(), day);
        VillageChestScanner.scan(server, village); // atualiza a cópia dos baús (o painel mostra na hora)

        if (result.anyHungry()) {
            // Só para quem está PERTO da vila (dentro do raio + 64 blocos): o aviso de uma vila distante
            // parecia ser da vila onde o jogador estava.
            sendNearby(level, village, Component.translatable("message.oldworld.village_hungry",
                    village.name(), result.hungry(), village.workforce()));
        }
        return result;
    }
}
