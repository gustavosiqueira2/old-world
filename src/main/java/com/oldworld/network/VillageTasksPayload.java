package com.oldworld.network;

import com.oldworld.registry.ModRegistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

// PACOTE DE REDE (servidor -> cliente): o QUADRO DE TAREFAS de uma vila, para o painel de tarefas.
// As tarefas vêm na ordem em que o distribuidor atende: prioridade maior primeiro, depois a mais antiga.
// (villageId = -1 quando o cliente pediu "a vila onde estou" e o jogador não está em nenhuma.)
public record VillageTasksPayload(int villageId, String villageName, List<TaskInfo> tasks)
        implements CustomPacketPayload {

    // O progresso de uma tarefa de CONSTRUIR: qual planta e em que passo está. A obra tem duas fases
    // (veja ConstructionPlans): primeiro "clearSteps" passos de LIMPEZA, depois "buildSteps" de CONSTRUÇÃO.
    // "reason" = por que a vila escolheu a obra (H5.5, veja BuildReasons); "" = sem motivo para mostrar.
    public record BuildInfo(String blueprintId, int progress, int clearSteps, int buildSteps, String reason) {

        public static final StreamCodec<RegistryFriendlyByteBuf, BuildInfo> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, BuildInfo::blueprintId,
                ByteBufCodecs.VAR_INT, BuildInfo::progress,
                ByteBufCodecs.VAR_INT, BuildInfo::clearSteps,
                ByteBufCodecs.VAR_INT, BuildInfo::buildSteps,
                ByteBufCodecs.STRING_UTF8, BuildInfo::reason,
                BuildInfo::new);

        // Ainda está limpando o terreno?
        public boolean clearing() {
            return progress < clearSteps;
        }

        // Porcentagem da fase ATUAL, de 0 a 100 (a limpeza tem muito mais passos que a construção
        // e passa rápido; com a % do total, a barra mostrava 71% com só o piso feito).
        public int percent() {
            if (clearing()) {
                return clearSteps <= 0 ? 0 : progress * 100 / clearSteps;
            }
            return buildSteps <= 0 ? 100 : Math.min(100, (progress - clearSteps) * 100 / buildSteps);
        }
    }

    // Uma tarefa do quadro:
    //   key       -> identifica a tarefa (usado para mudar a prioridade)
    //   type      -> "build" (outros tipos no futuro)
    //   priority  -> de 1 a 9
    //   blocked   -> travada (faltando material): nenhum workforce vai para ela até destravar
    //   workforce -> quanto workforce está nela agora (0 = nenhum)
    //   status    -> o que está acontecendo: "clearing", "building", "working", "no_input"
    //   missing   -> o que falta nos baús para continuar: {"minecraft:oak_planks": 20}
    //   build     -> progresso da obra
    public record TaskInfo(String key, String type, int priority, boolean blocked, int workforce,
                           String status, Map<String, Integer> missing, BuildInfo build) {

        public static final StreamCodec<RegistryFriendlyByteBuf, TaskInfo> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, TaskInfo::key,
                ByteBufCodecs.STRING_UTF8, TaskInfo::type,
                ByteBufCodecs.VAR_INT, TaskInfo::priority,
                ByteBufCodecs.BOOL, TaskInfo::blocked,
                ByteBufCodecs.VAR_INT, TaskInfo::workforce,
                ByteBufCodecs.STRING_UTF8, TaskInfo::status,
                ByteBufCodecs.map(LinkedHashMap::new, ByteBufCodecs.STRING_UTF8, ByteBufCodecs.VAR_INT), TaskInfo::missing,
                BuildInfo.STREAM_CODEC, TaskInfo::build,
                TaskInfo::new);
    }

    public static final Type<VillageTasksPayload> TYPE = new Type<>(ModRegistry.id("village_tasks"));

    // Resposta "você não está em nenhuma vila".
    public static VillageTasksPayload none() {
        return new VillageTasksPayload(-1, "", List.of());
    }

    public static final StreamCodec<RegistryFriendlyByteBuf, VillageTasksPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.INT, VillageTasksPayload::villageId,
            ByteBufCodecs.STRING_UTF8, VillageTasksPayload::villageName,
            TaskInfo.STREAM_CODEC.apply(ByteBufCodecs.list()), VillageTasksPayload::tasks,
            VillageTasksPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
