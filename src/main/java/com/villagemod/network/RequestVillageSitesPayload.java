package com.villagemod.network;

import com.villagemod.registry.ModRegistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

// PACOTE DE REDE (cliente -> servidor): "me mande as obras desta vila".
// Mandado ao abrir o painel de construções e, enquanto ele estiver aberto, a cada segundo
// (para a barra de progresso andar). O servidor responde com um VillageSitesPayload.
// villageId = CURRENT (-1) significa "a vila onde o jogador está agora" (usado pelos painéis fixados no HUD).
public record RequestVillageSitesPayload(int villageId) implements CustomPacketPayload {

    public static final int CURRENT = -1;

    public static final Type<RequestVillageSitesPayload> TYPE = new Type<>(ModRegistry.id("request_village_sites"));

    public static final StreamCodec<RegistryFriendlyByteBuf, RequestVillageSitesPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.INT, RequestVillageSitesPayload::villageId, // INT (não VAR_INT): aceita o -1
            RequestVillageSitesPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
