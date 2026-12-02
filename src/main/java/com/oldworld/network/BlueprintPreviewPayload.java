package com.oldworld.network;

import com.oldworld.registry.ModRegistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

// PACOTE DE REDE (servidor -> cliente): as informações de uma planta, para o painel que aparece enquanto o
// jogador escolhe onde construir (PlacementInfoPanel).
//  blueprintId -> a planta
//  category   -> id da BuildingCategory ("house", "work"...)
//  material   -> o custo em material de construção
//  workforce  -> quanto workforce o prédio pronto dá para a vila (a casa = 2; 0 = nenhum)
//  workers    -> vagas de trabalho (0 = não é local de trabalho)
//  profession -> a profissão de quem trabalha ("baker"; "" = nenhuma)
public record BlueprintPreviewPayload(String blueprintId, String category, int material, int workforce,
                                      int workers, String profession) implements CustomPacketPayload {

    public static final Type<BlueprintPreviewPayload> TYPE = new Type<>(ModRegistry.id("blueprint_preview"));

    public static final StreamCodec<RegistryFriendlyByteBuf, BlueprintPreviewPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.STRING_UTF8, BlueprintPreviewPayload::blueprintId,
            ByteBufCodecs.STRING_UTF8, BlueprintPreviewPayload::category,
            ByteBufCodecs.VAR_INT, BlueprintPreviewPayload::material,
            ByteBufCodecs.VAR_INT, BlueprintPreviewPayload::workforce,
            ByteBufCodecs.VAR_INT, BlueprintPreviewPayload::workers,
            ByteBufCodecs.STRING_UTF8, BlueprintPreviewPayload::profession,
            BlueprintPreviewPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
