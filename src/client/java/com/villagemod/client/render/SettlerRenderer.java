package com.villagemod.client.render;

import com.villagemod.content.entity.SettlerEntity;
import com.villagemod.core.village.SettlerKind;
import com.villagemod.registry.ModRegistry;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.resources.Identifier;

import java.util.EnumMap;
import java.util.Map;

// Desenha o Morador na tela. Só existe no cliente (o servidor não desenha nada).
// HumanoidMobRenderer já sabe desenhar um corpo humano: cabeça, tronco, braços e pernas,
// com animação de andar e de olhar. Nós só dizemos qual modelo e qual textura usar.
public class SettlerRenderer extends HumanoidMobRenderer<SettlerEntity, SettlerRenderState, HumanoidModel<SettlerRenderState>> {

    // "Camada de modelo": o nome pelo qual o jogo encontra o formato 3D do morador.
    public static final ModelLayerLocation LAYER = new ModelLayerLocation(ModRegistry.id("settler"), "main");

    // Todas as texturas, montadas uma vez só: textures/entity/settler/<tipo>_<número>.png
    // Exemplo: TEXTURES.get(WOMAN)[1] = "textures/entity/settler/woman_2.png"
    private static final Map<SettlerKind, Identifier[]> TEXTURES = new EnumMap<>(SettlerKind.class);

    static {
        for (SettlerKind kind : SettlerKind.values()) {
            Identifier[] variants = new Identifier[SettlerKind.TEXTURE_VARIANTS];
            for (int i = 0; i < variants.length; i++) {
                variants[i] = ModRegistry.id("textures/entity/settler/" + kind.id() + "_" + (i + 1) + ".png");
            }
            TEXTURES.put(kind, variants);
        }
    }

    public SettlerRenderer(EntityRendererProvider.Context context) {
        // 0.5f = tamanho da sombra no chão.
        super(context, new HumanoidModel<>(context.bakeLayer(LAYER)), 0.5f);
    }

    // O formato 3D: o mesmo corpo humano dos zumbis e do jogador, numa textura de 64x64.
    public static LayerDefinition createLayer() {
        return LayerDefinition.create(HumanoidModel.createMesh(CubeDeformation.NONE, 0.0f), 64, 64);
    }

    // "Render state": uma cópia dos dados da entidade que o desenho precisa (posição, pose...).
    @Override
    public SettlerRenderState createRenderState() {
        return new SettlerRenderState();
    }

    // A cada quadro, o jogo copia os dados da entidade para o render state.
    // Aqui copiamos também o tipo e a variante (que chegaram do servidor pelos dados sincronizados).
    @Override
    public void extractRenderState(SettlerEntity settler, SettlerRenderState state, float partialTick) {
        super.extractRenderState(settler, state, partialTick);
        state.kind = settler.getKind();
        state.variant = settler.getVariant();
    }

    @Override
    public Identifier getTextureLocation(SettlerRenderState state) {
        return textureFor(state.kind, state.variant);
    }

    // A textura de um tipo + variante de morador. Também usada pelo painel de construções,
    // que recorta o ROSTO (o quadrado 8x8 em u=8, v=8 da textura 64x64) para mostrar o construtor.
    public static Identifier textureFor(SettlerKind kind, int variant) {
        Identifier[] variants = TEXTURES.get(kind);
        return variants[Math.floorMod(variant, variants.length)];
    }
}
