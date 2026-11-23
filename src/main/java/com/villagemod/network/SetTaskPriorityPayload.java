package com.villagemod.network;

import com.villagemod.registry.ModRegistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

// PACOTE DE REDE (cliente -> servidor): "mude a prioridade desta tarefa" (clique no número do painel).
// O servidor confere tudo de novo (a vila e a tarefa existem? a prioridade está entre 1 e 9?),
// porque o cliente pode estar desatualizado ou ser modificado.
public record SetTaskPriorityPayload(int villageId, String taskKey, int priority) implements CustomPacketPayload {

    public static final Type<SetTaskPriorityPayload> TYPE = new Type<>(ModRegistry.id("set_task_priority"));

    public static final StreamCodec<RegistryFriendlyByteBuf, SetTaskPriorityPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.INT, SetTaskPriorityPayload::villageId,
            ByteBufCodecs.STRING_UTF8, SetTaskPriorityPayload::taskKey,
            ByteBufCodecs.VAR_INT, SetTaskPriorityPayload::priority,
            SetTaskPriorityPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
