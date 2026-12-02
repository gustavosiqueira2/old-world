package com.oldworld.network;

import com.oldworld.registry.ModRegistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

// PACOTE DE REDE (cliente -> servidor): "me diga como estão as configurações do mod" (a tela de configurações
// abriu). O servidor responde com ModSettingsPayload.
public record RequestModSettingsPayload() implements CustomPacketPayload {

    public static final RequestModSettingsPayload INSTANCE = new RequestModSettingsPayload();

    public static final Type<RequestModSettingsPayload> TYPE = new Type<>(ModRegistry.id("request_mod_settings"));

    public static final StreamCodec<RegistryFriendlyByteBuf, RequestModSettingsPayload> STREAM_CODEC =
            StreamCodec.unit(INSTANCE);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
