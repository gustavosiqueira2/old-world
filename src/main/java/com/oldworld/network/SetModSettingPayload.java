package com.oldworld.network;

import com.oldworld.registry.ModRegistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

// PACOTE DE REDE (cliente -> servidor): "ligue/desligue esta configuração" (clique na tela de configurações).
// Faz o mesmo que o comando dela; o servidor responde com o ModSettingsPayload atualizado.
public record SetModSettingPayload(String id, boolean enabled) implements CustomPacketPayload {

    public static final Type<SetModSettingPayload> TYPE = new Type<>(ModRegistry.id("set_mod_setting"));

    public static final StreamCodec<RegistryFriendlyByteBuf, SetModSettingPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.STRING_UTF8, SetModSettingPayload::id,
            ByteBufCodecs.BOOL, SetModSettingPayload::enabled,
            SetModSettingPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
