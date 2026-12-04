package com.oldworld.network;

import com.oldworld.registry.ModRegistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.List;

// PACOTE DE REDE (servidor -> cliente): "abra a conversa com este NPC".
// Mandado quando o jogador clica com o botão direito num NPC (NpcEntity.mobInteract).
//  - entityId: o número da entidade NESTA partida (o cliente acha o NPC por ele, para desenhar o modelo);
//  - lines: as falas, como chaves de tradução (o cliente traduz no idioma do jogador).
public record OpenDialoguePayload(int entityId, List<String> lines) implements CustomPacketPayload {

    public static final Type<OpenDialoguePayload> TYPE = new Type<>(ModRegistry.id("open_dialogue"));

    public static final StreamCodec<RegistryFriendlyByteBuf, OpenDialoguePayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, OpenDialoguePayload::entityId,
            ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()), OpenDialoguePayload::lines,
            OpenDialoguePayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
