package com.oldworld.network;

import com.oldworld.registry.ModRegistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

// PACOTE DE REDE (cliente -> servidor): "apague este trecho de rua" (botão do painel do trecho selecionado).
// O trecho vai pelo retângulo dele no chão (minX/minZ inclusos, maxX/maxZ exclusos): é o que o cliente tem
// (o formato do trecho). O servidor acha o trecho igual e apaga (Roads.remove).
public record DeleteRoadPayload(int villageId, int minX, int minZ, int maxX, int maxZ) implements CustomPacketPayload {

    public static final Type<DeleteRoadPayload> TYPE = new Type<>(ModRegistry.id("delete_road"));

    public static final StreamCodec<RegistryFriendlyByteBuf, DeleteRoadPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, DeleteRoadPayload::villageId,
            ByteBufCodecs.INT, DeleteRoadPayload::minX,
            ByteBufCodecs.INT, DeleteRoadPayload::minZ,
            ByteBufCodecs.INT, DeleteRoadPayload::maxX,
            ByteBufCodecs.INT, DeleteRoadPayload::maxZ,
            DeleteRoadPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
