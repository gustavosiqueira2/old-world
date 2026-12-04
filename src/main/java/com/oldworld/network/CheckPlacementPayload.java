package com.oldworld.network;

import com.oldworld.registry.ModRegistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

// PACOTE DE REDE (cliente -> servidor), H6.3: "esta planta pode ficar aqui?".
// O cliente manda sempre que o fantasma muda de lugar (o mouse passou para outro bloco) e, com
// confirm = true, quando o jogador confirma (o servidor confere DE NOVO antes de aceitar).
// Só x e z: a altura quem decide é o servidor, pelo chão (igual a quando a vila escolhe sozinha).
//
// ÁREA (segurar e arrastar o mouse): (x, z) = canto da construção onde o arraste começou e
// (endX, endZ) = canto da construção onde o mouse está agora. O servidor enche a área com quantas
// construções couberem (SiteFinder.tiles). Sem arrastar, os dois cantos são iguais = uma construção só.
//
// link -> planta que é PARTE de outra (o campo da fazenda): o canto do prédio principal, "x,y,z"; "" = nenhum.
//
// blueprintId pode ser o id de um GRUPO de variações ("oldworld:e_house"): o servidor sorteia a casa de cada
// lote com a "seed" (semente), sempre igual durante o mesmo posicionamento (BlueprintLibrary.pickVariants).
public record CheckPlacementPayload(int villageId, String blueprintId, int x, int z, int endX, int endZ, boolean confirm,
                                    String link, long seed) implements CustomPacketPayload {

    public CheckPlacementPayload(int villageId, String blueprintId, int x, int z, int endX, int endZ, boolean confirm,
                                 String link) {
        this(villageId, blueprintId, x, z, endX, endZ, confirm, link, 0L);
    }

    public CheckPlacementPayload(int villageId, String blueprintId, int x, int z, int endX, int endZ, boolean confirm) {
        this(villageId, blueprintId, x, z, endX, endZ, confirm, "");
    }

    // Uma construção só (sem área).
    public CheckPlacementPayload(int villageId, String blueprintId, int x, int z, boolean confirm) {
        this(villageId, blueprintId, x, z, x, z, confirm, "");
    }

    public static final Type<CheckPlacementPayload> TYPE = new Type<>(ModRegistry.id("check_placement"));

    public static final StreamCodec<RegistryFriendlyByteBuf, CheckPlacementPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, CheckPlacementPayload::villageId,
            ByteBufCodecs.STRING_UTF8, CheckPlacementPayload::blueprintId,
            ByteBufCodecs.INT, CheckPlacementPayload::x, // INT (não VAR_INT): coordenadas podem ser negativas
            ByteBufCodecs.INT, CheckPlacementPayload::z,
            ByteBufCodecs.INT, CheckPlacementPayload::endX,
            ByteBufCodecs.INT, CheckPlacementPayload::endZ,
            ByteBufCodecs.BOOL, CheckPlacementPayload::confirm,
            ByteBufCodecs.STRING_UTF8, CheckPlacementPayload::link,
            ByteBufCodecs.LONG, CheckPlacementPayload::seed,
            CheckPlacementPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
