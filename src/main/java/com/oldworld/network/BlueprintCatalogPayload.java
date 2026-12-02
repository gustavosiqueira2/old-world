package com.oldworld.network;

import com.oldworld.registry.ModRegistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.List;

// PACOTE DE REDE (servidor -> cliente): as plantas de NÍVEL 1 que o jogador pode mandar construir (H6.1),
// para os botões Casas / Trabalho / Centro da visão da vila (H6.2).
// Só entram plantas com o nome no padrão (cultura)_(função)_(nome) e função conhecida.
public record BlueprintCatalogPayload(int villageId, List<Entry> blueprints) implements CustomPacketPayload {

    // Uma planta:
    //  id         -> "oldworld:e_fac_bread" (o nome traduzido o cliente tira de "blueprint.<ns>.<nome>")
    //  category   -> "house", "work" ou "center" (o id da BuildingCategory = o botão onde ela aparece)
    //  sizeX/Y/Z  -> tamanho da planta em blocos
    //  material   -> quanto material de construção ela gasta (Blueprint.material)
    //  blocked    -> por que ESTA vila não pode ter a planta agora ("center_exists"); "" = pode (H6.2)
    //  blockingId -> a planta da vila que impede ("oldworld:e_center_main_1"); "" = nenhuma
    //  modular    -> lote modular (pode encostar em outro lote modular; o fantasma gruda no vizinho)
    //  icon       -> id do item desenhado no botão da planta na barra de construção
    public record Entry(String id, String category, int sizeX, int sizeY, int sizeZ, int material,
                        String blocked, String blockingId, boolean modular, String icon) {

        public boolean isBlocked() {
            return !blocked.isEmpty();
        }

        public static final StreamCodec<RegistryFriendlyByteBuf, Entry> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, Entry::id,
                ByteBufCodecs.STRING_UTF8, Entry::category,
                ByteBufCodecs.VAR_INT, Entry::sizeX,
                ByteBufCodecs.VAR_INT, Entry::sizeY,
                ByteBufCodecs.VAR_INT, Entry::sizeZ,
                ByteBufCodecs.VAR_INT, Entry::material,
                ByteBufCodecs.STRING_UTF8, Entry::blocked,
                ByteBufCodecs.STRING_UTF8, Entry::blockingId,
                ByteBufCodecs.BOOL, Entry::modular,
                ByteBufCodecs.STRING_UTF8, Entry::icon,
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
