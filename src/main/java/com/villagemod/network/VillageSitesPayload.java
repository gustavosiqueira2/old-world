package com.villagemod.network;

import com.villagemod.registry.ModRegistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

// PACOTE DE REDE (servidor -> cliente): as obras de uma vila, para o painel de construções.
//   builderName           -> nome do construtor da vila ("" se a vila não tem ou ele não está carregado)
//   builderKind/Variant   -> tipo ("man", "woman", "child") e textura dele, para desenhar o ROSTO no painel
//   status                -> o que ele está fazendo na obra atual: "clearing", "fetching", "building", "waiting"
//   missing               -> o que falta nos baús para continuar: {"minecraft:oak_planks": 20}
//   materials             -> TODOS os materiais que a obra atual ainda vai gastar, e quanto a vila tem de cada
//   sites                 -> as obras, em ordem: a primeira é a que está em andamento, as outras estão na fila
// (villageId = -1 quando o cliente pediu "a vila onde estou" e o jogador não está em nenhuma.)
public record VillageSitesPayload(int villageId, String villageName, String builderName, String builderKind, int builderVariant,
                                  String status, Map<String, Integer> missing, List<MaterialInfo> materials,
                                  List<SiteInfo> sites)
        implements CustomPacketPayload {

    // Um material da obra: o item, quantos ainda faltam colocar na obra ("remaining") e quantos
    // a vila tem ("available" = baús da vila + o que o construtor já está carregando).
    public record MaterialInfo(String item, int remaining, int available) {

        public static final StreamCodec<RegistryFriendlyByteBuf, MaterialInfo> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, MaterialInfo::item,
                ByteBufCodecs.VAR_INT, MaterialInfo::remaining,
                ByteBufCodecs.VAR_INT, MaterialInfo::available,
                MaterialInfo::new);

        public boolean enough() {
            return available >= remaining;
        }
    }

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

    // Resposta "você não está em nenhuma vila".
    public static VillageSitesPayload none() {
        return new VillageSitesPayload(-1, "", "", "", 0, "", Map.of(), List.of(), List.of());
    }

    public static final StreamCodec<RegistryFriendlyByteBuf, VillageSitesPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.INT, VillageSitesPayload::villageId,
            ByteBufCodecs.STRING_UTF8, VillageSitesPayload::villageName,
            ByteBufCodecs.STRING_UTF8, VillageSitesPayload::builderName,
            ByteBufCodecs.STRING_UTF8, VillageSitesPayload::builderKind,
            ByteBufCodecs.VAR_INT, VillageSitesPayload::builderVariant,
            ByteBufCodecs.STRING_UTF8, VillageSitesPayload::status,
            ByteBufCodecs.map(LinkedHashMap::new, ByteBufCodecs.STRING_UTF8, ByteBufCodecs.VAR_INT), VillageSitesPayload::missing,
            MaterialInfo.STREAM_CODEC.apply(ByteBufCodecs.list()), VillageSitesPayload::materials,
            SiteInfo.STREAM_CODEC.apply(ByteBufCodecs.list()), VillageSitesPayload::sites,
            VillageSitesPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
