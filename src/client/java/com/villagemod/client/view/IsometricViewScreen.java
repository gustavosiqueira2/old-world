package com.villagemod.client.view;

import com.mojang.blaze3d.platform.InputConstants;
import com.villagemod.network.OpenVillageViewPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Marker;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

// Visão isométrica da vila, estilo jogo de estratégia (RTS): a câmera sai do jogador e mostra
// a vila de longe, de cima, na diagonal, com uma "lente teleobjetiva" (FOV bem fechado).
//
// Como funciona:
//  - O Minecraft desenha o mundo a partir da "entidade câmera" (normalmente, o próprio jogador).
//    Criamos uma entidade invisível (Marker), só no cliente, e colocamos a câmera nela.
//  - O FOV é trocado pelo mixin client/mixin/CameraMixin enquanto esta tela está aberta.
//    FOV fechado + câmera longe = imagem "comprimida", quase sem perspectiva, como nos RTS clássicos.
//  - Isto é uma TELA (Screen): enquanto ela está aberta, o teclado e o mouse não mexem o jogador.
//    Ao fechar (ESC), a câmera e o FOV voltam ao normal.
//  - Os painéis (inventário e construções) ficam em VillagePanels, porque também aparecem no HUD
//    quando estão fixados. Esta tela só tem os botões que abrem cada painel.
public class IsometricViewScreen extends Screen {

    // Ângulo: 45° de lado (yaw) e 45° para baixo (pitch).
    private static final float PITCH = 45.0f;
    // FOV desejado (em graus). Quanto menor, mais "flat" a imagem (e mais longe a câmera precisa ficar).
    private static final double TARGET_FOV = 20.0;
    private static final double MAX_FOV = 70.0;
    // A câmera não pode ficar mais longe que esta fração da distância de renderização,
    // senão a vila começa a sumir na névoa. Se passar, o FOV abre um pouco (veja chooseFov).
    private static final double MAX_DISTANCE_FRACTION = 0.6;
    // Margem em volta da vila no enquadramento inicial: 1.1 = 10% a mais que o raio.
    private static final double FRAME_MARGIN = 1.1;
    // Zoom é um MULTIPLICADOR em cima da distância calculada: 1.0 = a vila inteira na tela.
    private static final double MIN_ZOOM = 0.3;
    private static final double MAX_ZOOM = 1.5;
    private static final double ZOOM_STEP = 0.1;
    // Giro lento: graus por tick (20 ticks por segundo). 2° = 40° por segundo, uma volta em 9 segundos.
    private static final float ROTATION_SPEED = 2.0f;

    // Botões do canto inferior esquerdo.
    private static final int BUTTON_SIZE = 20;
    // Criado na hora de desenhar, não num campo static (veja VillagePanels.constructionIcon).
    private static ItemStack chestIcon() {
        return new ItemStack(Items.CHEST);
    }

    // A tela de visão aberta agora (ou null). O CameraMixin pergunta isto a cada quadro.
    @Nullable
    private static IsometricViewScreen active;

    private final OpenVillageViewPayload village;
    private float yaw = 45.0f;       // de que lado a câmera olha (gira devagar segurando as setas ou A/D)
    private double zoom = 1.0;
    private double fov = TARGET_FOV;

    @Nullable
    private Button inventoryButton;
    @Nullable
    private Button tasksButton;
    @Nullable
    private Button residentsButton;
    @Nullable
    private Button needsButton;

    // O que precisamos guardar para devolver tudo como estava ao sair.
    @Nullable
    private Marker camera;
    @Nullable
    private Entity previousCamera;
    private boolean hudWasHidden;

    public IsometricViewScreen(OpenVillageViewPayload village) {
        super(Component.literal(village.name()));
        this.village = village;
        VillagePanels.showVillage(village.villageId(), village.name());
    }

    @Nullable
    public static IsometricViewScreen active() {
        return active;
    }

    public float fov() {
        return (float) fov;
    }

    public int villageId() {
        return village.villageId();
    }

    // Abrir/fechar os painéis (o que os botões fazem). Públicos para os testes automáticos.
    public void toggleInventory() {
        VillagePanels.toggleInventory();
    }

