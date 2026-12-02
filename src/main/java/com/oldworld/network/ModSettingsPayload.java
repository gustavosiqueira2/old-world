package com.oldworld.network;

import com.oldworld.registry.ModRegistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.List;

// PACOTE DE REDE (servidor -> cliente): o estado de cada configuração liga/desliga do mod (a tela de
// configurações mostra uma linha por Entry, na ordem).
//  id        -> "debug", "instant_build", "auto_build" (o nome e a ajuda vêm das traduções settings.oldworld.<id>)
//  enabled   -> ligada?
//  available -> dá para mudar agora? (ex.: "auto_build" é da vila onde o jogador está; fora de vila = false)
//  context   -> texto extra para a linha (o nome da vila em "auto_build"), "" = nenhum
public record ModSettingsPayload(List<Entry> settings) implements CustomPacketPayload {

    public record Entry(String id, boolean enabled, boolean available, String context) {
        public static final StreamCodec<RegistryFriendlyByteBuf, Entry> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, Entry::id,
                ByteBufCodecs.BOOL, Entry::enabled,
                ByteBufCodecs.BOOL, Entry::available,
                ByteBufCodecs.STRING_UTF8, Entry::context,
                Entry::new);
    }

    public static final Type<ModSettingsPayload> TYPE = new Type<>(ModRegistry.id("mod_settings"));

    public static final StreamCodec<RegistryFriendlyByteBuf, ModSettingsPayload> STREAM_CODEC = StreamCodec.composite(
            Entry.STREAM_CODEC.apply(ByteBufCodecs.list()), ModSettingsPayload::settings,
            ModSettingsPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
