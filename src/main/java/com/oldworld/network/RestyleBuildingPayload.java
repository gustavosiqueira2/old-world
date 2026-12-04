package com.oldworld.network;

import com.oldworld.registry.ModRegistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

// PACOTE DE REDE (cliente -> servidor): "troque o modelo desta casa pelo próximo" (o pincel do painel de
// informações). A casa é achada pelo NÚMERO de identidade (Building.id). A troca é na hora e de graça
// (VillageWork.restyle).
public record RestyleBuildingPayload(int villageId, int buildingId) implements CustomPacketPayload {

    public static final Type<RestyleBuildingPayload> TYPE = new Type<>(ModRegistry.id("restyle_building"));

    public static final StreamCodec<RegistryFriendlyByteBuf, RestyleBuildingPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, RestyleBuildingPayload::villageId,
            ByteBufCodecs.VAR_INT, RestyleBuildingPayload::buildingId,
            RestyleBuildingPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
