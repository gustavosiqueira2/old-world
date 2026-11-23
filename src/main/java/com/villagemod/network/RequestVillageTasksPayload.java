package com.villagemod.network;

import com.villagemod.registry.ModRegistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

// PACOTE DE REDE (cliente -> servidor): "me mande o quadro de tarefas desta vila".
// Mandado a cada segundo enquanto o painel de tarefas estiver visível. O servidor responde com
// um VillageTasksPayload.
// villageId = CURRENT (-1) significa "a vila onde o jogador está agora" (usado pelos painéis fixados no HUD).
public record RequestVillageTasksPayload(int villageId) implements CustomPacketPayload {

    public static final int CURRENT = -1;

    public static final Type<RequestVillageTasksPayload> TYPE = new Type<>(ModRegistry.id("request_village_tasks"));

    public static final StreamCodec<RegistryFriendlyByteBuf, RequestVillageTasksPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.INT, RequestVillageTasksPayload::villageId, // INT (não VAR_INT): aceita o -1
            RequestVillageTasksPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
