package com.oldworld.network;

import com.oldworld.registry.ModRegistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

// PACOTE DE REDE (cliente -> servidor): "uma rua de (x1, z1) até (x2, z2)?" (botão Ruas da visão).
// O cliente manda quando o mouse muda de bloco arrastando e, com confirm = true, ao soltar. O servidor
// deixa a rua reta, confere (Roads.check) e, no confirm, faz a rua na hora.
public record PlaceRoadPayload(int villageId, int x1, int z1, int x2, int z2, boolean confirm)
        implements CustomPacketPayload {

    public static final Type<PlaceRoadPayload> TYPE = new Type<>(ModRegistry.id("place_road"));

    public static final StreamCodec<RegistryFriendlyByteBuf, PlaceRoadPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, PlaceRoadPayload::villageId,
            ByteBufCodecs.INT, PlaceRoadPayload::x1,
            ByteBufCodecs.INT, PlaceRoadPayload::z1,
            ByteBufCodecs.INT, PlaceRoadPayload::x2,
            ByteBufCodecs.INT, PlaceRoadPayload::z2,
            ByteBufCodecs.BOOL, PlaceRoadPayload::confirm,
            PlaceRoadPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
