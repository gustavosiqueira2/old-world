package com.villagemod.network;

import com.villagemod.registry.ModRegistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.List;

// PACOTE DE REDE (servidor -> cliente): o resumo de uma vila, para o painel da vila
// (canto superior esquerdo): o nome e quantos adultos e crianças moram nela.
// Leva também as NECESSIDADES (H5.1), para o painel Necessidades: são poucos números, e este
// pacote já é pedido a cada segundo, então não precisa de um pacote só para elas.
// villageId = -1 quando o cliente pediu "a vila onde estou" e o jogador não está em nenhuma.
public record VillageSummaryPayload(int villageId, String villageName, int adults, int children, List<NeedInfo> needs)
        implements CustomPacketPayload {

    // Uma necessidade: o id ("food"), quanto tem no estoque e quanto a vila gasta por dia.
    // O cliente calcula os dias e o estado com o NeedReport do core (a mesma conta do servidor).
    // H5.6: "balance" = saldo por dia (produzido - gasto), que diz quantos moradores ainda cabem.
    // NO_BALANCE = esta necessidade não tem saldo calculado.
    public record NeedInfo(String need, int supply, int perDay, int balance) {

        public static final int NO_BALANCE = Integer.MIN_VALUE;

        public static final StreamCodec<RegistryFriendlyByteBuf, NeedInfo> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, NeedInfo::need,
                ByteBufCodecs.VAR_INT, NeedInfo::supply,
                ByteBufCodecs.VAR_INT, NeedInfo::perDay,
                ByteBufCodecs.INT, NeedInfo::balance,
                NeedInfo::new);
    }

    public static final Type<VillageSummaryPayload> TYPE = new Type<>(ModRegistry.id("village_summary"));

    public static final StreamCodec<RegistryFriendlyByteBuf, VillageSummaryPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.INT, VillageSummaryPayload::villageId,
            ByteBufCodecs.STRING_UTF8, VillageSummaryPayload::villageName,
            ByteBufCodecs.VAR_INT, VillageSummaryPayload::adults,
            ByteBufCodecs.VAR_INT, VillageSummaryPayload::children,
            NeedInfo.STREAM_CODEC.apply(ByteBufCodecs.list()), VillageSummaryPayload::needs,
            VillageSummaryPayload::new);

    public static VillageSummaryPayload none() {
        return new VillageSummaryPayload(-1, "", 0, 0, List.of());
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
