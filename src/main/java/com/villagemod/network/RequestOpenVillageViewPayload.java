package com.villagemod.network;

import com.villagemod.registry.ModRegistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

// PACOTE DE REDE (cliente -> servidor): "abra a visão da vila onde eu estou".
// Mandado quando o jogador aperta o atalho (V). Não leva dados: o servidor já sabe onde
// o jogador está e procura a vila que contém essa posição.
public record RequestOpenVillageViewPayload() implements CustomPacketPayload {

    public static final RequestOpenVillageViewPayload INSTANCE = new RequestOpenVillageViewPayload();

    public static final Type<RequestOpenVillageViewPayload> TYPE = new Type<>(ModRegistry.id("request_open_village_view"));

    // unit: um pacote sem nenhum dado (só o "aviso" de que a tecla foi apertada).
    public static final StreamCodec<RegistryFriendlyByteBuf, RequestOpenVillageViewPayload> STREAM_CODEC =
            StreamCodec.unit(INSTANCE);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
