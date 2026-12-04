package com.oldworld.world;

import com.oldworld.core.construction.BlueprintLibrary;
import com.oldworld.core.construction.ConstructionSite;
import com.oldworld.core.village.Village;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;
import java.util.Map;
import java.util.Optional;

// A OBRA ANDA SOZINHA com o WORKFORCE (substitui o antigo construtor que andava até a obra).
// Toda obra que o distribuidor deu 1 de workforce (VillageWork.schedule) faz um passo a cada
// WORK_INTERVAL ticks, no mesmo ritmo do construtor de antes:
//   LIMPAR    -> remove o que está no caminho (com partículas, sem soltar item)
//   CONSTRUIR -> coloca o bloco da planta (ou as duas metades de uma porta/cama juntas), de graça:
//                a obra já pagou o MATERIAL quando começou (VillageWork.startReadySites)
// Com a vila COM FOME, anda na metade da velocidade. Só com a obra carregada (não força carregar
// chunks); longe do jogador a obra espera (a simulação abstrata é um épico futuro).
public final class SiteBuilder {
    private SiteBuilder() {
    }

    // Um passo a cada 8 ticks = 2,5 blocos por segundo (o ritmo do construtor de antes).
    public static final int WORK_INTERVAL = 8;

    public static void initialize() {
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            int tick = server.getTickCount();
            if (tick % WORK_INTERVAL != 0) {
                return;
            }
            // Com fome: só em metade das rodadas (= metade da velocidade).
            boolean evenRound = (tick / WORK_INTERVAL) % 2 == 0;
            for (Village village : List.copyOf(VillageSavedData.get(server).all())) {
                if (village.hungry() && !evenRound) {
                    continue;
                }
                tick(server, village);
            }
        });
    }

    // Um passo em cada obra da vila que tem workforce agora.
    public static void tick(MinecraftServer server, Village village) {
        ServerLevel level = VillageWork.levelOf(server, village);
        if (level == null) {
            return;
        }
        VillageSavedData villages = VillageSavedData.get(server);
        // Cópia: uma obra que acaba sai da lista no meio do laço.
        for (ConstructionSite site : List.copyOf(village.sites())) {
            if (village.workforceOf(site.taskKey()) > 0 && site.started() && !site.isBlocked(level.getGameTime())) {
                step(level, villages, village, site);
            }
        }
    }

    // Faz UM passo da obra (limpar ou colocar). Devolve false se não deu (planta sumida, obra longe).
    public static boolean step(ServerLevel level, VillageSavedData villages, Village village, ConstructionSite site) {
        BlockPos origin = new BlockPos(site.origin().x(), site.origin().y(), site.origin().z());
        if (!level.isLoaded(origin)) {
            return false; // longe do jogador: espera
        }
        Optional<ConstructionPlans.Plan> plan = ConstructionPlans.get(level.getServer(), site.blueprintId(), site.rotation());
        if (plan.isEmpty()) {
            return false; // planta sumiu (data pack removido?): fica parada, sem quebrar nada
        }
        ConstructionPlans.Action action = ConstructionPlans.nextAction(level, villages, site, plan.get());
        if (action == null) {
            finish(level, villages, village, site);
            return true;
        }
        if (action.clearing()) {
            site.setStatus("clearing", Map.of());
            // Quebra com partículas e som, sem soltar item (nem a outra metade de uma cama/porta).
            QuietBlocks.breakBlock(level, action.pos());
            return true;
        }
        site.setStatus("building", Map.of());
        place(level, site, plan.get(), ConstructionPlans.placementGroup(level, site, plan.get(), action));
        return true;
    }

    // COLOCAR: o bloco (ou as duas metades de uma porta/cama, na mesma hora).
    private static void place(ServerLevel level, ConstructionSite site, ConstructionPlans.Plan plan,
                              Map<BlockPos, BlockState> group) {
        // Sem avisar os vizinhos (QuietBlocks): uma tocha não "cai" enquanto a parede dela ainda não existe,
        // e a metade de uma cama não se quebra antes da outra chegar. Com os dados extras (desenho do banner...).
        ConstructionPlans.place(level, site, plan, group);
        BlockPos first = group.keySet().iterator().next();
        SoundType sound = group.get(first).getSoundType();
        level.playSound(null, first, sound.getPlaceSound(), SoundSource.BLOCKS,
                (sound.getVolume() + 1.0f) / 2.0f, sound.getPitch() * 0.8f);
    }

    // A obra acabou: vira prédio pronto (o workforce é recalculado) e avisa os jogadores da dimensão.
    private static void finish(ServerLevel level, VillageSavedData villages, Village village, ConstructionSite site) {
        villages.finishConstruction(village, site);
        // Nome traduzido da planta ("Casa Modular"); se a planta sumiu, mostra o id.
        Component name = BlueprintLibrary.get(site.blueprintId())
                .<Component>map(blueprint -> Component.translatable(blueprint.nameKey()))
                .orElse(Component.literal(site.blueprintId()));
        Component message = Component.translatable("message.oldworld.construction_finished", name, village.name());
        level.players().forEach(player -> player.sendSystemMessage(message));
    }
}
