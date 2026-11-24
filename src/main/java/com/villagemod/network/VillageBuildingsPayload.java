package com.villagemod.network;

import com.villagemod.registry.ModRegistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.List;

// PACOTE DE REDE (servidor -> cliente): o FORMATO de cada construção da vila (prédios prontos e obras),
// para a visão isométrica desenhar o contorno da construção embaixo do mouse.
public record VillageBuildingsPayload(int villageId, List<Shape> shapes) implements CustomPacketPayload {

    // Uma construção:
    //   blueprintId -> a planta ("villagemod:e_fac_bread")
    //   x, y, z     -> o canto (menor x, y, z)
    //   sizeX/Y/Z   -> o tamanho da planta
    //   solid       -> 1 bit por bloco da caixa (ordem: x, depois z, depois y; veja index): a planta tem
    //                  algum bloco (não ar) ali? A silhueta do destaque é feita com esses blocos.
    public record Shape(String blueprintId, int x, int y, int z, int sizeX, int sizeY, int sizeZ, byte[] solid) {

        public static final StreamCodec<RegistryFriendlyByteBuf, Shape> STREAM_CODEC = new StreamCodec<>() {
            @Override
            public Shape decode(RegistryFriendlyByteBuf buf) {
                return new Shape(buf.readUtf(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(),
                        buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readByteArray());
            }

            @Override
            public void encode(RegistryFriendlyByteBuf buf, Shape shape) {
                buf.writeUtf(shape.blueprintId());
                buf.writeVarInt(shape.x());
                buf.writeVarInt(shape.y());
                buf.writeVarInt(shape.z());
                buf.writeVarInt(shape.sizeX());
                buf.writeVarInt(shape.sizeY());
                buf.writeVarInt(shape.sizeZ());
                buf.writeByteArray(shape.solid());
            }
        };

        // Posição do bit de um bloco (coordenadas relativas ao canto).
        public static int index(int dx, int dy, int dz, int sizeX, int sizeZ) {
            return (dy * sizeZ + dz) * sizeX + dx;
        }

        public boolean isSolid(int dx, int dy, int dz) {
            if (dx < 0 || dy < 0 || dz < 0 || dx >= sizeX || dy >= sizeY || dz >= sizeZ) {
                return false; // fora da caixa = vazio
            }
            int i = index(dx, dy, dz, sizeX, sizeZ);
            return (solid[i >> 3] & (1 << (i & 7))) != 0;
        }

        public boolean contains(int wx, int wy, int wz) {
            return wx >= x && wy >= y && wz >= z && wx < x + sizeX && wy < y + sizeY && wz < z + sizeZ;
        }
    }

    public static final Type<VillageBuildingsPayload> TYPE = new Type<>(ModRegistry.id("village_buildings"));

    public static final StreamCodec<RegistryFriendlyByteBuf, VillageBuildingsPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.INT, VillageBuildingsPayload::villageId,
            Shape.STREAM_CODEC.apply(ByteBufCodecs.list()), VillageBuildingsPayload::shapes,
            VillageBuildingsPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
