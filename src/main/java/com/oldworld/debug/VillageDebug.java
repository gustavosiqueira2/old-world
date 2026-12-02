package com.oldworld.debug;

import com.oldworld.world.VillageSavedData;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

// Modo debug das vilas, lado SERVIDOR: lembra quais jogadores ligaram o debug
// e manda para eles a lista de vilas sempre que ela muda.
// (Quem desenha é o cliente: client/debug/VillageDebugRenderer.)
public final class VillageDebug {
    private VillageDebug() {
    }

    // Jogadores com o debug ligado (pelo UUID, o "documento de identidade" único de cada jogador).
    // Não é salvo: ao sair do jogo, o debug desliga.
    private static final Set<UUID> WATCHERS = new HashSet<>();

    public static void initialize() {
        // Avisa o Fabric que este pacote existe e vai do servidor para o cliente ("clientbound").
        PayloadTypeRegistry.clientboundPlay().register(VillageDebugPayload.TYPE, VillageDebugPayload.STREAM_CODEC);

        // Quando o jogador sai, esquece que ele tinha o debug ligado.
        ServerPlayConnectionEvents.DISCONNECT.register((listener, server) -> WATCHERS.remove(listener.getPlayer().getUUID()));
    }

    // Liga ou desliga o debug para um jogador (chamado pelo comando /village debug).
    public static void setEnabled(ServerPlayer player, boolean enabled) {
        if (enabled) {
            WATCHERS.add(player.getUUID());
            send(player, true);
        } else {
            WATCHERS.remove(player.getUUID());
            send(player, false);
        }
    }

    // O debug está ligado para este jogador? (a tela de configurações mostra)
    public static boolean isEnabled(ServerPlayer player) {
        return WATCHERS.contains(player.getUUID());
    }

    // Chame sempre que as vilas mudarem: reenviar a lista para quem está com o debug ligado.
    public static void refresh(MinecraftServer server) {
        for (UUID id : WATCHERS) {
            ServerPlayer player = server.getPlayerList().getPlayer(id);
            if (player != null) {
                send(player, true);
            }
        }
    }

    private static void send(ServerPlayer player, boolean enabled) {
        List<VillageDebugPayload.Entry> entries = enabled
                ? VillageSavedData.get(player.level().getServer()).all().stream().map(VillageDebugPayload.Entry::of).toList()
                : List.of();
        ServerPlayNetworking.send(player, new VillageDebugPayload(enabled, entries));
    }
}