    public void toggleTasks() {
        VillagePanels.toggleTasks();
    }

    public void toggleResidents() {
        VillagePanels.toggleResidents();
    }

    public void toggleNeeds() {
        VillagePanels.toggleNeeds();
    }

    public void toggleMaterials() {
        VillagePanels.toggleAllMaterials();
    }

    // Chamado ao abrir a tela (e de novo se a janela mudar de tamanho).
    @Override
    protected void init() {
        Minecraft client = Minecraft.getInstance();
        if (client.level == null) {
            return;
        }
        if (camera == null) {
            // A "câmera": um Marker, entidade invisível do próprio jogo, que NÃO é adicionada ao mundo.
            camera = new Marker(EntityTypes.MARKER, client.level);
            previousCamera = client.getCameraEntity();
            client.setCameraEntity(camera);

            // Esconde o HUD (barra de itens, corações...), igual a apertar F1.
            hudWasHidden = client.gui.hud.isHidden();
            if (!hudWasHidden) {
                client.gui.hud.toggle();
            }
            active = this;
        }
        // Na abertura e a cada mudança de tamanho da janela: escolhe o FOV e reposiciona.
        fov = chooseFov();
        updateCamera();

        // Botões no canto inferior esquerdo. O texto fica vazio porque desenhamos o ícone por cima
        // (em extractRenderState). O tooltip aparece ao passar o mouse.
        // (init roda de novo quando a janela muda de tamanho, e o jogo apaga os botões antes:
        //  por isso os botões são criados aqui, toda vez.)
        inventoryButton = addRenderableWidget(Button.builder(Component.empty(), button -> VillagePanels.toggleInventory())
                .bounds(8, height - BUTTON_SIZE - 8, BUTTON_SIZE, BUTTON_SIZE)
                .tooltip(Tooltip.create(Component.translatable("screen.villagemod.village_view.inventory")))
                .build());
        tasksButton = addRenderableWidget(Button.builder(Component.empty(), button -> VillagePanels.toggleTasks())
                .bounds(8 + BUTTON_SIZE + 4, height - BUTTON_SIZE - 8, BUTTON_SIZE, BUTTON_SIZE)
                .tooltip(Tooltip.create(Component.translatable("screen.villagemod.village_view.tasks_button")))
                .build());
        residentsButton = addRenderableWidget(Button.builder(Component.empty(), button -> VillagePanels.toggleResidents())
                .bounds(8 + (BUTTON_SIZE + 4) * 2, height - BUTTON_SIZE - 8, BUTTON_SIZE, BUTTON_SIZE)
                .tooltip(Tooltip.create(Component.translatable("screen.villagemod.village_view.residents_button")))
                .build());
        needsButton = addRenderableWidget(Button.builder(Component.empty(), button -> VillagePanels.toggleNeeds())
                .bounds(8 + (BUTTON_SIZE + 4) * 3, height - BUTTON_SIZE - 8, BUTTON_SIZE, BUTTON_SIZE)
                .tooltip(Tooltip.create(Component.translatable("screen.villagemod.village_view.needs_button")))
                .build());
    }

    // Coloca a câmera no ângulo isométrico, olhando para o marco, DE UMA VEZ (sem deslizar).
    // Usado ao abrir a visão, no zoom e ao redimensionar a janela.
    private void updateCamera() {
        placeCamera(false);
    }

    // Roda 20 vezes por segundo. Com a seta (ou A/D) SEGURADA, gira a câmera um pouquinho por tick.
    @Override
    public void tick() {
        super.tick();
        if (camera == null) {
            return;
        }
        // Antes de mexer: a posição atual vira a "anterior". Entre um tick e outro, o Minecraft
        // desenha o meio-termo entre a anterior e a nova (interpolação). É isso que deixa o giro
        // suave, mesmo a rotação mudando só 20 vezes por segundo.
        camera.setOldPosAndRot();
        boolean left = InputConstants.isKeyDown(InputConstants.KEY_LEFT) || InputConstants.isKeyDown(InputConstants.KEY_A);
        boolean right = InputConstants.isKeyDown(InputConstants.KEY_RIGHT) || InputConstants.isKeyDown(InputConstants.KEY_D);
        if (left != right) { // só uma das duas (as duas juntas se anulam)
            yaw += right ? ROTATION_SPEED : -ROTATION_SPEED;
            placeCamera(true);
        }
    }

