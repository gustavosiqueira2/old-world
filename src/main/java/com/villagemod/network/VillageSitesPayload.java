package com.villagemod.network;

import com.villagemod.registry.ModRegistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.List;

// PACOTE DE REDE (servidor -> cliente): as obras de uma vila, para o painel de construções.
//   builderName -> nome do construtor da vila ("" se a vila ainda não tem)
//   sites       -> as obras, em ordem: a primeira é a que está em andamento, as outras estão na fila
public record VillageSitesPayload(int villageId, String builderName, List<SiteInfo> sites) implements CustomPacketPayload {

    // Uma obra: qual planta, onde, e o progresso. A obra tem duas fases (veja ConstructionPlans):
    // primeiro "clearSteps" passos de LIMPEZA, depois "buildSteps" passos de CONSTRUÇÃO.
    public record SiteInfo(String blueprintId, int x, int y, int z, int progress, int clearSteps, int buildSteps) {

        public static final StreamCodec<RegistryFriendlyByteBuf, SiteInfo> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, SiteInfo::blueprintId,
                ByteBufCodecs.INT, SiteInfo::x,
                ByteBufCodecs.INT, SiteInfo::y,
                ByteBufCodecs.INT, SiteInfo::z,
                ByteBufCodecs.VAR_INT, SiteInfo::progress,
                ByteBufCodecs.VAR_INT, SiteInfo::clearSteps,
                ByteBufCodecs.VAR_INT, SiteInfo::buildSteps,
                SiteInfo::new);

        // Ainda está limpando o terreno?
        public boolean clearing() {
            return progress < clearSteps;
        }

        // Porcentagem da fase ATUAL, de 0 a 100. (Antes era do total, mas a limpeza tem muito mais
        // passos que a construção e passa rápido: a barra mostrava 71% com só o piso feito.)
        public int percent() {
            if (clearing()) {
                return clearSteps <= 0 ? 0 : progress * 100 / clearSteps;
            }
            return buildSteps <= 0 ? 100 : Math.min(100, (progress - clearSteps) * 100 / buildSteps);
        }
    }

    public static final Type<VillageSitesPayload> TYPE = new Type<>(ModRegistry.id("village_sites"));

    public static final StreamCodec<RegistryFriendlyByteBuf, VillageSitesPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, VillageSitesPayload::villageId,
            ByteBufCodecs.STRING_UTF8, VillageSitesPayload::builderName,
            SiteInfo.STREAM_CODEC.apply(ByteBufCodecs.list()), VillageSitesPayload::sites,
            VillageSitesPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
