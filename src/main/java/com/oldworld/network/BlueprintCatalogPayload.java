package com.oldworld.network;

import com.oldworld.registry.ModRegistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.List;

// PACOTE DE REDE (servidor -> cliente): as plantas de NÍVEL 1 que o jogador pode mandar construir (H6.1),
// para os botões da barra de construção da visão da vila (H6.2).
// Só entram plantas com o nome no padrão (cultura)_(função)_(nome) e função conhecida.
public record BlueprintCatalogPayload(int villageId, List<Entry> blueprints) implements CustomPacketPayload {

    // Uma planta:
    //  id         -> "oldworld:e_fac_bread" (o nome traduzido o cliente tira de "blueprint.<ns>.<nome>")
    //  category   -> "house", "work", "strut"... (o id da BuildingCategory = o botão onde ela aparece)
    //  sizeX/Y/Z  -> tamanho da planta em blocos
    //  material   -> quanto material de construção ela gasta (Blueprint.material)
    //  modular    -> lote modular (pode encostar em outro lote modular; o fantasma gruda no vizinho)
    //  icon       -> id do item desenhado no botão da planta na barra de construção
    //  variants   -> as plantas de verdade por trás do botão: as variações de um GRUPO (id = "oldworld:e_house"
    //                -> e_house_1..6, uma sorteada a cada construção) ou só a própria planta
    public record Entry(String id, String category, int sizeX, int sizeY, int sizeZ, int material,
                        boolean modular, String icon, List<String> variants) {

        // Planta sozinha (sem grupo): ela é a única variação.
        public Entry(String id, String category, int sizeX, int sizeY, int sizeZ, int material,
                     boolean modular, String icon) {
            this(id, category, sizeX, sizeY, sizeZ, material, modular, icon, List.of(id));
        }

        public static final StreamCodec<RegistryFriendlyByteBuf, Entry> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, Entry::id,
                ByteBufCodecs.STRING_UTF8, Entry::category,
                ByteBufCodecs.VAR_INT, Entry::sizeX,
                ByteBufCodecs.VAR_INT, Entry::sizeY,
                ByteBufCodecs.VAR_INT, Entry::sizeZ,
                ByteBufCodecs.VAR_INT, Entry::material,
                ByteBufCodecs.BOOL, Entry::modular,
                ByteBufCodecs.STRING_UTF8, Entry::icon,
                ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()), Entry::variants,
                Entry::new);
    }

    public static final Type<BlueprintCatalogPayload> TYPE = new Type<>(ModRegistry.id("blueprint_catalog"));

    public static final StreamCodec<RegistryFriendlyByteBuf, BlueprintCatalogPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, BlueprintCatalogPayload::villageId,
            Entry.STREAM_CODEC.apply(ByteBufCodecs.list()), BlueprintCatalogPayload::blueprints,
            BlueprintCatalogPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
