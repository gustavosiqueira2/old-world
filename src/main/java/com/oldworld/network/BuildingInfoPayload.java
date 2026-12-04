package com.oldworld.network;

import com.oldworld.registry.ModRegistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.LinkedHashMap;
import java.util.Map;

// PACOTE DE REDE (servidor -> cliente): TUDO sobre uma construção clicada na visão isométrica
// (o painel do canto inferior direito). Serve para obra e para prédio pronto; o que não se aplica
// vem vazio / zero.
//
//   blueprintId, x, y, z -> qual construção (a planta e o canto)
//   site       -> true = obra em andamento; false = prédio pronto
//   level, category, upgradeTo -> nível, "house"/"work"/"decoration", próxima melhoria ("" = nenhuma)
//   reason     -> por que a vila escolheu a obra (BuildReasons)
//   priority   -> prioridade da tarefa (obra ou local de trabalho); 0 = não tem tarefa
//   status, missing -> o que está acontecendo ("building", "working", "no_input"...) e o que falta
//   progress, clearSteps, buildSteps -> obra: passos feitos, de limpeza e de construção
//   cycleTicks -> local de trabalho: ticks de um ciclo da receita atual (a barra = progress / cycleTicks)
//   workers, slots, profession -> quanto workforce trabalha ali, quantas vagas e a profissão
//   inputs, outputs -> a receita atual (gasta / produz por ciclo)
//   workforce  -> quanto workforce o prédio dá para a vila (a casa = 2; 0 = nenhum)
//   nextStyle  -> casa PRONTA com variações: o próximo modelo (o pincel do painel troca para ele); "" = sem pincel
//   buildingId -> o número de identidade do prédio (Building.id): o cliente confere se é a construção selecionada
public record BuildingInfoPayload(int villageId, String blueprintId, int x, int y, int z, boolean site,
                                  int level, String category, String upgradeTo, String reason,
                                  int priority, String status, Map<String, Integer> missing,
                                  int progress, int clearSteps, int buildSteps, int cycleTicks,
                                  int workers, int slots, String profession,
                                  Map<String, Integer> inputs, Map<String, Integer> outputs,
                                  int workforce, FieldsInfo fields, String nextStyle, int buildingId)
        implements CustomPacketPayload {

    // Os CAMPOS ligados a este prédio (a fazenda): a planta do campo, quantos tem, o máximo, o ícone do botão
    // e o tamanho do campo (para o fantasma). NONE = o prédio não tem campos.
    public record FieldsInfo(String blueprintId, int count, int max, String icon, int sizeX, int sizeZ) {
        public static final FieldsInfo NONE = new FieldsInfo("", 0, 0, "", 0, 0);

        public boolean present() {
            return !blueprintId.isEmpty();
        }
    }

    public static final Type<BuildingInfoPayload> TYPE = new Type<>(ModRegistry.id("building_info"));

    // Muitos campos: escrevemos e lemos um por um, na mesma ordem (o "composite" do jogo vai até poucos campos).
    public static final StreamCodec<RegistryFriendlyByteBuf, BuildingInfoPayload> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public BuildingInfoPayload decode(RegistryFriendlyByteBuf buf) {
            return new BuildingInfoPayload(buf.readInt(), buf.readUtf(), buf.readInt(), buf.readInt(), buf.readInt(),
                    buf.readBoolean(), buf.readVarInt(), buf.readUtf(), buf.readUtf(), buf.readUtf(),
                    buf.readVarInt(), buf.readUtf(), readMap(buf),
                    buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(),
                    buf.readVarInt(),
                    buf.readVarInt(), buf.readUtf(), readMap(buf), readMap(buf),
                    buf.readVarInt(),
                    new FieldsInfo(buf.readUtf(), buf.readVarInt(), buf.readVarInt(), buf.readUtf(), buf.readVarInt(),
                            buf.readVarInt()),
                    buf.readUtf(), buf.readVarInt());
        }

        @Override
        public void encode(RegistryFriendlyByteBuf buf, BuildingInfoPayload p) {
            buf.writeInt(p.villageId());
            buf.writeUtf(p.blueprintId());
            buf.writeInt(p.x());
            buf.writeInt(p.y());
            buf.writeInt(p.z());
            buf.writeBoolean(p.site());
            buf.writeVarInt(p.level());
            buf.writeUtf(p.category());
            buf.writeUtf(p.upgradeTo());
            buf.writeUtf(p.reason());
            buf.writeVarInt(p.priority());
            buf.writeUtf(p.status());
            writeMap(buf, p.missing());
            buf.writeVarInt(p.progress());
            buf.writeVarInt(p.clearSteps());
            buf.writeVarInt(p.buildSteps());
            buf.writeVarInt(p.cycleTicks());
            buf.writeVarInt(p.workers());
            buf.writeVarInt(p.slots());
            buf.writeUtf(p.profession());
            writeMap(buf, p.inputs());
            writeMap(buf, p.outputs());
            buf.writeVarInt(p.workforce());
            buf.writeUtf(p.fields().blueprintId());
            buf.writeVarInt(p.fields().count());
            buf.writeVarInt(p.fields().max());
            buf.writeUtf(p.fields().icon());
            buf.writeVarInt(p.fields().sizeX());
            buf.writeVarInt(p.fields().sizeZ());
            buf.writeUtf(p.nextStyle());
            buf.writeVarInt(p.buildingId());
        }
    };

    // Codec pronto do jogo para mapa {texto: número}.
    private static final StreamCodec<io.netty.buffer.ByteBuf, Map<String, Integer>> MAP =
            ByteBufCodecs.map(LinkedHashMap::new, ByteBufCodecs.STRING_UTF8, ByteBufCodecs.VAR_INT);

    private static Map<String, Integer> readMap(RegistryFriendlyByteBuf buf) {
        return MAP.decode(buf);
    }

    private static void writeMap(RegistryFriendlyByteBuf buf, Map<String, Integer> map) {
        MAP.encode(buf, map);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
