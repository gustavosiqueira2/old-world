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

    // Ângulo: 45° de lado (yaw) e 45° para baixo (pitch), como nos jogos isométricos de estratégia.
    private static final float PITCH = 45.0f;
    // Margem em volta da vila no enquadramento inicial: 1.15 = 15% a mais que o raio.
    private static final double FRAME_MARGIN = 1.15;
    // Zoom é um MULTIPLICADOR em cima da distância calculada: 1.0 = a vila inteira na tela.
    private static final double MIN_ZOOM = 0.3;
    private static final double MAX_ZOOM = 3.0;
    private static final double ZOOM_STEP = 0.1;

    private final OpenVillageViewPayload village;
    private float yaw = 45.0f;       // de que lado a câmera olha (gira de 90 em 90 com as setas)
    private double zoom = 1.0;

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
        if (client.level == null) {
            return;
        }
        if (camera != null) {
            // Já está ativa: foi só a janela que mudou de tamanho. Recalcula o enquadramento,
            // porque o formato da janela (largura x altura) entra na conta.
            updateCamera();
            return;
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
        double distance = frameDistance() * zoom;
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

    // A que distância a câmera precisa ficar para a vila inteira (+ margem) caber na tela?
    //
    // A ideia: imagine uma bola de raio R em volta do marco (R = raio da vila + margem).
    // A câmera enxerga um "cone" com meia-abertura de A graus. A bola cabe no cone quando
    //     distância = R / sen(A)
    // A tela é mais larga que alta, então o cone é mais estreito na vertical: usamos o
    // MENOR dos dois ângulos (vertical ou horizontal), para caber nas duas direções.
    private double frameDistance() {
        Minecraft client = Minecraft.getInstance();
        double radius = Math.max(village.radius(), 8) * FRAME_MARGIN;

        // FOV do jogador (configuração "Campo de visão"): é a abertura VERTICAL, em graus.
        double halfVertical = Math.toRadians(client.options.fov().get() / 2.0);
        // Abertura horizontal: depende do formato da janela (largura / altura).
        double aspect = (double) client.getWindow().getWidth() / Math.max(1, client.getWindow().getHeight());
        double halfHorizontal = Math.atan(Math.tan(halfVertical) * aspect);

        double halfAngle = Math.min(halfVertical, halfHorizontal);
        return radius / Math.sin(halfAngle);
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
        // Rodar para frente (scrollY positivo) aproxima: diminui o multiplicador de distância.
        zoom = Math.clamp(zoom - scrollY * ZOOM_STEP, MIN_ZOOM, MAX_ZOOM);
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
