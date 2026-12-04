package com.oldworld.network;

import com.oldworld.registry.ModRegistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.List;

// PACOTE DE REDE (servidor -> cliente): o ALCANCE pelas ruas da construção selecionada (o mercado), para a
// visão desenhar a linha verde -> amarelo -> vermelho. Vai junto com o BuildingInfoPayload, só para plantas
// com "reach" (Blueprint.reach).
//   buildingId, site -> de qual construção é (o cliente confere se ainda é a selecionada)
//   reach            -> o alcance, em blocos de rua (a cor chega no vermelho nesta distância)
//   cells            -> cada bloco da linha alcançado: x, z e a distância andada até ele (0 = na porta)
//   affected         -> as construções que recebem o efeito (as casas no alcance): ganham o "+" em cima
public record BuildingReachPayload(int villageId, int buildingId, boolean site, int reach, List<Cell> cells,
                                   List<Target> affected)
        implements CustomPacketPayload {

    public record Cell(int x, int z, int distance) {
        public static final StreamCodec<RegistryFriendlyByteBuf, Cell> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.INT, Cell::x,
                ByteBufCodecs.INT, Cell::z,
                ByteBufCodecs.VAR_INT, Cell::distance,
                Cell::new);
    }

    // Uma construção afetada: pelo número, e se é a obra (site) ou o prédio pronto.
    public record Target(int buildingId, boolean site) {
        public static final StreamCodec<RegistryFriendlyByteBuf, Target> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Target::buildingId,
                ByteBufCodecs.BOOL, Target::site,
                Target::new);
    }

    public static final Type<BuildingReachPayload> TYPE = new Type<>(ModRegistry.id("building_reach"));

    public static final StreamCodec<RegistryFriendlyByteBuf, BuildingReachPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, BuildingReachPayload::villageId,
            ByteBufCodecs.VAR_INT, BuildingReachPayload::buildingId,
            ByteBufCodecs.BOOL, BuildingReachPayload::site,
            ByteBufCodecs.VAR_INT, BuildingReachPayload::reach,
            Cell.STREAM_CODEC.apply(ByteBufCodecs.list()), BuildingReachPayload::cells,
            Target.STREAM_CODEC.apply(ByteBufCodecs.list()), BuildingReachPayload::affected,
            BuildingReachPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
