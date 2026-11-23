package com.villagemod.client.view;

import com.villagemod.network.OpenVillageViewPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Marker;
import org.jspecify.annotations.Nullable;
import com.mojang.blaze3d.platform.InputConstants;

// Visão isométrica da vila: a câmera sai do jogador e mostra a vila de longe, de cima, na diagonal.
//
// Como funciona:
//  - O Minecraft desenha o mundo a partir da "entidade câmera" (normalmente, o próprio jogador).
//    Criamos uma entidade invisível (Marker), só no cliente, e colocamos a câmera nela.
//  - Isto é uma TELA (Screen): enquanto ela está aberta, o teclado e o mouse não mexem o jogador.
//    Ao fechar (ESC), a câmera volta para o jogador.
//
// Observação: isométrico "de verdade" não tem perspectiva (projeção ortográfica). Fazer isso
// exigiria mexer no código interno de renderização (mixin), então usamos o ÂNGULO isométrico
// clássico, de longe, que dá o mesmo visual de "maquete".
public class IsometricViewScreen extends Screen {

    // Ângulo isométrico: 45° de lado e ~35° para baixo (o ângulo dos jogos isométricos clássicos).
    private static final float PITCH = 35.264f;
    // Distância da câmera até o marco, em "raios da vila". 2.0 = o dobro do raio.
    private static final double DEFAULT_ZOOM = 2.0;
    private static final double MIN_ZOOM = 0.6;
    private static final double MAX_ZOOM = 4.0;

    private final OpenVillageViewPayload village;
    private float yaw = 45.0f;       // de que lado a câmera olha (gira de 90 em 90 com as setas)
    private double zoom = DEFAULT_ZOOM;

    // O que precisamos guardar para devolver tudo como estava ao sair.
    @Nullable
    private Marker camera;
    @Nullable
    private Entity previousCamera;
    private boolean hudWasHidden;

    public IsometricViewScreen(OpenVillageViewPayload village) {
        super(Component.literal(village.name()));
        this.village = village;
    }

    // Chamado ao abrir a tela (e de novo se a janela mudar de tamanho).
    @Override
    protected void init() {
        Minecraft client = Minecraft.getInstance();
        if (camera != null || client.level == null) {
            return; // já está ativa (foi só a janela que mudou de tamanho)
        }
        // A "câmera": um Marker, entidade invisível do próprio jogo, que NÃO é adicionada ao mundo.
        // Ela só existe aqui no cliente, como um ponto com posição e direção.
        camera = new Marker(EntityTypes.MARKER, client.level);
        previousCamera = client.getCameraEntity();
        client.setCameraEntity(camera);

        // Esconde o HUD (barra de itens, corações...), igual a apertar F1.
        hudWasHidden = client.gui.hud.isHidden();
        if (!hudWasHidden) {
            client.gui.hud.toggle();
        }
        updateCamera();
    }

    // Coloca a câmera no ângulo isométrico, olhando para o marco.
    private void updateCamera() {
        if (camera == null) {
            return;
        }
        double distance = Math.max(village.radius(), 8) * zoom;
        double yawRad = Math.toRadians(yaw);
        double pitchRad = Math.toRadians(PITCH);

        // Direção em que a câmera olha (matemática do próprio Minecraft para yaw/pitch).
        double dirX = -Math.sin(yawRad) * Math.cos(pitchRad);
        double dirY = -Math.sin(pitchRad);
        double dirZ = Math.cos(yawRad) * Math.cos(pitchRad);

        // A câmera fica "distance" blocos ATRÁS do marco, nessa direção (por isso o menos).
        double targetX = village.x() + 0.5;
        double targetY = village.y() + 0.5;
        double targetZ = village.z() + 0.5;
        camera.snapTo(targetX - dirX * distance, targetY - dirY * distance, targetZ - dirZ * distance, yaw, PITCH);
        // Sem isto, o jogo "desliza" a câmera da posição antiga até a nova (interpolação).
        camera.setOldPosAndRot();
    }

    // Setas esquerda/direita: gira a vista 90°.
    @Override
    public boolean keyPressed(KeyEvent event) {
        if (event.key() == InputConstants.KEY_LEFT) {
            yaw -= 90.0f;
            updateCamera();
            return true;
        }
        if (event.key() == InputConstants.KEY_RIGHT) {
            yaw += 90.0f;
            updateCamera();
            return true;
        }
        return super.keyPressed(event); // ESC e o resto: comportamento normal de tela
    }

    // Roda do mouse: aproxima ou afasta.
    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        zoom = Math.clamp(zoom - scrollY * 0.2, MIN_ZOOM, MAX_ZOOM);
        updateCamera();
        return true;
    }

    // Fundo: NADA. Telas normais escurecem e desfocam o mundo; aqui queremos ver o mundo limpo.
    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
    }

    // O que é desenhado por cima do mundo: o nome da vila e as dicas de controle.
    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);
        graphics.centeredText(font, title, width / 2, 12, 0xFFFFFFFF);
        graphics.centeredText(font, Component.translatable("screen.villagemod.village_view.hint"), width / 2, height - 20, 0xFFCCCCCC);
    }

    // false = o jogo NÃO pausa com esta tela aberta (os moradores continuam andando).
    @Override
    public boolean isPauseScreen() {
        return false;
    }

    // Chamado quando a tela fecha (ESC, ou outra tela abrindo por cima): devolve tudo como estava.
    @Override
    public void removed() {
        Minecraft client = Minecraft.getInstance();
        if (camera != null) {
            client.setCameraEntity(previousCamera != null ? previousCamera : client.player);
            camera = null;
        }
        if (!hudWasHidden && client.gui.hud.isHidden()) {
            client.gui.hud.toggle();
        }
        super.removed();
    }
}
