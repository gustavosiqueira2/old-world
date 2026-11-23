package com.villagemod.network;

import com.villagemod.registry.ModRegistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

// PACOTE DE REDE (servidor -> cliente): o resumo de uma vila, para o painel da vila
// (canto superior esquerdo): o nome e quantos adultos e crianças moram nela.
// villageId = -1 quando o cliente pediu "a vila onde estou" e o jogador não está em nenhuma.
public record VillageSummaryPayload(int villageId, String villageName, int adults, int children)
        implements CustomPacketPayload {

    public static final Type<VillageSummaryPayload> TYPE = new Type<>(ModRegistry.id("village_summary"));

    public static final StreamCodec<RegistryFriendlyByteBuf, VillageSummaryPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.INT, VillageSummaryPayload::villageId,
            ByteBufCodecs.STRING_UTF8, VillageSummaryPayload::villageName,
            ByteBufCodecs.VAR_INT, VillageSummaryPayload::adults,
            ByteBufCodecs.VAR_INT, VillageSummaryPayload::children,
            VillageSummaryPayload::new);

    public static VillageSummaryPayload none() {
        return new VillageSummaryPayload(-1, "", 0, 0);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
