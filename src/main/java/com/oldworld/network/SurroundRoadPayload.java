package com.oldworld.network;

import com.oldworld.registry.ModRegistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

// PACOTE DE REDE (cliente -> servidor): "cerque de rua a construção neste lugar" (duplo clique no modo Ruas).
// (x, z) = o bloco embaixo do mouse. O servidor acha a construção ali e as que estão COLADAS nela (um bloco só)
// e faz as ruas retas em volta (Roads.surround).
public record SurroundRoadPayload(int villageId, int x, int z) implements CustomPacketPayload {

    public static final Type<SurroundRoadPayload> TYPE = new Type<>(ModRegistry.id("surround_road"));

    public static final StreamCodec<RegistryFriendlyByteBuf, SurroundRoadPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, SurroundRoadPayload::villageId,
            ByteBufCodecs.INT, SurroundRoadPayload::x,
            ByteBufCodecs.INT, SurroundRoadPayload::z,
            SurroundRoadPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
