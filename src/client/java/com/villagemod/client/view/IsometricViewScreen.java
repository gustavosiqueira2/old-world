package com.villagemod.client.view;

import com.mojang.blaze3d.platform.InputConstants;
import com.villagemod.client.render.SettlerRenderer;
import com.villagemod.core.village.SettlerKind;
import com.villagemod.network.OpenVillageViewPayload;
import net.minecraft.client.renderer.RenderPipelines;
import com.villagemod.network.RequestVillageInventoryPayload;
import com.villagemod.network.RequestVillageSitesPayload;
import com.villagemod.network.VillageSitesPayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Marker;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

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

    // A tela de visão aberta agora (ou null). O CameraMixin pergunta isto a cada quadro.
    @Nullable
    private static IsometricViewScreen active;

    private final OpenVillageViewPayload village;
    private float yaw = 45.0f;       // de que lado a câmera olha (gira de 90 em 90 com as setas)
    private double zoom = 1.0;
    private double fov = TARGET_FOV;

    // Janela de inventário (abre pelo botão de baú). inventory = null enquanto espera a resposta do servidor.
    private static final int SLOT = 18;          // tamanho de um slot, em pixels (igual ao dos baús do jogo)
    private static final int COLUMNS = 9;
    private static final int MAX_ROWS = 6;
    private static final int BUTTON_SIZE = 20;
    private static final int PANEL_MARGIN = 8;   // distância da janela até a borda da tela
    private static final ItemStack CHEST_ICON = new ItemStack(Items.CHEST);
    private boolean inventoryOpen;
    @Nullable
    private Map<String, Integer> inventory;
    @Nullable
    private Button inventoryButton;

    // Painel de construções (abre pelo botão de tijolos), no canto superior direito.
    // sites = null enquanto espera a primeira resposta do servidor.
    private static final ItemStack CONSTRUCTION_ICON = new ItemStack(Items.BRICKS);
    private static final int SITES_PANEL_WIDTH = 190;
    private static final int SITE_ROW_HEIGHT = 26;
    private static final int MISSING_LINE_HEIGHT = 10; // linha extra "Faltam: ..." quando falta material
    private static final int MATERIALS_HEADER_HEIGHT = 12; // linha clicável "Materiais"
    private static final int MATERIAL_ROW_HEIGHT = 17;     // uma linha por material (ícone 16x16)
    private static final int MAX_MATERIAL_ROWS = 10;
    private boolean materialsExpanded;
    // Onde a linha "Materiais" foi desenhada: {x, y, largura, altura}. null se não está na tela.
    private int @Nullable [] materialsToggleArea;
    private static final int MAX_SITE_ROWS = 6;
    private static final int SITES_REFRESH_TICKS = 20; // pede dados novos a cada 1 segundo
    private boolean sitesOpen;
    @Nullable
    private VillageSitesPayload sites;
    @Nullable
    private Button sitesButton;
    private int sitesRefreshTimer;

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

    // Chamado quando a resposta do servidor chega (VillageModClient): mostra os itens na janela.
    public void showInventory(Map<String, Integer> items) {
        this.inventory = items;
    }

    // Chamado quando a resposta com as obras chega (VillageModClient).
    public void showSites(VillageSitesPayload payload) {
        this.sites = payload;
    }

    // Abre ou fecha o painel de construções. Ao abrir, pede as obras ao servidor na hora.
    // Público para os testes automáticos conseguirem abrir o painel (é o que o botão faz).
    public void toggleSites() {
        sitesOpen = !sitesOpen;
        if (sitesOpen) {
            sites = null;
            sitesRefreshTimer = 0; // pede já no próximo tick
        }
    }

    // Roda 20 vezes por segundo enquanto a tela está aberta. Com o painel de construções aberto,
    // pede dados novos a cada segundo, para a barra de progresso andar enquanto o construtor trabalha.
    @Override
    public void tick() {
        super.tick();
        if (sitesOpen && --sitesRefreshTimer <= 0) {
            ClientPlayNetworking.send(new RequestVillageSitesPayload(village.villageId()));
            sitesRefreshTimer = SITES_REFRESH_TICKS;
        }
    }

    // Abre ou fecha a janela de inventário. Ao abrir, pede os itens ao servidor
    // (cliente -> servidor), que lê os baús e responde.
    // Público para os testes automáticos conseguirem abrir o painel (é o que o botão faz).
    public void toggleInventory() {
        inventoryOpen = !inventoryOpen;
        if (inventoryOpen) {
            inventory = null; // "carregando..." até a resposta chegar
            ClientPlayNetworking.send(new RequestVillageInventoryPayload(village.villageId()));
        }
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

        // Botão do inventário, no canto inferior esquerdo. O texto fica vazio porque desenhamos
        // o ícone do baú por cima dele (em extractRenderState). O tooltip aparece ao passar o mouse.
        // (init roda de novo quando a janela muda de tamanho, e o jogo apaga os botões antes:
        //  por isso o botão é criado aqui, toda vez.)
        inventoryButton = addRenderableWidget(Button.builder(Component.empty(), button -> toggleInventory())
                .bounds(8, height - BUTTON_SIZE - 8, BUTTON_SIZE, BUTTON_SIZE)
                .tooltip(Tooltip.create(Component.translatable("screen.villagemod.village_view.inventory")))
                .build());
        // Botão das construções, logo à direita do botão do inventário.
        sitesButton = addRenderableWidget(Button.builder(Component.empty(), button -> toggleSites())
                .bounds(8 + BUTTON_SIZE + 4, height - BUTTON_SIZE - 8, BUTTON_SIZE, BUTTON_SIZE)
                .tooltip(Tooltip.create(Component.translatable("screen.villagemod.village_view.sites")))
                .build());
    }

    // Coloca a câmera no ângulo isométrico, olhando para o marco.
    private void updateCamera() {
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
        camera.snapTo(targetX - dirX * distance, targetY - dirY * distance, targetZ - dirZ * distance, yaw, PITCH);
        // Sem isto, o jogo "desliza" a câmera da posição antiga até a nova (interpolação).
        camera.setOldPosAndRot();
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

    // Setas esquerda/direita: gira a vista 90°.
    @Override
    public boolean keyPressed(KeyEvent event) {
        // ESC com o inventário aberto: fecha só o inventário (a visão continua).
        // ESC com algum painel aberto: fecha os painéis (a visão continua). Sem painel: sai da visão.
        if (event.key() == InputConstants.KEY_ESCAPE && (inventoryOpen || sitesOpen)) {
            inventoryOpen = false;
            sitesOpen = false;
            return true;
        }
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
        // A borda branca do botão é o destaque de "foco" (botão selecionado). Usamos ela como sinal
        // de "inventário aberto": antes de desenhar, o foco do botão segue o estado da janela.
        // (Sem isto, depois de um clique o botão ficava em foco para sempre, mesmo com a janela fechada.)
        // Depois de um clique, o jogo deixa o botão "em foco" (com borda branca) para sempre.
        // Tiramos esse foco e desenhamos NOSSA borda branca só nos botões com painel aberto
        // (o foco não serviria: só um botão pode ter foco, e os dois painéis podem estar abertos juntos).
        if (getFocused() == inventoryButton || getFocused() == sitesButton) {
            setFocused(null);
        }
        super.extractRenderState(graphics, mouseX, mouseY, partialTick); // desenha os botões
        // Nome da vila embaixo, acima das dicas (em cima ele ficava escondido atrás dos painéis).
        graphics.centeredText(font, title, width / 2, height - 32, 0xFFFFFFFF);
        graphics.centeredText(font, Component.translatable("screen.villagemod.village_view.hint"), width / 2, height - 20, 0xFFCCCCCC);

        // Ícone de baú por cima do botão (um item desenhado ocupa 16x16; o botão tem 20x20).
        if (inventoryButton != null) {
            graphics.item(CHEST_ICON, inventoryButton.getX() + 2, inventoryButton.getY() + 2);
            if (inventoryOpen) {
                graphics.outline(inventoryButton.getX(), inventoryButton.getY(), BUTTON_SIZE, BUTTON_SIZE, 0xFFFFFFFF);
            }
        }
        if (sitesButton != null) {
            graphics.item(CONSTRUCTION_ICON, sitesButton.getX() + 2, sitesButton.getY() + 2);
            if (sitesOpen) {
                graphics.outline(sitesButton.getX(), sitesButton.getY(), BUTTON_SIZE, BUTTON_SIZE, 0xFFFFFFFF);
            }
        }
        if (inventoryOpen) {
            extractInventoryPanel(graphics, mouseX, mouseY);
        }
        if (sitesOpen) {
            extractSitesPanel(graphics);
        }
    }

    // O painel de construções, no canto superior direito: uma linha por obra.
    //   obra em andamento: ROSTO do construtor, nome, barra de progresso, o que ele está fazendo
    //                      e, se for o caso, o material que está faltando nos baús (em vermelho)
    //   obras na fila: ícone de tijolos, nome e "na fila"
    private void extractSitesPanel(GuiGraphicsExtractor graphics) {
        List<VillageSitesPayload.SiteInfo> list = sites == null ? List.of() : sites.sites();
        int rows = Math.max(1, Math.min(list.size(), MAX_SITE_ROWS));
        boolean missing = sites != null && !list.isEmpty() && !sites.missing().isEmpty();
        List<VillageSitesPayload.MaterialInfo> materials = sites == null ? List.of() : sites.materials();
        int materialRows = materialsExpanded ? Math.min(materials.size(), MAX_MATERIAL_ROWS) : 0;
        // A obra em andamento ganha linhas a mais: "Faltam..." (se faltar material), a linha
        // "Materiais" (se a lista existir) e, com ela aberta, uma linha por material.
        int extra = (missing ? MISSING_LINE_HEIGHT : 0)
                + (materials.isEmpty() ? 0 : MATERIALS_HEADER_HEIGHT)
                + materialRows * MATERIAL_ROW_HEIGHT
                + (materialsExpanded && materials.size() > MAX_MATERIAL_ROWS ? MISSING_LINE_HEIGHT : 0);
        int panelHeight = rows * SITE_ROW_HEIGHT + extra + 22;
        int left = width - SITES_PANEL_WIDTH - PANEL_MARGIN;  // presa na direita
        int top = PANEL_MARGIN;                               // presa em cima

        graphics.nextStratum();
        graphics.fill(left, top, left + SITES_PANEL_WIDTH, top + panelHeight, 0xE0202020);
        graphics.outline(left, top, SITES_PANEL_WIDTH, panelHeight, 0xFF8B8B8B);
        graphics.text(font, Component.translatable("screen.villagemod.village_view.sites"), left + 7, top + 6, 0xFFFFFFFF);

        int rowTop = top + 18;
        if (sites == null) {
            graphics.text(font, Component.translatable("screen.villagemod.village_view.loading"), left + 7, rowTop + 4, 0xFFAAAAAA);
            return;
        }
        if (list.isEmpty()) {
            graphics.text(font, Component.translatable("screen.villagemod.village_view.sites_empty"), left + 7, rowTop + 4, 0xFFAAAAAA);
            return;
        }

        int y = rowTop;
        for (int i = 0; i < rows; i++) {
            VillageSitesPayload.SiteInfo site = list.get(i);
            Component name = Component.translatable("blueprint." + site.blueprintId().replace(':', '.'));

            if (i == 0) {
                // A obra em andamento: o rosto do construtor no lugar do ícone (tijolos se não há construtor).
                if (sites.builderKind().isEmpty()) {
                    graphics.item(CONSTRUCTION_ICON, left + 6, y + 1);
                } else {
                    // blit de um PEDAÇO da textura do morador: o rosto é o quadrado 8x8 que começa
                    // em (8, 8) da textura 64x64. Desenhamos ele com 16x16 pixels na tela.
                    Identifier skin = SettlerRenderer.textureFor(SettlerKind.fromId(sites.builderKind()), sites.builderVariant());
                    graphics.blit(RenderPipelines.GUI_TEXTURED, skin, left + 6, y + 1, 8.0f, 8.0f, 16, 16, 8, 8, 64, 64);
                }
                graphics.text(font, name, left + 26, y + 1, 0xFFFFFFFF);

                // Barra de progresso: laranja limpando, verde construindo, vermelha faltando material.
                boolean waiting = "waiting".equals(sites.status());
                int barLeft = left + 26;
                int barWidth = SITES_PANEL_WIDTH - 26 - 36;
                int barTop = y + 12;
                int filled = barWidth * site.percent() / 100;
                int barColor = waiting ? 0xFFD04040 : site.clearing() ? 0xFFD9902B : 0xFF5FBF4A;
                graphics.fill(barLeft, barTop, barLeft + barWidth, barTop + 5, 0xFF3A3A3A);       // fundo da barra
                graphics.fill(barLeft, barTop, barLeft + filled, barTop + 5, barColor);           // parte pronta
                graphics.text(font, site.percent() + "%", barLeft + barWidth + 4, barTop - 2, 0xFFFFFFFF);

                // Quem é o construtor e o que ele está fazendo agora.
                Component phase = Component.translatable(phaseKey(sites.status(), site));
                Component builder = sites.builderName().isEmpty()
                        ? Component.translatable("screen.villagemod.village_view.no_builder", phase)
                        : Component.translatable("screen.villagemod.village_view.builder", sites.builderName(), phase);
                graphics.text(font, builder, barLeft, barTop + 7, 0xFFAAAAAA);

                // Faltando material: "Faltam: 20x Tábuas de Carvalho (+1)" em vermelho.
                int lineY = barTop + 17;
                if (missing) {
                    graphics.text(font, missingText(sites.missing()), barLeft, lineY, 0xFFFF6060);
                    lineY += MISSING_LINE_HEIGHT;
                }
                // "▶ Materiais (6)": clicável, abre/fecha a lista completa de materiais da obra.
                materialsToggleArea = null;
                if (!materials.isEmpty()) {
                    lineY += 2;
                    Component header = Component.translatable(materialsExpanded
                            ? "screen.villagemod.village_view.materials_open"
                            : "screen.villagemod.village_view.materials_closed", materials.size());
                    graphics.text(font, header, barLeft, lineY, 0xFFFFE080);
                    // Guarda onde a linha foi desenhada, para o mouseClicked saber se o clique foi nela.
                    materialsToggleArea = new int[]{barLeft, lineY - 2, SITES_PANEL_WIDTH - 26 - 6, 12};
                    lineY += MATERIALS_HEADER_HEIGHT - 2;
                    for (int m = 0; m < materialRows; m++) {
                        extractMaterialRow(graphics, materials.get(m), barLeft, lineY);
                        lineY += MATERIAL_ROW_HEIGHT;
                    }
                    if (materialsExpanded && materials.size() > MAX_MATERIAL_ROWS) {
                        graphics.text(font, Component.translatable("screen.villagemod.village_view.materials_more",
                                materials.size() - MAX_MATERIAL_ROWS), barLeft, lineY + 1, 0xFFAAAAAA);
                    }
                }
                y += SITE_ROW_HEIGHT + extra;
            } else {
                graphics.item(CONSTRUCTION_ICON, left + 6, y + 1);
                graphics.text(font, name, left + 26, y + 1, 0xFFFFFFFF);
                graphics.text(font, Component.translatable("screen.villagemod.village_view.queued"), left + 26, y + 12, 0xFFAAAAAA);
                y += SITE_ROW_HEIGHT;
            }
        }
        // Mais obras do que cabe no painel: avisa quantas ficaram de fora.
        if (list.size() > rows) {
            graphics.text(font, Component.translatable("screen.villagemod.village_view.sites_more", list.size() - rows),
                    left + 7, y, 0xFFAAAAAA);
        }
    }

    // Uma linha da lista de materiais: ícone, nome e "tem/precisa" (verde se dá, vermelho se falta).
    private void extractMaterialRow(GuiGraphicsExtractor graphics, VillageSitesPayload.MaterialInfo material, int x, int y) {
        Identifier id = Identifier.tryParse(material.item());
        ItemStack stack = id != null && BuiltInRegistries.ITEM.containsKey(id)
                ? new ItemStack(BuiltInRegistries.ITEM.getValue(id)) : ItemStack.EMPTY;
        if (!stack.isEmpty()) {
            graphics.item(stack, x, y);
        }
        int color = material.enough() ? 0xFF7FD46A : 0xFFFF6060;
        // Quantidade à direita: "30/49" = a vila tem 30 de 49 que a obra ainda precisa.
        String amount = material.available() + "/" + material.remaining();
        int rightEdge = x + SITES_PANEL_WIDTH - 26 - 8;
        graphics.text(font, amount, rightEdge - font.width(amount), y + 4, color);
        // Nome do item, cortado se for comprido demais para caber antes da quantidade.
        Component name = stack.isEmpty() ? Component.literal(material.item()) : stack.getHoverName();
        int nameWidth = rightEdge - font.width(amount) - 4 - (x + 18);
        graphics.text(font, font.substrByWidth(name, nameWidth).getString(), x + 18, y + 4, 0xFFDDDDDD);
    }

    // Abre/fecha a lista de materiais (o que o clique na linha "Materiais" faz). Público para os testes.
    public void toggleMaterials() {
        materialsExpanded = !materialsExpanded;
    }

    // Clique do mouse: na linha "Materiais" do painel, abre/fecha a lista.
    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        int[] area = materialsToggleArea;
        if (sitesOpen && area != null
                && event.x() >= area[0] && event.x() < area[0] + area[2]
                && event.y() >= area[1] && event.y() < area[1] + area[3]) {
            materialsExpanded = !materialsExpanded;
            return true;
        }
        return super.mouseClicked(event, doubleClick);
    }

    // Chave de tradução do que o construtor está fazendo.
    private static String phaseKey(String status, VillageSitesPayload.SiteInfo site) {
        return switch (status) {
            case "fetching" -> "screen.villagemod.village_view.phase_fetching";
            case "waiting" -> "screen.villagemod.village_view.phase_waiting";
            case "building" -> "screen.villagemod.village_view.phase_building";
            case "clearing" -> "screen.villagemod.village_view.phase_clearing";
            // Status ainda desconhecido (o construtor não trabalhou desde que o mundo abriu):
            // deduz pela fase da obra.
            default -> site.clearing()
                    ? "screen.villagemod.village_view.phase_clearing"
                    : "screen.villagemod.village_view.phase_building";
        };
    }

    // "Faltam: 20x Tábuas de Carvalho" e, se faltar mais de um tipo de item, "(+N)".
    private static Component missingText(Map<String, Integer> missing) {
        Map.Entry<String, Integer> first = missing.entrySet().iterator().next();
        Identifier id = Identifier.tryParse(first.getKey());
        Component itemName = id != null && BuiltInRegistries.ITEM.containsKey(id)
                ? new ItemStack(BuiltInRegistries.ITEM.getValue(id)).getHoverName()
                : Component.literal(first.getKey());
        Component text = Component.translatable("screen.villagemod.village_view.missing", first.getValue(), itemName);
        return missing.size() > 1
                ? Component.translatable("screen.villagemod.village_view.missing_more", text, missing.size() - 1)
                : text;
    }

    // A janela de inventário: uma grade de slots no canto superior esquerdo, como a de um baú.
    private void extractInventoryPanel(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        // Transforma o mapa {id: quantidade} numa lista de ItemStacks para desenhar.
        List<ItemStack> stacks = new ArrayList<>();
        List<Integer> counts = new ArrayList<>();
        if (inventory != null) {
            inventory.forEach((id, count) -> {
                Identifier identifier = Identifier.tryParse(id);
                if (identifier != null && BuiltInRegistries.ITEM.containsKey(identifier)) {
                    stacks.add(new ItemStack(BuiltInRegistries.ITEM.getValue(identifier)));
                    counts.add(count);
                }
            });
        }
        int shown = Math.min(stacks.size(), COLUMNS * MAX_ROWS);
        int rows = Math.max(1, (shown + COLUMNS - 1) / COLUMNS); // arredonda para cima

        // Tamanho e posição da janela: presa no canto superior esquerdo, com 8 pixels de margem.
        int panelWidth = COLUMNS * SLOT + 14;
        int panelHeight = rows * SLOT + 34;
        int left = PANEL_MARGIN;
        int top = PANEL_MARGIN;

        // nextStratum: desenha a janela numa "camada" acima de tudo que já foi desenhado.
        graphics.nextStratum();
        graphics.fill(left, top, left + panelWidth, top + panelHeight, 0xE0202020); // fundo escuro, levemente transparente
        graphics.outline(left, top, panelWidth, panelHeight, 0xFF8B8B8B);         // borda cinza
        graphics.text(font, Component.translatable("screen.villagemod.village_view.inventory"), left + 7, top + 6, 0xFFFFFFFF);

        int gridLeft = left + 7;
        int gridTop = top + 18;
        if (inventory == null) {
            graphics.text(font, Component.translatable("screen.villagemod.village_view.loading"), gridLeft, gridTop + 5, 0xFFAAAAAA);
            return;
        }
        if (stacks.isEmpty()) {
            graphics.text(font, Component.translatable("screen.villagemod.village_view.inventory_empty"), gridLeft, gridTop + 5, 0xFFAAAAAA);
            return;
        }

        for (int i = 0; i < shown; i++) {
            int x = gridLeft + (i % COLUMNS) * SLOT;
            int y = gridTop + (i / COLUMNS) * SLOT;
            graphics.fill(x, y, x + SLOT - 1, y + SLOT - 1, 0xFF373737); // fundo do slot
            graphics.item(stacks.get(i), x + 1, y + 1);
            // Quantidade no canto do slot. Pode passar de 64 (é a soma de todos os baús):
            // acima de 9999 vira "12k" para caber.
            int count = counts.get(i);
            String countText = count >= 10000 ? (count / 1000) + "k" : String.valueOf(count);
            graphics.itemDecorations(font, stacks.get(i), x + 1, y + 1, countText);

            // Mouse em cima do slot: mostra o nome do item e a quantidade exata.
            if (mouseX >= x && mouseX < x + SLOT && mouseY >= y && mouseY < y + SLOT) {
                graphics.setTooltipForNextFrame(Component.translatable("screen.villagemod.village_view.item_tooltip",
                        stacks.get(i).getHoverName(), count), mouseX, mouseY);
            }
        }
        // Se tiver mais tipos de item do que cabe na grade, avisa quantos ficaram de fora.
        if (stacks.size() > shown) {
            graphics.text(font, Component.translatable("screen.villagemod.village_view.inventory_more", stacks.size() - shown),
                    gridLeft, gridTop + rows * SLOT + 2, 0xFFAAAAAA);
        }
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
        if (active == this) {
            active = null; // o mixin para de trocar o FOV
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
