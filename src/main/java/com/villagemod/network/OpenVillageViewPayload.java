package com.villagemod.network;

import com.villagemod.core.village.Village;
import com.villagemod.registry.ModRegistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

// PACOTE DE REDE (servidor -> cliente): "abra a visão isométrica desta vila".
// Mandado quando o jogador clica com o botão direito no Marco da Vila.
// O villageId serve para a tela pedir mais dados depois (o inventário, por exemplo).
public record OpenVillageViewPayload(int villageId, String name, int x, int y, int z, int radius) implements CustomPacketPayload {

    public static final Type<OpenVillageViewPayload> TYPE = new Type<>(ModRegistry.id("open_village_view"));

    public static final StreamCodec<RegistryFriendlyByteBuf, OpenVillageViewPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, OpenVillageViewPayload::villageId,
            ByteBufCodecs.STRING_UTF8, OpenVillageViewPayload::name,
            ByteBufCodecs.INT, OpenVillageViewPayload::x,
            ByteBufCodecs.INT, OpenVillageViewPayload::y,
            ByteBufCodecs.INT, OpenVillageViewPayload::z,
            ByteBufCodecs.VAR_INT, OpenVillageViewPayload::radius,
            OpenVillageViewPayload::new);

    public static OpenVillageViewPayload of(Village village) {
        return new OpenVillageViewPayload(village.id(), village.name(), village.x(), village.y(), village.z(), village.radius());
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
