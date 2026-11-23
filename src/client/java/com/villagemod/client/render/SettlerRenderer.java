package com.villagemod.client.render;

import com.villagemod.content.entity.SettlerEntity;
import com.villagemod.registry.ModRegistry;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.resources.Identifier;

// Desenha o Morador na tela. Só existe no cliente (o servidor não desenha nada).
// HumanoidMobRenderer já sabe desenhar um corpo humano: cabeça, tronco, braços e pernas,
// com animação de andar e de olhar. Nós só dizemos qual modelo e qual textura usar.
public class SettlerRenderer extends HumanoidMobRenderer<SettlerEntity, HumanoidRenderState, HumanoidModel<HumanoidRenderState>> {

    // "Camada de modelo": o nome pelo qual o jogo encontra o formato 3D do morador.
    public static final ModelLayerLocation LAYER = new ModelLayerLocation(ModRegistry.id("settler"), "main");

    private static final Identifier TEXTURE = ModRegistry.id("textures/entity/settler.png");

    public SettlerRenderer(EntityRendererProvider.Context context) {
        // 0.5f = tamanho da sombra no chão.
        super(context, new HumanoidModel<>(context.bakeLayer(LAYER)), 0.5f);
    }

    // O formato 3D: o mesmo corpo humano dos zumbis e do jogador, numa textura de 64x64.
    public static LayerDefinition createLayer() {
        return LayerDefinition.create(HumanoidModel.createMesh(CubeDeformation.NONE, 0.0f), 64, 64);
    }

    // "Render state": uma cópia dos dados da entidade que o desenho precisa (posição, pose...).
    // O jogo copia os dados para cá a cada quadro e depois desenha a partir da cópia.
    @Override
    public HumanoidRenderState createRenderState() {
        return new HumanoidRenderState();
    }

    @Override
    public Identifier getTextureLocation(HumanoidRenderState state) {
        return TEXTURE;
    }
}
