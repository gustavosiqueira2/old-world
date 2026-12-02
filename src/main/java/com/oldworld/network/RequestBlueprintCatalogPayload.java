package com.oldworld.network;

import com.oldworld.registry.ModRegistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

// PACOTE DE REDE (cliente -> servidor): "me mande a lista de plantas que esta vila pode construir" (H6.1).
// A lista de plantas é a mesma para todas as vilas, mas o que cada vila PODE ter agora muda (H6.2):
// por isso o pedido diz de qual vila é.
public record RequestBlueprintCatalogPayload(int villageId) implements CustomPacketPayload {

    public static final Type<RequestBlueprintCatalogPayload> TYPE = new Type<>(ModRegistry.id("request_blueprint_catalog"));

    public static final StreamCodec<RegistryFriendlyByteBuf, RequestBlueprintCatalogPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, RequestBlueprintCatalogPayload::villageId,
            RequestBlueprintCatalogPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
