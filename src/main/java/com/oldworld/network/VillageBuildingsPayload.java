package com.oldworld.network;

import com.oldworld.registry.ModRegistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;

// PACOTE DE REDE (servidor -> cliente): o FORMATO de cada construção da vila (prédios prontos e obras),
// para a visão isométrica desenhar o contorno da construção embaixo do mouse.
public record VillageBuildingsPayload(int villageId, List<Shape> shapes) implements CustomPacketPayload {

    // Uma construção:
    //   blueprintId -> a planta ("oldworld:e_fac_bread")
    //   x, y, z     -> o canto (menor x, y, z)
    //   sizeX/Y/Z   -> o tamanho da planta
    //   solid       -> 1 bit por bloco da caixa (ordem: x, depois z, depois y; veja index): a planta tem
    //                  algum bloco (não ar) ali? A silhueta do destaque é feita com esses blocos.
    //   states      -> o BLOCO de cada bit ligado, na mesma ordem dos bits (H6.3/H6.4: para desenhar o
    //                  fantasma com a textura de verdade). Vazio quando não precisa (prédios prontos).
    //   buildingId  -> o número de identidade do prédio (Building.id); 0 = não é da vila (fantasma de posicionar)
    //   site        -> true = obra; false = prédio pronto. Na MELHORIA, a obra e o prédio antigo têm o mesmo
    //                  número: o par (buildingId, site) diz qual dos dois é.
    //   road        -> true = um TRECHO DE RUA (não é prédio): blueprintId = o tipo de rua, a caixa = o retângulo
    //                  do trecho, da altura do chão mais baixo ao mais alto, e os bits = o bloco do chão de cada coluna.
    public record Shape(String blueprintId, int x, int y, int z, int sizeX, int sizeY, int sizeZ, byte[] solid,
                        List<BlockState> states, int buildingId, boolean site, boolean road) {

        // Construção (não é rua).
        public Shape(String blueprintId, int x, int y, int z, int sizeX, int sizeY, int sizeZ, byte[] solid,
                     List<BlockState> states, int buildingId, boolean site) {
            this(blueprintId, x, y, z, sizeX, sizeY, sizeZ, solid, states, buildingId, site, false);
        }

        // É a MESMA construção da vila que "other"? Pelo número (a planta pode mudar: pincel, melhoria).
        // Trecho de rua: o mesmo retângulo no chão (rua não tem número; se a rede mudou, é outro trecho).
        public boolean sameBuilding(Shape other) {
            if (road || other.road()) {
                return road && other.road() && x == other.x() && z == other.z()
                        && sizeX == other.sizeX() && sizeZ == other.sizeZ();
            }
            return buildingId != 0 && buildingId == other.buildingId() && site == other.site();
        }

        // Tem os blocos para desenhar o fantasma?
        public boolean hasStates() {
            return !states.isEmpty();
        }

        public static final StreamCodec<RegistryFriendlyByteBuf, Shape> STREAM_CODEC = new StreamCodec<>() {
            @Override
            public Shape decode(RegistryFriendlyByteBuf buf) {
                Shape shape = new Shape(buf.readUtf(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(),
                        buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readByteArray(), List.of(), 0, false);
                // Os blocos vão como o número do estado no jogo (Block.getId), igual o próprio Minecraft faz.
                int count = buf.readVarInt();
                List<BlockState> states = new ArrayList<>(count);
                for (int i = 0; i < count; i++) {
                    states.add(Block.stateById(buf.readVarInt()));
                }
                return new Shape(shape.blueprintId(), shape.x(), shape.y(), shape.z(), shape.sizeX(), shape.sizeY(),
                        shape.sizeZ(), shape.solid(), states, buf.readVarInt(), buf.readBoolean(), buf.readBoolean());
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
                buf.writeVarInt(shape.states().size());
                for (BlockState state : shape.states()) {
                    buf.writeVarInt(Block.getId(state));
                }
                buf.writeVarInt(shape.buildingId());
                buf.writeBoolean(shape.site());
                buf.writeBoolean(shape.road());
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
