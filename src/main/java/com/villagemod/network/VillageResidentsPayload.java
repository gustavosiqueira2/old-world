package com.villagemod.network;

import com.villagemod.registry.ModRegistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.List;

// PACOTE DE REDE (servidor -> cliente): os MORADORES de uma vila, para o painel de moradores.
// (villageId = -1 quando o cliente pediu "a vila onde estou" e o jogador não está em nenhuma.)
public record VillageResidentsPayload(int villageId, String villageName, List<ResidentInfo> residents)
        implements CustomPacketPayload {

    // Um morador:
    //   name, kind, variant -> nome e aparência (para o rosto). Nome vazio = está longe (não carregado).
    //   activity            -> "working", "idle", "sleeping", "gathering", "child" ou "away"
    //   taskType, taskLabel -> a tarefa dele, se estiver trabalhando: "build" + a planta ("villagemod:small_house")
    //   hungry              -> não comeu na última refeição da vila (H5.1)
    public record ResidentInfo(String name, String kind, int variant, String activity, String taskType, String taskLabel,
                               boolean hungry) {

        public static final StreamCodec<RegistryFriendlyByteBuf, ResidentInfo> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, ResidentInfo::name,
                ByteBufCodecs.STRING_UTF8, ResidentInfo::kind,
                ByteBufCodecs.VAR_INT, ResidentInfo::variant,
                ByteBufCodecs.STRING_UTF8, ResidentInfo::activity,
                ByteBufCodecs.STRING_UTF8, ResidentInfo::taskType,
                ByteBufCodecs.STRING_UTF8, ResidentInfo::taskLabel,
                ByteBufCodecs.BOOL, ResidentInfo::hungry,
                ResidentInfo::new);
    }

    public static final Type<VillageResidentsPayload> TYPE = new Type<>(ModRegistry.id("village_residents"));

    public static VillageResidentsPayload none() {
        return new VillageResidentsPayload(-1, "", List.of());
    }

    public static final StreamCodec<RegistryFriendlyByteBuf, VillageResidentsPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.INT, VillageResidentsPayload::villageId,
            ByteBufCodecs.STRING_UTF8, VillageResidentsPayload::villageName,
            ResidentInfo.STREAM_CODEC.apply(ByteBufCodecs.list()), VillageResidentsPayload::residents,
            VillageResidentsPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
