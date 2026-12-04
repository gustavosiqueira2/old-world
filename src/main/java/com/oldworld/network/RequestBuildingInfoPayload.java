package com.oldworld.network;

import com.oldworld.registry.ModRegistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

// PACOTE DE REDE (cliente -> servidor): "me mande tudo sobre ESTA construção". A construção é achada pelo
// NÚMERO de identidade (Building.id) e se é a obra (site) ou o prédio pronto: assim continua a mesma mesmo
// quando a planta muda (pincel, melhoria). O cliente pede a cada segundo enquanto o painel está aberto.
public record RequestBuildingInfoPayload(int villageId, int buildingId, boolean site) implements CustomPacketPayload {

    public static final Type<RequestBuildingInfoPayload> TYPE = new Type<>(ModRegistry.id("request_building_info"));

    public static final StreamCodec<RegistryFriendlyByteBuf, RequestBuildingInfoPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.INT, RequestBuildingInfoPayload::villageId,
            ByteBufCodecs.VAR_INT, RequestBuildingInfoPayload::buildingId,
            ByteBufCodecs.BOOL, RequestBuildingInfoPayload::site,
            RequestBuildingInfoPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
