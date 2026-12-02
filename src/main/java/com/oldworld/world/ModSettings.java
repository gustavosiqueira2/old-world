package com.oldworld.world;

import com.oldworld.core.village.Village;
import com.oldworld.debug.VillageDebug;
import com.oldworld.network.ModSettingsPayload;
import com.oldworld.network.RequestModSettingsPayload;
import com.oldworld.network.SetModSettingPayload;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;
import java.util.Optional;

// CONFIGURAÇÕES liga/desliga do mod, lado SERVIDOR. São as mesmas dos comandos (a tela de configurações e o
// comando chamam os mesmos métodos daqui):
//  - "debug"          /village debug true|false        (por jogador; não salvo)
//  - "instant_build"  /village instantbuild true|false (do mundo todo; salvo no arquivo das vilas)
//  - "auto_build"     /village autobuild true|false    (da vila onde o jogador está; salvo na vila)
// Para uma configuração nova: um id aqui (em settingsFor e em set) e as traduções settings.oldworld.<id>
// e settings.oldworld.<id>.info no ModLanguageProvider.
public final class ModSettings {
    private ModSettings() {
    }

    public static final String DEBUG = "debug";
    public static final String INSTANT_BUILD = "instant_build";
    public static final String AUTO_BUILD = "auto_build";

    public static void initialize() {
        PayloadTypeRegistry.serverboundPlay().register(RequestModSettingsPayload.TYPE, RequestModSettingsPayload.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(SetModSettingPayload.TYPE, SetModSettingPayload.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(ModSettingsPayload.TYPE, ModSettingsPayload.STREAM_CODEC);

        ServerPlayNetworking.registerGlobalReceiver(RequestModSettingsPayload.TYPE, (payload, context) ->
                ServerPlayNetworking.send(context.player(), settingsFor(context.player())));
        ServerPlayNetworking.registerGlobalReceiver(SetModSettingPayload.TYPE, (payload, context) -> {
            set(context.player(), payload.id(), payload.enabled());
            ServerPlayNetworking.send(context.player(), settingsFor(context.player()));
        });
    }

    // O estado de todas as configurações, como este jogador vê (o auto_build é o da vila onde ele está).
    public static ModSettingsPayload settingsFor(ServerPlayer player) {
        MinecraftServer server = player.level().getServer();
        Optional<Village> village = villageOf(player);
        return new ModSettingsPayload(List.of(
                new ModSettingsPayload.Entry(DEBUG, VillageDebug.isEnabled(player), true, ""),
                new ModSettingsPayload.Entry(INSTANT_BUILD, VillageSavedData.get(server).instantBuild(), true, ""),
                new ModSettingsPayload.Entry(AUTO_BUILD, village.map(Village::autoBuild).orElse(false), village.isPresent(),
                        village.map(Village::name).orElse(""))));
    }

    // Liga/desliga pela tela. Devolve false se não deu (id desconhecido ou fora de vila no auto_build).
    public static boolean set(ServerPlayer player, String id, boolean enabled) {
        MinecraftServer server = player.level().getServer();
        switch (id) {
            case DEBUG -> VillageDebug.setEnabled(player, enabled);
            case INSTANT_BUILD -> setInstantBuild(server, enabled);
            case AUTO_BUILD -> {
                Optional<Village> village = villageOf(player);
                if (village.isEmpty()) {
                    return false;
                }
                VillageSavedData.get(server).setAutoBuild(village.get(), enabled);
            }
            default -> {
                return false;
            }
        }
        return true;
    }

    // Construção instantânea (do mundo todo). Ligando, as obras já começadas ficam prontas agora
    // (as da fila, quando tiverem material).
    public static void setInstantBuild(MinecraftServer server, boolean enabled) {
        VillageSavedData villages = VillageSavedData.get(server);
        villages.setInstantBuild(enabled);
        if (enabled) {
            List.copyOf(villages.all()).forEach(village -> VillageWork.schedule(server, village));
        }
    }

    private static Optional<Village> villageOf(ServerPlayer player) {
        BlockPos pos = player.blockPosition();
        return VillageSavedData.get(player.level().getServer())
                .findContaining(player.level().dimension().identifier().toString(), pos.getX(), pos.getZ());
    }
}
