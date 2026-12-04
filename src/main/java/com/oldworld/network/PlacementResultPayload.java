package com.oldworld.network;

import com.oldworld.registry.ModRegistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.List;

// PACOTE DE REDE (servidor -> cliente), H6.3: a resposta do CheckPlacementPayload.
//  tiles   -> cada construção da área (uma só, sem arrastar): o FANTASMA no lugar conferido, com a altura
//             do chão, e o motivo de não poder ("outside", "occupied", "water", "uneven", "unloaded",
//             "invalid"; "" = pode)
//  minX, minZ, maxX, maxZ -> o retângulo da área selecionada no chão (max excluso), para desenhar
//  confirm -> é a resposta de uma confirmação (e não só do mouse andando)?
//  placed  -> na confirmação: quantas obras foram criadas (as que podiam; as outras são puladas)
//  blueprintId -> o que o cliente PEDIU (a planta ou o grupo, ex.: "oldworld:e_house"). Cada lote diz a
//                 variação sorteada no próprio fantasma (shape().blueprintId(), ex.: "oldworld:e_house_4").
public record PlacementResultPayload(int villageId, String blueprintId, List<Tile> tiles, int minX, int minZ,
                                     int maxX, int maxZ, boolean confirm, int placed) implements CustomPacketPayload {

    public record Tile(VillageBuildingsPayload.Shape shape, String problem) {
        public boolean ok() {
            return problem.isEmpty();
        }

        public static final StreamCodec<RegistryFriendlyByteBuf, Tile> STREAM_CODEC = StreamCodec.composite(
                VillageBuildingsPayload.Shape.STREAM_CODEC, Tile::shape,
                ByteBufCodecs.STRING_UTF8, Tile::problem,
                Tile::new);
    }

    // Todas as construções da área podem? (Com uma só: aquela pode.)
    public boolean ok() {
        return !tiles.isEmpty() && tiles.stream().allMatch(Tile::ok);
    }

    // Quantas da área podem.
    public int okCount() {
        return (int) tiles.stream().filter(Tile::ok).count();
    }

    // A primeira construção (a do canto onde o arraste começou): o fantasma e o motivo de sempre.
    public VillageBuildingsPayload.Shape shape() {
        return tiles.getFirst().shape();
    }

    public String problem() {
        return tiles.getFirst().problem();
    }

    public static final Type<PlacementResultPayload> TYPE = new Type<>(ModRegistry.id("placement_result"));

    public static final StreamCodec<RegistryFriendlyByteBuf, PlacementResultPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, PlacementResultPayload::villageId,
            ByteBufCodecs.STRING_UTF8, PlacementResultPayload::blueprintId,
            Tile.STREAM_CODEC.apply(ByteBufCodecs.list()), PlacementResultPayload::tiles,
            ByteBufCodecs.INT, PlacementResultPayload::minX,
            ByteBufCodecs.INT, PlacementResultPayload::minZ,
            ByteBufCodecs.INT, PlacementResultPayload::maxX,
            ByteBufCodecs.INT, PlacementResultPayload::maxZ,
            ByteBufCodecs.BOOL, PlacementResultPayload::confirm,
            ByteBufCodecs.VAR_INT, PlacementResultPayload::placed,
            PlacementResultPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
