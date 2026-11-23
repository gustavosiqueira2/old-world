package com.villagemod.network;

import com.villagemod.registry.ModRegistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

// PACOTE DE REDE (cliente -> servidor): "me mande os moradores desta vila e o que cada um está fazendo".
// Mandado a cada segundo enquanto o painel de moradores estiver visível.
// villageId = CURRENT (-1) significa "a vila onde o jogador está agora".
public record RequestVillageResidentsPayload(int villageId) implements CustomPacketPayload {

    public static final int CURRENT = -1;

    public static final Type<RequestVillageResidentsPayload> TYPE = new Type<>(ModRegistry.id("request_village_residents"));

    public static final StreamCodec<RegistryFriendlyByteBuf, RequestVillageResidentsPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.INT, RequestVillageResidentsPayload::villageId,
            RequestVillageResidentsPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
