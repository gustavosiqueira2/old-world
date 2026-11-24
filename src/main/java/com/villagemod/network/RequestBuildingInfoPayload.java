package com.villagemod.network;

import com.villagemod.registry.ModRegistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

// PACOTE DE REDE (cliente -> servidor): "me mande tudo sobre ESTA construção" (a planta e o canto
// identificam a construção). O cliente pede a cada segundo enquanto o painel está aberto.
public record RequestBuildingInfoPayload(int villageId, String blueprintId, int x, int y, int z)
        implements CustomPacketPayload {

    public static final Type<RequestBuildingInfoPayload> TYPE = new Type<>(ModRegistry.id("request_building_info"));

    public static final StreamCodec<RegistryFriendlyByteBuf, RequestBuildingInfoPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.INT, RequestBuildingInfoPayload::villageId,
            ByteBufCodecs.STRING_UTF8, RequestBuildingInfoPayload::blueprintId,
            ByteBufCodecs.INT, RequestBuildingInfoPayload::x,
            ByteBufCodecs.INT, RequestBuildingInfoPayload::y,
            ByteBufCodecs.INT, RequestBuildingInfoPayload::z,
            RequestBuildingInfoPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
