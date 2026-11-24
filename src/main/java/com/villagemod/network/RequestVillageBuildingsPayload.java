package com.villagemod.network;

import com.villagemod.registry.ModRegistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

// PACOTE DE REDE (cliente -> servidor): "me mande o FORMATO das construções desta vila"
// (para a visão isométrica destacar a construção embaixo do mouse).
public record RequestVillageBuildingsPayload(int villageId) implements CustomPacketPayload {

    public static final Type<RequestVillageBuildingsPayload> TYPE = new Type<>(ModRegistry.id("request_village_buildings"));

    public static final StreamCodec<RegistryFriendlyByteBuf, RequestVillageBuildingsPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.INT, RequestVillageBuildingsPayload::villageId,
            RequestVillageBuildingsPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
