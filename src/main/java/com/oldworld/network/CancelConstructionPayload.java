package com.oldworld.network;

import com.oldworld.registry.ModRegistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

// PACOTE DE REDE (cliente -> servidor), H6.4: "cancele esta obra" (botão no painel de informações).
// A obra é achada pela planta e pelo canto. O servidor só cancela obra pedida pelo jogador que ainda
// não começou (veja VillageSavedData.cancelConstruction).
public record CancelConstructionPayload(int villageId, String blueprintId, int x, int y, int z)
        implements CustomPacketPayload {

    public static final Type<CancelConstructionPayload> TYPE = new Type<>(ModRegistry.id("cancel_construction"));

    public static final StreamCodec<RegistryFriendlyByteBuf, CancelConstructionPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, CancelConstructionPayload::villageId,
            ByteBufCodecs.STRING_UTF8, CancelConstructionPayload::blueprintId,
            ByteBufCodecs.INT, CancelConstructionPayload::x,
            ByteBufCodecs.INT, CancelConstructionPayload::y,
            ByteBufCodecs.INT, CancelConstructionPayload::z,
            CancelConstructionPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
