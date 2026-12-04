package com.oldworld.world;

import com.oldworld.core.construction.Blueprint;
import com.oldworld.core.construction.BlueprintLibrary;
import com.oldworld.core.construction.Building;
import com.oldworld.core.construction.BuildingCategory;
import com.oldworld.core.village.Village;
import com.oldworld.network.OpenVillageViewPayload;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;

import java.util.Optional;

// O CENTRO DA VILA faz o papel que era do Marco da Vila (o marco some depois de fundar): clique direito com a
// MÃO VAZIA em qualquer bloco do centro abre a visão isométrica da vila.
//
// Usa o evento UseBlockCallback da Fabric API (roda quando um jogador clica com o botão direito num bloco),
// assim não precisa de um bloco especial: o centro é feito de blocos normais (arenito, areia...).
// Só o SERVIDOR sabe onde ficam os prédios das vilas; o cliente manda o clique para ele de qualquer jeito.
public final class VillageCenter {
    private VillageCenter() {
    }

    public static void initialize() {
        UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
            // Só a mão principal, vazia, e só no servidor (no cliente: PASS, o jogo segue e avisa o servidor).
            if (!(level instanceof ServerLevel serverLevel) || !(player instanceof ServerPlayer serverPlayer)
                    || hand != InteractionHand.MAIN_HAND || !player.getMainHandItem().isEmpty() || player.isSpectator()) {
                return InteractionResult.PASS;
            }
            Optional<Village> village = villageWithCenterAt(serverLevel, hit.getBlockPos());
            if (village.isEmpty()) {
                return InteractionResult.PASS; // não é bloco de centro: clique normal
            }
            ServerPlayNetworking.send(serverPlayer, OpenVillageViewPayload.of(village.get()));
            return InteractionResult.SUCCESS;
        });
    }

    // A vila cujo CENTRO (prédio pronto da categoria CENTER) tem este bloco dentro da caixa dele.
    public static Optional<Village> villageWithCenterAt(ServerLevel level, BlockPos pos) {
        MinecraftServer server = level.getServer();
        String dimension = level.dimension().identifier().toString();
        for (Village village : VillageSavedData.get(server).all()) {
            if (!village.dimension().equals(dimension)) {
                continue;
            }
            for (Building building : village.buildings()) {
                if (isCenter(building) && inside(server, building, pos)) {
                    return Optional.of(village);
                }
            }
        }
        return Optional.empty();
    }

    private static boolean isCenter(Building building) {
        return BlueprintLibrary.get(building.blueprintId()).map(Blueprint::category)
                .map(category -> category == BuildingCategory.CENTER).orElse(false);
    }

    // O bloco está na caixa do prédio (canto + tamanho da planta girada)?
    private static boolean inside(MinecraftServer server, Building building, BlockPos pos) {
        Optional<ConstructionPlans.Plan> plan = ConstructionPlans.get(server, building.blueprintId(), building.rotation());
        if (plan.isEmpty()) {
            return false;
        }
        Vec3i size = plan.get().size();
        int dx = pos.getX() - building.origin().x();
        int dy = pos.getY() - building.origin().y();
        int dz = pos.getZ() - building.origin().z();
        return dx >= 0 && dy >= 0 && dz >= 0 && dx < size.getX() && dy < size.getY() && dz < size.getZ();
    }
}
