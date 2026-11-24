package com.villagemod.client.render;

import com.villagemod.content.entity.SettlerEntity;
import com.villagemod.core.village.SettlerKind;
import com.villagemod.registry.ModRegistry;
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
import net.minecraft.resources.Identifier;

import java.util.EnumMap;
import java.util.Map;

// Desenha o Morador na tela. Só existe no cliente (o servidor não desenha nada).
// HumanoidMobRenderer já sabe desenhar um corpo humano: cabeça, tronco, braços e pernas,
// com animação de andar e de olhar. Nós só dizemos qual modelo e qual textura usar.
public class SettlerRenderer extends HumanoidMobRenderer<SettlerEntity, SettlerRenderState, HumanoidModel<SettlerRenderState>> {

    // "Camada de modelo": o nome pelo qual o jogo encontra o formato 3D do morador.
    public static final ModelLayerLocation LAYER = new ModelLayerLocation(ModRegistry.id("settler"), "main");

    // Prefixo da cultura no nome dos arquivos, no padrão (inicial da cultura)_(função)_(complemento):
    // "e_skin_" = Egito, skin. Por enquanto todos os moradores são egípcios; no épico 8 o prefixo
    // vai sair da cultura da vila do morador.
    private static final String SKIN_PREFIX = "e_skin_";

    // Todas as texturas, montadas uma vez só: textures/entity/settler/e_skin_<tipo>_<número>.png
    // Exemplo: TEXTURES.get(WOMAN)[1] = "textures/entity/settler/e_skin_woman_2.png"
    private static final Map<SettlerKind, Identifier[]> TEXTURES = new EnumMap<>(SettlerKind.class);

    static {
        for (SettlerKind kind : SettlerKind.values()) {
            Identifier[] variants = new Identifier[SettlerKind.TEXTURE_VARIANTS];
            for (int i = 0; i < variants.length; i++) {
                variants[i] = ModRegistry.id("textures/entity/settler/" + SKIN_PREFIX + kind.id() + "_" + (i + 1) + ".png");
            }
            TEXTURES.put(kind, variants);
        }
    }

    public SettlerRenderer(EntityRendererProvider.Context context) {
        // 0.5f = tamanho da sombra no chão.
        super(context, new HumanoidModel<>(context.bakeLayer(LAYER)), 0.5f);
    }

    // O formato 3D: o corpo humano dos zumbis, com o MESMO LAYOUT DE TEXTURA da skin de jogador
    // (64x64), incluindo a segunda camada (roupa por cima do corpo).
    //
    // O HumanoidModel sozinho só tem a segunda camada da cabeça (o "chapéu") e usa o braço e a perna
    // direitos espelhados para os esquerdos. Aqui:
    //  1) o braço e a perna ESQUERDOS ganham as próprias áreas da textura (32,48 e 16,48), como no jogador;
    //  2) entram as partes da segunda camada: jaqueta, mangas e calças. Elas são cubos 0.25 maiores
    //     em volta do corpo e são FILHAS das partes do corpo, então andam e balançam junto sem
    //     precisar de nenhuma animação nova.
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
