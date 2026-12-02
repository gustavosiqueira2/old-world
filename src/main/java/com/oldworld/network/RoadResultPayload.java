package com.oldworld.network;

import com.oldworld.registry.ModRegistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

// PACOTE DE REDE (servidor -> cliente): a resposta do PlaceRoadPayload.
//  minX, minZ, maxX, maxZ -> o retângulo da rua (já reta) no chão, max excluso, para o cliente desenhar
//  length  -> comprimento em blocos
//  problem -> por que não pode ("outside", "occupied", "unloaded", "no_type"); "" = pode
//  confirm -> resposta de um soltar do mouse; placed -> a rua foi feita
public record RoadResultPayload(int villageId, int minX, int minZ, int maxX, int maxZ, int length, String problem,
                                boolean confirm, boolean placed) implements CustomPacketPayload {

    public boolean ok() {
        return problem.isEmpty();
    }

    public static final Type<RoadResultPayload> TYPE = new Type<>(ModRegistry.id("road_result"));

    public static final StreamCodec<RegistryFriendlyByteBuf, RoadResultPayload> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public RoadResultPayload decode(RegistryFriendlyByteBuf buf) {
            return new RoadResultPayload(buf.readVarInt(), buf.readInt(), buf.readInt(), buf.readInt(), buf.readInt(),
                    buf.readVarInt(), buf.readUtf(), buf.readBoolean(), buf.readBoolean());
        }

        @Override
        public void encode(RegistryFriendlyByteBuf buf, RoadResultPayload p) {
            buf.writeVarInt(p.villageId());
            buf.writeInt(p.minX());
            buf.writeInt(p.minZ());
            buf.writeInt(p.maxX());
            buf.writeInt(p.maxZ());
            buf.writeVarInt(p.length());
            buf.writeUtf(p.problem());
            buf.writeBoolean(p.confirm());
            buf.writeBoolean(p.placed());
        }
    };

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
