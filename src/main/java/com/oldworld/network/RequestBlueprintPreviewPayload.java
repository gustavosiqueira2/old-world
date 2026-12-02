package com.oldworld.network;

import com.oldworld.registry.ModRegistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

// PACOTE DE REDE (cliente -> servidor): "me mande as informações desta planta" (o jogador começou a posicionar
// ela; o painel do canto inferior direito mostra o custo, camas e vagas). Responde BlueprintPreviewPayload.
public record RequestBlueprintPreviewPayload(String blueprintId) implements CustomPacketPayload {

    public static final Type<RequestBlueprintPreviewPayload> TYPE = new Type<>(ModRegistry.id("request_blueprint_preview"));

    public static final StreamCodec<RegistryFriendlyByteBuf, RequestBlueprintPreviewPayload> STREAM_CODEC =
            StreamCodec.composite(ByteBufCodecs.STRING_UTF8, RequestBlueprintPreviewPayload::blueprintId,
                    RequestBlueprintPreviewPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