    // smooth = false: teletransporta a câmera (snapTo também iguala a posição "anterior", sem deslizar).
    // smooth = true: só muda a posição e a direção; a "anterior" (guardada no tick) faz a interpolação.
    private void placeCamera(boolean smooth) {
        if (camera == null) {
            return;
        }
        double distance = frameDistance(fov) * zoom;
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
        double x = targetX - dirX * distance;
        double y = targetY - dirY * distance;
        double z = targetZ - dirZ * distance;
        if (smooth) {
            camera.setPos(x, y, z);
            camera.setYRot(yaw);
            camera.setXRot(PITCH);
        } else {
            camera.snapTo(x, y, z, yaw, PITCH);
        }
    }

    // Escolhe o FOV: o mais fechado possível (TARGET_FOV), desde que a câmera não precise ficar
    // além do limite da distância de renderização. Se precisar, abre o FOV de grau em grau.
    private double chooseFov() {
        Minecraft client = Minecraft.getInstance();
        double maxDistance = client.options.getEffectiveRenderDistance() * 16 * MAX_DISTANCE_FRACTION;
        for (double candidate = TARGET_FOV; candidate < MAX_FOV; candidate += 1.0) {
            if (frameDistance(candidate) <= maxDistance) {
                return candidate;
            }
        }
        return MAX_FOV;
    }

    // A que distância a câmera precisa ficar para a vila inteira (+ margem) caber na tela,
    // com um FOV (vertical, em graus) igual a "fovDegrees"?
    //
    // Vista de cima a 45°, o círculo da vila vira uma ELIPSE na tela:
    //   - na horizontal ela continua com o raio inteiro (R);
    //   - na vertical ela fica "achatada": R x sen(45°), cerca de 70% de R.
    // Cada metade da tela enxerga até tan(meia-abertura) x distância. Então:
    //   cabe na largura quando distância >= R / tan(meia-abertura horizontal)
    //   cabe na altura  quando distância >= R x sen(pitch) / tan(meia-abertura vertical)
    // e usamos a maior das duas (tem que caber nas duas direções).
    private double frameDistance(double fovDegrees) {
        Minecraft client = Minecraft.getInstance();
        double radius = Math.max(village.radius(), 8) * FRAME_MARGIN;

        double halfVertical = Math.toRadians(fovDegrees / 2.0);
        double aspect = (double) client.getWindow().getWidth() / Math.max(1, client.getWindow().getHeight());
        double halfHorizontal = Math.atan(Math.tan(halfVertical) * aspect);

        double fitWidth = radius / Math.tan(halfHorizontal);
        double fitHeight = radius * Math.sin(Math.toRadians(PITCH)) / Math.tan(halfVertical);
        return Math.max(fitWidth, fitHeight);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        // ESC tira primeiro a construção selecionada, depois fecha os painéis SOLTOS (os fixados
        // ficam). Sem nada para fechar: sai da visão.
        if (event.key() == InputConstants.KEY_ESCAPE
                && (BuildingHighlight.deselect() || VillagePanels.closeUnpinned())) {
            return true;
        }
        // (O giro com setas/A/D é feito no tick, enquanto a tecla estiver SEGURADA.)
        return super.keyPressed(event); // ESC e o resto: comportamento normal de tela
    }

    // Clique: primeiro os painéis (alfinetes, prioridades, linha "Materiais"), depois os botões.
    // event.button(): 0 = esquerdo, 1 = direito (o direito diminui a prioridade).
    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (VillagePanels.mouseClicked(event.x(), event.y(), event.button())) {
            return true;
        }
        if (super.mouseClicked(event, doubleClick)) {
            return true; // um dos botões
        }
        // Clique no mundo: seleciona a construção embaixo do mouse (no chão vazio, tira a seleção).
        // O painel de informações aparece no canto inferior direito.
        // Aceita os DOIS botões: no computador do usuário o clique esquerdo chega ao jogo como botão 1
        // (visto no log), e no mundo o botão direito não tinha outra função.
        return (event.button() == 0 || event.button() == 1) && BuildingHighlight.selectHovered();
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

