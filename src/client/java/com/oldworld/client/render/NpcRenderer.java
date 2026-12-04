package com.oldworld.client.render;

import com.oldworld.content.entity.NpcEntity;
import com.oldworld.registry.ModRegistry;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.resources.Identifier;

// Desenha o NPC. Só existe no cliente (o servidor não desenha nada).
// HumanoidMobRenderer já sabe desenhar um corpo humano (cabeça, tronco, braços e pernas, com animação
// de andar e de olhar). Nós só dizemos qual modelo e qual textura usar.
// É o mesmo corpo do antigo Morador (removido na história do workforce), com a textura dele.
public class NpcRenderer extends HumanoidMobRenderer<NpcEntity, HumanoidRenderState, HumanoidModel<HumanoidRenderState>> {

    // "Camada de modelo": o nome pelo qual o jogo encontra o formato 3D do NPC.
    public static final ModelLayerLocation LAYER = new ModelLayerLocation(ModRegistry.id("npc"), "main");

    // Textura 64x64 no layout da skin de jogador.
    private static final Identifier TEXTURE = ModRegistry.id("textures/entity/npc.png");

    public NpcRenderer(EntityRendererProvider.Context context) {
        // 0.5f = tamanho da sombra no chão.
        super(context, new HumanoidModel<>(context.bakeLayer(LAYER)), 0.5f);
    }

    // O formato 3D: o corpo humano dos zumbis, com o MESMO LAYOUT DE TEXTURA da skin de jogador (64x64),
    // incluindo a segunda camada (roupa por cima do corpo).
    // O HumanoidModel sozinho usa o braço e a perna direitos espelhados para os esquerdos, e só tem a
    // segunda camada da cabeça. Aqui o braço e a perna esquerdos ganham as próprias áreas da textura e
    // entram jaqueta, mangas e calças: cubos 0.25 maiores, FILHOS das partes do corpo (andam junto).
    public static LayerDefinition createLayer() {
        MeshDefinition mesh = HumanoidModel.createMesh(CubeDeformation.NONE, 0.0f);
        PartDefinition root = mesh.getRoot();
        CubeDeformation outer = new CubeDeformation(0.25f);

        PartDefinition leftArm = root.addOrReplaceChild("left_arm",
                CubeListBuilder.create().texOffs(32, 48).addBox(-1.0f, -2.0f, -2.0f, 4.0f, 12.0f, 4.0f),
                PartPose.offset(5.0f, 2.0f, 0.0f));
        PartDefinition leftLeg = root.addOrReplaceChild("left_leg",
                CubeListBuilder.create().texOffs(16, 48).addBox(-2.0f, 0.0f, -2.0f, 4.0f, 12.0f, 4.0f),
                PartPose.offset(1.9f, 12.0f, 0.0f));

        root.getChild("body").addOrReplaceChild("jacket",
                CubeListBuilder.create().texOffs(16, 32).addBox(-4.0f, 0.0f, -2.0f, 8.0f, 12.0f, 4.0f, outer),
                PartPose.ZERO);
        root.getChild("right_arm").addOrReplaceChild("right_sleeve",
                CubeListBuilder.create().texOffs(40, 32).addBox(-3.0f, -2.0f, -2.0f, 4.0f, 12.0f, 4.0f, outer),
                PartPose.ZERO);
        leftArm.addOrReplaceChild("left_sleeve",
                CubeListBuilder.create().texOffs(48, 48).addBox(-1.0f, -2.0f, -2.0f, 4.0f, 12.0f, 4.0f, outer),
                PartPose.ZERO);
        root.getChild("right_leg").addOrReplaceChild("right_pants",
                CubeListBuilder.create().texOffs(0, 32).addBox(-2.0f, 0.0f, -2.0f, 4.0f, 12.0f, 4.0f, outer),
                PartPose.ZERO);
        leftLeg.addOrReplaceChild("left_pants",
                CubeListBuilder.create().texOffs(0, 48).addBox(-2.0f, 0.0f, -2.0f, 4.0f, 12.0f, 4.0f, outer),
                PartPose.ZERO);

        return LayerDefinition.create(mesh, 64, 64);
    }

    // "Render state": a cópia dos dados da entidade que o desenho precisa (posição, pose...).
    @Override
    public HumanoidRenderState createRenderState() {
        return new HumanoidRenderState();
    }

    @Override
    public Identifier getTextureLocation(HumanoidRenderState state) {
        return TEXTURE;
    }
}
