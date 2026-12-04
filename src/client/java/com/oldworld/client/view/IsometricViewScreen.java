package com.oldworld.client.view;

import com.mojang.blaze3d.platform.InputConstants;
import com.oldworld.network.OpenVillageViewPayload;
import net.minecraft.client.CloudStatus;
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
    // FOV máximo: só chega perto disso com o zoom bem afastado (veja chooseFov).
    private static final double MAX_FOV = 100.0;
    // A câmera não pode ficar mais longe que esta fração da distância de renderização,
    // senão a vila começa a sumir na névoa. Se passar, o FOV abre um pouco (veja chooseFov).
    private static final double MAX_DISTANCE_FRACTION = 0.6;
    // Margem em volta da vila no enquadramento inicial: 1.1 = 10% a mais que o raio.
    private static final double FRAME_MARGIN = 1.1;
    // Zoom é um MULTIPLICADOR em cima da distância calculada: 1.0 = a vila inteira na tela.
    // Até 3.0 = três vezes mais longe (pedido do usuário: afastar bem mais).
    private static final double MIN_ZOOM = 0.3;
    private static final double MAX_ZOOM = 3.0;
    private static final double ZOOM_STEP = 0.15;
    // Giro lento: graus por tick (20 ticks por segundo). 2° = 40° por segundo, uma volta em 9 segundos.
    private static final float ROTATION_SPEED = 2.0f;
    // Andar com WASD: fração do raio enquadrado por tick (com o zoom afastado anda mais rápido, porque
    // a tela mostra mais chão). 0.025 = numa vila de raio 64, ~2 blocos por tick.
    private static final double PAN_SPEED = 0.025;
    // Até onde o ponto olhado pode ir além do raio da vila (blocos). Mais longe o chão nem está carregado.
    private static final int PAN_LIMIT_EXTRA = 32;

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
    private float yaw = 45.0f;       // de que lado a câmera olha (gira devagar segurando Q/E)
    // O ponto do chão que a câmera olha (começa no marco; WASD/setas movem). A altura fica a do marco.
    private double focusX;
    private double focusZ;
    private double zoom = 1.0;
    private double fov = TARGET_FOV;

    // A opção de nuvens do jogador antes de abrir a visão (null = a visão não mexeu nela).
    @Nullable
    private CloudStatus previousClouds;
    @Nullable
    private Button inventoryButton;
    @Nullable
    private Button tasksButton;
    @Nullable
    private Button needsButton;
    // (A barra de construção, embaixo no centro, é desenhada e clicada pelo BuildMenu.)

    // O que precisamos guardar para devolver tudo como estava ao sair.
    @Nullable
    private Marker camera;
    @Nullable
    private Entity previousCamera;
    private boolean hudWasHidden;

    // Dica dos comandos: fica inteira por HINT_VISIBLE_MS e depois some aos poucos em HINT_FADE_MS.
    // (Pedido do usuário: começa a sumir aos 2,5 s e some de vez aos 2,8 s.)
    private static final long HINT_VISIBLE_MS = 2500;
    private static final long HINT_FADE_MS = 300;
    // Qual dica está na tela e quando ela apareceu (relógio do sistema, em milissegundos).
    @Nullable
    private String shownHintKey;
    private long hintShownAt;

    // Opacidade da dica agora: 255 = inteira, 0 = sumiu.
    private int hintAlpha() {
        long elapsed = System.currentTimeMillis() - hintShownAt;
        if (elapsed <= HINT_VISIBLE_MS) return 255;
        // Fração do sumiço que já passou (0.0 a 1.0), e o alfa cai em linha reta junto.
        double fade = (double) (elapsed - HINT_VISIBLE_MS) / HINT_FADE_MS;
        return (int) Math.round(255 * Math.max(0.0, 1.0 - fade));
    }

    public IsometricViewScreen(OpenVillageViewPayload village) {
        super(Component.literal(village.name()));
        this.village = village;
        this.focusX = village.x() + 0.5;
        this.focusZ = village.z() + 0.5;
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

    // A vila da visão (centro e raio), para o círculo do raio no chão.
    public OpenVillageViewPayload village() {
        return village;
    }

    // Abrir/fechar os painéis (o que os botões fazem). Públicos para os testes automáticos.
    public void toggleInventory() {
        VillagePanels.toggleInventory();
    }

    public void toggleTasks() {
        VillagePanels.toggleTasks();
    }

    public void toggleNeeds() {
        VillagePanels.toggleNeeds();
    }

    // Abre/fecha um grupo da barra de construção (BuildMenu.GROUP_BUILD / GROUP_WORK). Público para os testes.
    public void toggleBuildGroup(String group) {
        BuildMenu.toggleGroup(group);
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
            // Sem nuvens na visão de cima (pedido do usuário): elas tapavam a vila. Guarda a opção do
            // jogador para devolver ao sair. (Só muda o valor em memória, não regrava o options.txt.)
            // Quem quiser as nuvens liga "Nuvens na visão da vila" nas configurações do mod (K).
            if (!com.oldworld.client.settings.ClientSettings.cloudsInCityView()) {
                previousClouds = client.options.cloudStatus().get();
                client.options.cloudStatus().set(CloudStatus.OFF);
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
                .tooltip(Tooltip.create(Component.translatable("screen.oldworld.village_view.inventory")))
                .build());
        tasksButton = addRenderableWidget(Button.builder(Component.empty(), button -> VillagePanels.toggleTasks())
                .bounds(8 + BUTTON_SIZE + 4, height - BUTTON_SIZE - 8, BUTTON_SIZE, BUTTON_SIZE)
                .tooltip(Tooltip.create(Component.translatable("screen.oldworld.village_view.tasks_button")))
                .build());
        needsButton = addRenderableWidget(Button.builder(Component.empty(), button -> VillagePanels.toggleNeeds())
                .bounds(8 + (BUTTON_SIZE + 4) * 2, height - BUTTON_SIZE - 8, BUTTON_SIZE, BUTTON_SIZE)
                .tooltip(Tooltip.create(Component.translatable("screen.oldworld.village_view.needs_button")))
                .build());
    }

    // Coloca a câmera no ângulo isométrico, olhando para o marco, DE UMA VEZ (sem deslizar).
    // Usado ao abrir a visão, no zoom e ao redimensionar a janela.
    private void updateCamera() {
        placeCamera(false);
    }

    // Roda 20 vezes por segundo. Teclas SEGURADAS: Q/E giram em volta do ponto olhado; WASD (ou setas)
    // andam com o ponto, sempre em relação à tela (W = para "cima" da tela), sem mudar o ângulo.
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
        boolean moved = false;
        boolean turnLeft = InputConstants.isKeyDown(InputConstants.KEY_Q);
        boolean turnRight = InputConstants.isKeyDown(InputConstants.KEY_E);
        if (turnLeft != turnRight) { // só uma das duas (as duas juntas se anulam)
            yaw += turnRight ? ROTATION_SPEED : -ROTATION_SPEED;
            moved = true;
        }
        int forward = (held(InputConstants.KEY_W, InputConstants.KEY_UP) ? 1 : 0)
                - (held(InputConstants.KEY_S, InputConstants.KEY_DOWN) ? 1 : 0);
        int right = (held(InputConstants.KEY_D, InputConstants.KEY_RIGHT) ? 1 : 0)
                - (held(InputConstants.KEY_A, InputConstants.KEY_LEFT) ? 1 : 0);
        if (forward != 0 || right != 0) {
            pan(forward, right);
            moved = true;
        }
        if (moved) {
            placeCamera(true);
        }
    }

    private static boolean held(int key, int otherKey) {
        return InputConstants.isKeyDown(key) || InputConstants.isKeyDown(otherKey);
    }

    // Anda com o ponto olhado no chão. "Frente" = para onde a câmera olha, só na horizontal
    // (no Minecraft, yaw 0 olha para +Z; a direita dela é -X).
    private void pan(int forward, int right) {
        double yawRad = Math.toRadians(yaw);
        double frontX = -Math.sin(yawRad);
        double frontZ = Math.cos(yawRad);
        double rightX = -Math.cos(yawRad);
        double rightZ = -Math.sin(yawRad);
        double length = Math.sqrt(forward * forward + right * right); // diagonal não anda mais rápido
        double step = Math.max(village.radius(), 8) * FRAME_MARGIN * zoom * PAN_SPEED / length;
        focusX += (frontX * forward + rightX * right) * step;
        focusZ += (frontZ * forward + rightZ * right) * step;
        // Não deixa ir longe demais da vila (fica dentro de um círculo em volta do marco).
        double centerX = village.x() + 0.5;
        double centerZ = village.z() + 0.5;
        double limit = village.radius() + PAN_LIMIT_EXTRA;
        double dx = focusX - centerX;
        double dz = focusZ - centerZ;
        double distance = Math.sqrt(dx * dx + dz * dz);
        if (distance > limit) {
            focusX = centerX + dx / distance * limit;
            focusZ = centerZ + dz / distance * limit;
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

        // A câmera fica "distance" blocos ATRÁS do ponto olhado, nessa direção (por isso o menos).
        double targetX = focusX;
        double targetY = village.y() + 0.5;
        double targetZ = focusZ;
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
        // Com o zoom: afastar (zoom > 1) é ver MAIS área. Enquanto cabe, a câmera só vai mais longe; quando
        // passaria do limite (a vila sumiria fora da distância de renderização), o FOV abre no lugar dela.
        for (double candidate = TARGET_FOV; candidate < MAX_FOV; candidate += 1.0) {
            if (frameDistance(candidate) * zoom <= maxDistance) {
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
        // (Posicionando uma planta, o ESC só cancela e volta para o painel de construção. O painel
        //  de construção, que fica por cima de tudo, fecha antes dos outros.)
        if (event.key() == InputConstants.KEY_ESCAPE
                && (PlacementMode.cancel() || RoadMode.cancel() || BuildingHighlight.deselect() || BuildMenu.close()
                || VillagePanels.closeUnpinned())) {
            return true;
        }
        // (Girar com Q/E e andar com WASD/setas é feito no tick, enquanto a tecla estiver SEGURADA.)
        return super.keyPressed(event); // ESC e o resto: comportamento normal de tela
    }

    // Clique: primeiro os painéis (alfinetes, prioridades, linha "Materiais"), depois os botões.
    // event.button(): no 26.3 a numeração é a do SDL: InputConstants.MOUSE_BUTTON_LEFT (1) e
    // MOUSE_BUTTON_RIGHT (3). (Antes o código achava que o esquerdo era 0 e o direito 1.)
    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        // A barra de construção vem antes de tudo (também posicionando: dá para trocar de planta ou desistir).
        if (BuildMenu.mouseClicked(event.x(), event.y(), village.villageId())) {
            return true;
        }
        // Posicionando uma planta (H6.3): os botões da tela continuam funcionando; no resto, o esquerdo
        // COMEÇA um arraste (confirma ao soltar: sem mexer = uma construção, arrastando = uma área cheia
        // delas) e o direito cancela (volta para o painel de construção).
        if (PlacementMode.active()) {
            if (super.mouseClicked(event, doubleClick) || PlacementInfoPanel.isMouseOver(event.x(), event.y())) {
                return true; // um botão, ou clique no painel de informações (não vai para o mundo)
            }
            if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
                PlacementMode.beginDrag();
            } else if (event.button() == InputConstants.MOUSE_BUTTON_RIGHT) {
                PlacementMode.cancel();
            }
            return true;
        }
        // Modo rua: os botões continuam funcionando; o esquerdo começa a rua (faz ao soltar), o direito sai.
        if (RoadMode.active()) {
            if (super.mouseClicked(event, doubleClick) || PlacementInfoPanel.isMouseOver(event.x(), event.y())) {
                return true;
            }
            if (event.button() == InputConstants.MOUSE_BUTTON_LEFT && doubleClick && RoadMode.overBuilding()) {
                RoadMode.surround(); // duplo clique numa construção: cerca ela (e as coladas) de rua
            } else if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
                RoadMode.beginDrag();
            } else if (event.button() == InputConstants.MOUSE_BUTTON_RIGHT) {
                RoadMode.cancel();
            }
            return true;
        }
        // O painel de informações é desenhado POR CIMA dos outros painéis: o botão dele vem antes.
        if (event.button() == InputConstants.MOUSE_BUTTON_LEFT && BuildingInfoPanel.mouseClicked(event.x(), event.y())) {
            return true; // botão "Cancelar obra" (H6.4)
        }
        if (VillagePanels.mouseClicked(event.x(), event.y(), event.button())) {
            return true;
        }
        if (super.mouseClicked(event, doubleClick)) {
            return true; // um dos botões
        }
        // Clique no mundo: seleciona a construção embaixo do mouse (no chão vazio, tira a seleção).
        // O painel de informações aparece no canto inferior direito. Esquerdo ou direito.
        return (event.button() == InputConstants.MOUSE_BUTTON_LEFT || event.button() == InputConstants.MOUSE_BUTTON_RIGHT)
                && BuildingHighlight.selectHovered();
    }

    // Soltou o esquerdo arrastando uma área (ou num clique simples): confirma.
    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (PlacementMode.active() && PlacementMode.dragging() && event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
            PlacementMode.confirm();
            return true;
        }
        if (RoadMode.active() && RoadMode.dragging() && event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
            RoadMode.confirm();
            return true;
        }
        return super.mouseReleased(event);
    }

    // Roda do mouse: aproxima ou afasta.
    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        // Rodar para frente (scrollY positivo) aproxima: diminui o multiplicador de distância.
        zoom = Math.clamp(zoom - scrollY * ZOOM_STEP, MIN_ZOOM, MAX_ZOOM);
        fov = chooseFov(); // afastando muito, a câmera bateria no limite da renderização: o FOV abre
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
        if (getFocused() == inventoryButton || getFocused() == tasksButton || getFocused() == needsButton) {
            setFocused(null);
        }
        // Silhueta da construção selecionada / embaixo do mouse, antes de tudo (fica por baixo dos painéis).
        BuildingHighlight.extractOutline(graphics, fov);
        ReachMarkers.extract(graphics, fov); // o "+" do alcance do mercado e o "||" vermelho de quem está sem workforce
        super.extractRenderState(graphics, mouseX, mouseY, partialTick); // desenha os botões
        // (O nome da vila fica no painel da vila, no canto superior esquerdo.)
        // As dicas ficam numa linha logo ACIMA da barra de construção, centralizadas.
        // Posicionando uma planta, a dica troca para "esquerdo confirma, direito/ESC cancela".
        int hintY = BuildMenu.contentTop(height) - 12; // acima da barra (e do painel da cadeia, se aberto)
        String hintKey = PlacementMode.active()
                ? "screen.oldworld.placement.hint"
                : RoadMode.active() ? "screen.oldworld.road.hint" : "screen.oldworld.village_view.hint";
        // A dica some sozinha (veja hintAlpha). Se ela TROCAR (ex.: entrou no modo de posicionar),
        // o relógio volta ao zero, para a dica nova aparecer inteira de novo.
        if (!hintKey.equals(shownHintKey)) {
            shownHintKey = hintKey;
            hintShownAt = System.currentTimeMillis();
        }
        int alpha = hintAlpha();
        // Com alfa muito baixo o texto não é desenhado (alfa perto de 0 pode virar "opaco" no jogo).
        if (alpha > 4) {
            // Cor no formato 0xAARRGGBB: o alfa vai nos 8 bits do topo, o cinza claro (CCCCCC) fica igual.
            graphics.centeredText(font, Component.translatable(hintKey),
                    width / 2, hintY, (alpha << 24) | 0xCCCCCC);
        }

        // Ícones por cima dos botões (um item desenhado ocupa 16x16; o botão tem 20x20)
        // e a borda branca quando o painel daquele botão está aberto.
        extractButtonIcon(graphics, inventoryButton, chestIcon(), VillagePanels.inventoryOpen());
        extractButtonIcon(graphics, tasksButton, VillagePanels.constructionIcon(), VillagePanels.tasksOpen());
        extractButtonIcon(graphics, needsButton, VillagePanels.needsIcon(), VillagePanels.needsOpen());

        VillagePanels.extract(graphics, font, width, height, true, mouseX, mouseY);
        if (PlacementInfoPanel.visible()) {
            // Posicionando uma planta ou no modo rua: no lugar das informações da construção, as do que está
            // sendo colocado (custo, workforce/vagas; na rua, um texto de ajuda).
            PlacementInfoPanel.extract(graphics, font, width, height, village.villageId());
        } else {
            BuildingInfoPanel.extract(graphics, font, width, height); // construção clicada (canto inferior direito)
        }
        // Barra de construção com os grupos, por último: fica por cima dos outros.
        BuildMenu.extract(graphics, font, width, height, village.villageId(), mouseX, mouseY);

        // Destaque da construção embaixo do mouse (o contorno é desenhado no mundo, pelo BuildingHighlight).
        // Com o mouse em cima de um botão, não destaca nada.
        boolean overButton = (inventoryButton != null && inventoryButton.isMouseOver(mouseX, mouseY))
                || (tasksButton != null && tasksButton.isMouseOver(mouseX, mouseY))
                || (needsButton != null && needsButton.isMouseOver(mouseX, mouseY))
                || BuildMenu.isMouseOver(mouseX, mouseY) || PlacementInfoPanel.isMouseOver(mouseX, mouseY);
        if (PlacementMode.active()) {
            // Modo posicionar (H6.3): sem destaque de construção; o fantasma segue o mouse (fora dos botões).
            BuildingHighlight.updateHover(-1, -1, 0, 0, fov);
            if (!overButton) {
                PlacementMode.update(mouseX, mouseY, width, height, fov);
            }
            PlacementMode.extract(graphics, font, mouseX, mouseY, fov);
        } else if (RoadMode.active()) {
            // Modo rua: sem destaque de construção; a rua segue o mouse (fora dos botões).
            BuildingHighlight.updateHover(-1, -1, 0, 0, fov);
            if (!overButton) {
                RoadMode.update(mouseX, mouseY, width, height, fov);
            }
            RoadMode.extract(graphics, font, mouseX, mouseY);
        } else if (overButton) {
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
            BuildMenu.close(); // o grupo da barra de construção não fica aberto para a próxima vez
            RoadMode.stop();
        }
        if (camera != null) {
            client.setCameraEntity(previousCamera != null ? previousCamera : client.player);
            camera = null;
            if (previousClouds != null) {
                client.options.cloudStatus().set(previousClouds); // as nuvens voltam como o jogador deixou
                previousClouds = null;
            }
        }
        if (!hudWasHidden && client.gui.hud.isHidden()) {
            client.gui.hud.toggle();
        }
        super.removed();
    }
}
