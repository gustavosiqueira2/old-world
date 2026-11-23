package com.villagemod.network;

import com.villagemod.registry.ModRegistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

// PACOTE DE REDE (cliente -> servidor): "me mande o inventário desta vila".
// É o primeiro pacote do mod que vai do CLIENTE para o SERVIDOR. Mandado quando o jogador
// clica no botão de baú da visão isométrica. O servidor responde com um VillageInventoryPayload.
// villageId = CURRENT (-1) significa "a vila onde o jogador está agora" (usado pelos painéis fixados no HUD).
public record RequestVillageInventoryPayload(int villageId) implements CustomPacketPayload {

    public static final int CURRENT = -1;

    public static final Type<RequestVillageInventoryPayload> TYPE = new Type<>(ModRegistry.id("request_village_inventory"));

    public static final StreamCodec<RegistryFriendlyByteBuf, RequestVillageInventoryPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.INT, RequestVillageInventoryPayload::villageId, // INT (não VAR_INT): aceita o -1
            RequestVillageInventoryPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
