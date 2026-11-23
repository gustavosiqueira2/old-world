package com.villagemod.network;

import com.villagemod.registry.ModRegistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.LinkedHashMap;
import java.util.Map;

// PACOTE DE REDE (servidor -> cliente): o inventário de uma vila (tudo o que tem nos baús, somado).
// items: {"minecraft:oak_log": 40, ...}, já em ordem (o item com mais unidades primeiro).
// villageId = -1 quando o cliente pediu "a vila onde estou" e o jogador não está em nenhuma.
public record VillageInventoryPayload(int villageId, String villageName, Map<String, Integer> items) implements CustomPacketPayload {

    public static final Type<VillageInventoryPayload> TYPE = new Type<>(ModRegistry.id("village_inventory"));

    public static final StreamCodec<RegistryFriendlyByteBuf, VillageInventoryPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.INT, VillageInventoryPayload::villageId,
            ByteBufCodecs.STRING_UTF8, VillageInventoryPayload::villageName,
            // LinkedHashMap mantém a ordem dos itens depois de passar pela rede.
            ByteBufCodecs.map(LinkedHashMap::new, ByteBufCodecs.STRING_UTF8, ByteBufCodecs.VAR_INT), VillageInventoryPayload::items,
            VillageInventoryPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
