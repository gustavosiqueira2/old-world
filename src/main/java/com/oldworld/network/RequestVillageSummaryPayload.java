package com.oldworld.network;

import com.oldworld.registry.ModRegistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

// PACOTE DE REDE (cliente -> servidor): "me mande o resumo (nome, workforce, necessidades) desta vila".
// villageId = CURRENT (-1) significa "a vila onde o jogador está agora". O cliente pede isso a cada
// segundo, para o painel da vila aparecer ao entrar numa vila e sumir ao sair.
public record RequestVillageSummaryPayload(int villageId) implements CustomPacketPayload {

    public static final int CURRENT = -1;

    public static final Type<RequestVillageSummaryPayload> TYPE = new Type<>(ModRegistry.id("request_village_summary"));

    public static final StreamCodec<RegistryFriendlyByteBuf, RequestVillageSummaryPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.INT, RequestVillageSummaryPayload::villageId, // INT (não VAR_INT): aceita o -1
            RequestVillageSummaryPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