    // O que é desenhado por cima do mundo: botões, nome da vila, dicas e os painéis abertos.
    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        // Depois de um clique, o jogo deixa o botão "em foco" (com borda branca) para sempre.
        // Tiramos esse foco e desenhamos NOSSA borda branca só nos botões com painel aberto
        // (o foco não serviria: só um botão pode ter foco, e os dois painéis podem estar abertos juntos).
        if (getFocused() == inventoryButton || getFocused() == tasksButton || getFocused() == residentsButton
                || getFocused() == needsButton) {
            setFocused(null);
        }
        // Silhueta da construção selecionada / embaixo do mouse, antes de tudo (fica por baixo dos painéis).
        BuildingHighlight.extractOutline(graphics, fov);
        super.extractRenderState(graphics, mouseX, mouseY, partialTick); // desenha os botões
        // (O nome da vila fica no painel da vila, no canto superior esquerdo.)
        // As dicas ficam centralizadas no espaço À DIREITA dos botões (centralizadas na tela inteira,
        // elas passavam por baixo do 4º botão). Texto de 8px alinhado com o meio dos botões.
        int hintLeft = needsButton.getX() + BUTTON_SIZE + 8;
        int hintY = height - 8 - BUTTON_SIZE / 2 - 4;
        graphics.centeredText(font, Component.translatable("screen.villagemod.village_view.hint"),
                (hintLeft + width) / 2, hintY, 0xFFCCCCCC);

        // Ícones por cima dos botões (um item desenhado ocupa 16x16; o botão tem 20x20)
        // e a borda branca quando o painel daquele botão está aberto.
        extractButtonIcon(graphics, inventoryButton, chestIcon(), VillagePanels.inventoryOpen());
        extractButtonIcon(graphics, tasksButton, VillagePanels.constructionIcon(), VillagePanels.tasksOpen());
        extractButtonIcon(graphics, residentsButton, VillagePanels.residentsIcon(), VillagePanels.residentsOpen());
        extractButtonIcon(graphics, needsButton, VillagePanels.needsIcon(), VillagePanels.needsOpen());

        VillagePanels.extract(graphics, font, width, height, true, mouseX, mouseY);
        BuildingInfoPanel.extract(graphics, font, width, height); // construção clicada (canto inferior direito)

        // Destaque da construção embaixo do mouse (o contorno é desenhado no mundo, pelo BuildingHighlight).
        // Com o mouse em cima de um botão, não destaca nada.
        boolean overButton = (inventoryButton != null && inventoryButton.isMouseOver(mouseX, mouseY))
                || (tasksButton != null && tasksButton.isMouseOver(mouseX, mouseY))
                || (residentsButton != null && residentsButton.isMouseOver(mouseX, mouseY))
                || (needsButton != null && needsButton.isMouseOver(mouseX, mouseY));
        if (overButton) {
            BuildingHighlight.updateHover(-1, -1, 0, 0, fov);
        } else {
            BuildingHighlight.updateHover(mouseX, mouseY, width, height, fov);
        }
    }

    private static void extractButtonIcon(GuiGraphicsExtractor graphics, @Nullable Button button, ItemStack icon, boolean open) {
        if (button == null) {
            return;
        }
        graphics.item(icon, button.getX() + 2, button.getY() + 2);
        if (open) {
            graphics.outline(button.getX(), button.getY(), BUTTON_SIZE, BUTTON_SIZE, 0xFFFFFFFF);
        }
    }

    // false = o jogo NÃO pausa com esta tela aberta (os moradores continuam andando).
    @Override
    public boolean isPauseScreen() {
        return false;
    }

    // Chamado quando a tela fecha (ESC, ou outra tela abrindo por cima): devolve tudo como estava.
    // Os painéis FIXADOS continuam aparecendo no HUD (veja VillagePanels).
    @Override
    public void removed() {
        Minecraft client = Minecraft.getInstance();
        if (active == this) {
            active = null; // o mixin para de trocar o FOV
            BuildingHighlight.clear();
        }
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
