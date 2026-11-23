package com.villagemod.debug;

import com.villagemod.core.village.Village;
import com.villagemod.registry.ModRegistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.List;

// PACOTE DE REDE: a mensagem que o servidor manda para o cliente com o modo debug.
// enabled = o debug está ligado?  villages = as vilas para desenhar.
// (Um "record" é uma classe só de dados: o Java cria construtor e getters sozinho.)
public record VillageDebugPayload(boolean enabled, List<Entry> villages) implements CustomPacketPayload {

    // Só o que o desenho precisa de cada vila.
    public record Entry(String name, String dimension, int x, int y, int z, int radius) {

        public static Entry of(Village village) {
            return new Entry(village.name(), village.dimension(), village.x(), village.y(), village.z(), village.radius());
        }

        // STREAM_CODEC: como escrever e ler uma Entry em bytes para mandar pela rede.
        // Parecido com o Codec de salvar, mas para a internet: cada campo, na ordem.
        public static final StreamCodec<RegistryFriendlyByteBuf, Entry> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, Entry::name,
                ByteBufCodecs.STRING_UTF8, Entry::dimension,
                ByteBufCodecs.INT, Entry::x,
                ByteBufCodecs.INT, Entry::y,
                ByteBufCodecs.INT, Entry::z,
                ByteBufCodecs.VAR_INT, Entry::radius,
                Entry::new);
    }

    // O "nome" do pacote, para o jogo saber quem trata ele quando chegar.
    public static final Type<VillageDebugPayload> TYPE = new Type<>(ModRegistry.id("village_debug"));

    public static final StreamCodec<RegistryFriendlyByteBuf, VillageDebugPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.BOOL, VillageDebugPayload::enabled,
            Entry.STREAM_CODEC.apply(ByteBufCodecs.list()), VillageDebugPayload::villages,
            VillageDebugPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
