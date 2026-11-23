package com.villagemod.client.view;

import com.villagemod.client.render.SettlerRenderer;
import com.villagemod.core.village.SettlerKind;
import com.villagemod.network.RequestVillageInventoryPayload;
import com.villagemod.network.RequestVillageSitesPayload;
import com.villagemod.network.RequestVillageSummaryPayload;
import com.villagemod.network.VillageSitesPayload;
import com.villagemod.network.VillageSummaryPayload;
import com.villagemod.registry.ModRegistry;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

// Os PAINÉIS da vila (inventário e construções): o estado, os dados e o desenho.
//
// Fica separado da IsometricViewScreen porque os painéis aparecem em DOIS lugares:
//  - dentro da visão isométrica (abertos pelos botões), onde dá para clicar neles;
//  - no HUD, enquanto o jogador anda pelo mundo, se estiverem FIXADOS (alfinete amarelo).
//
// Tudo aqui é "static": existe um único conjunto de painéis no cliente.
public final class VillagePanels {
    private VillagePanels() {
    }

    // ---- Medidas ----
    static final int PANEL_MARGIN = 8;            // distância dos painéis até a borda da tela
    private static final int PIN_SIZE = 10;       // o alfinete, no canto superior direito do painel
    // Inventário
    private static final int SLOT = 18;           // tamanho de um slot, em pixels (igual ao dos baús do jogo)
    private static final int COLUMNS = 9;
    private static final int MAX_ROWS = 6;
    // Construções
    // O ícone é criado na hora de desenhar (método), e NÃO num campo "static final": esta classe carrega
    // durante a inicialização do mod, ANTES de o Minecraft preparar os itens, e criar um ItemStack
    // nessa hora trava o jogo ("Components not bound yet").
    static ItemStack constructionIcon() {
        return new ItemStack(Items.BRICKS);
    }
    private static final int SITES_PANEL_WIDTH = 190;
    private static final int SITE_ROW_HEIGHT = 26;
    private static final int MAX_SITE_ROWS = 6;
    private static final int MISSING_LINE_HEIGHT = 10;     // linha extra "Faltam: ..." quando falta material
    private static final int MATERIALS_HEADER_HEIGHT = 12; // linha clicável "Materiais"
    private static final int MATERIAL_ROW_HEIGHT = 17;     // uma linha por material (ícone 16x16)
    private static final int MAX_MATERIAL_ROWS = 10;
    // Dados novos do servidor a cada 1 segundo, enquanto algum painel estiver visível.
    private static final int REFRESH_TICKS = 20;

    // ---- Estado ----
    // De qual vila são os dados mostrados (-1 = nenhuma) e o nome dela (aparece no título dos painéis).
    //  - Na visão isométrica: a vila da visão.
    //  - Fora dela: a vila onde o jogador ESTÁ (o servidor diz qual é a cada segundo). Fora de
    //    todas as vilas, fica -1 e os painéis fixados somem; ao entrar em outra vila, mostram a nova.
    private static int villageId = -1;
    private static String villageName = "";
    // Aberto = aparece na visão isométrica. Fixado = aparece também fora dela, no HUD.
    // O pino é uma preferência do TIPO de painel (vale para qualquer vila), não de uma vila só.
    private static boolean inventoryOpen;
    private static boolean inventoryPinned;
    private static boolean sitesOpen;
    private static boolean sitesPinned;
    private static boolean materialsExpanded;
    // Dados recebidos do servidor (null = ainda esperando a primeira resposta).
    @Nullable
    private static VillageSummaryPayload summary;
    @Nullable
    private static Map<String, Integer> inventory;
    @Nullable
    private static VillageSitesPayload sites;
    private static int refreshTimer;

    // Áreas clicáveis desenhadas no último quadro: {x, y, largura, altura}, ou null.
    private static int @Nullable [] inventoryPinArea;
    private static int @Nullable [] sitesPinArea;
    private static int @Nullable [] materialsToggleArea;

    public static void initialize() {
        // HUD: desenha os painéis FIXADOS enquanto o jogador anda pelo mundo.
        HudElementRegistry.addLast(ModRegistry.id("village_panels"), (graphics, deltaTracker) -> {
            Minecraft client = Minecraft.getInstance();
            if (client.gui.screen() instanceof IsometricViewScreen) {
                return; // dentro da visão quem desenha é a própria tela
            }
            extract(graphics, client.font, graphics.guiWidth(), graphics.guiHeight(), false, -1, -1);
        });

        // A cada segundo, pede dados novos ao servidor:
        //  - sempre o RESUMO (painel da vila): é ele que diz em qual vila o jogador está;
        //  - o inventário e as obras, se esses painéis estiverem visíveis (na visão ou fixados).
        // Na visão: os dados da vila da visão. Fora dela: da vila ONDE O JOGADOR ESTÁ (id CURRENT = -1);
        // o servidor descobre qual é pela posição dele e responde (ou responde "nenhuma").
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            boolean inView = isViewOpen(client);
            if (client.player == null || (inView && villageId < 0) || --refreshTimer > 0) {
                return;
            }
            refreshTimer = REFRESH_TICKS;
            boolean wantInventory = inView ? inventoryOpen : inventoryPinned;
            boolean wantSites = inView ? sitesOpen : sitesPinned;
            int requested = inView ? villageId : RequestVillageSitesPayload.CURRENT;
            ClientPlayNetworking.send(new RequestVillageSummaryPayload(requested));
            if (wantInventory) {
                ClientPlayNetworking.send(new RequestVillageInventoryPayload(requested));
            }
            if (wantSites) {
                ClientPlayNetworking.send(new RequestVillageSitesPayload(requested));
            }
        });

        // Ao sair do mundo, esquece tudo (os painéis eram de uma vila daquele mundo).
        ClientPlayConnectionEvents.DISCONNECT.register((listener, client) -> reset());
    }

    // ---- Chamado pela visão isométrica e pelas respostas do servidor ----

    // A visão de uma vila abriu: os painéis passam a mostrar essa vila (os pinos continuam).
    public static void showVillage(int id, String name) {
        switchVillage(id, name);
        // Painéis fixados aparecem abertos na visão.
        inventoryOpen |= inventoryPinned;
        sitesOpen |= sitesPinned;
        refreshTimer = 0;
    }

    public static int villageId() {
        return villageId;
    }

    // Resposta do servidor com o inventário.
    //  - Na visão: só aceita se for da vila da visão (pode ser uma resposta atrasada de antes).
    //  - Fora dela: a resposta diz em qual vila o jogador está; se mudou, os painéis trocam de vila.
    public static void receiveInventory(int id, String name, Map<String, Integer> items) {
        if (!acceptFrom(id, name)) {
            return;
        }
        inventory = items;
    }

    public static void receiveSummary(VillageSummaryPayload payload) {
        if (!acceptFrom(payload.villageId(), payload.villageName())) {
            return;
        }
        summary = payload;
    }

    public static void receiveSites(VillageSitesPayload payload) {
        if (!acceptFrom(payload.villageId(), payload.villageName())) {
            return;
        }
        sites = payload;
    }

    private static boolean acceptFrom(int id, String name) {
        if (isViewOpen(Minecraft.getInstance())) {
            return id == villageId;
        }
        switchVillage(id, name); // fora da visão: o servidor manda na vila mostrada (-1 = nenhuma)
        return id >= 0;
    }

    // Troca a vila dos painéis. Os dados da vila anterior são jogados fora, para não aparecer
    // o inventário de uma vila com as obras de outra.
    private static void switchVillage(int id, String name) {
        if (id != villageId) {
            villageId = id;
            summary = null;
            inventory = null;
            sites = null;
            refreshTimer = 0;
        }
        villageName = name;
    }

    private static boolean isViewOpen(Minecraft client) {
        return client.gui.screen() instanceof IsometricViewScreen;
    }

    public static boolean inventoryOpen() {
        return inventoryOpen;
    }

    public static boolean sitesOpen() {
        return sitesOpen;
    }

    // Abre/fecha. Fechar pelo botão também desafixa.
    public static void toggleInventory() {
        inventoryOpen = !inventoryOpen;
        if (inventoryOpen) {
            inventory = null;
            refreshTimer = 0;
        } else {
            inventoryPinned = false;
        }
    }

    public static void toggleSites() {
        sitesOpen = !sitesOpen;
        if (sitesOpen) {
            sites = null;
            refreshTimer = 0;
        } else {
            sitesPinned = false;
        }
    }

    public static void toggleMaterials() {
        materialsExpanded = !materialsExpanded;
    }

    public static void toggleInventoryPin() {
        inventoryPinned = !inventoryPinned;
    }

    public static void toggleSitesPin() {
        sitesPinned = !sitesPinned;
    }

    // ESC na visão: fecha os painéis SOLTOS. Devolve true se fechou algum (senão, o ESC sai da visão).
    public static boolean closeUnpinned() {
        boolean closed = false;
        if (inventoryOpen && !inventoryPinned) {
            inventoryOpen = false;
            closed = true;
        }
        if (sitesOpen && !sitesPinned) {
            sitesOpen = false;
            closed = true;
        }
        return closed;
    }

    // Clique do mouse na visão: no alfinete de um painel, ou na linha "Materiais".
    public static boolean mouseClicked(double x, double y) {
        if (inside(inventoryPinArea, x, y)) {
            toggleInventoryPin();
            return true;
        }
        if (inside(sitesPinArea, x, y)) {
            toggleSitesPin();
            return true;
        }
        if (inside(materialsToggleArea, x, y)) {
            toggleMaterials();
            return true;
        }
        return false;
    }

    private static void reset() {
        villageId = -1;
        villageName = "";
        inventoryOpen = inventoryPinned = sitesOpen = sitesPinned = false;
        summary = null;
        inventory = null;
        sites = null;
    }

    private static boolean inside(int @Nullable [] area, double x, double y) {
        return area != null && x >= area[0] && x < area[0] + area[2] && y >= area[1] && y < area[1] + area[3];
    }

    // ---- Desenho ----

    // Desenha os painéis. interactive = true na visão isométrica (alfinetes e tooltips com o mouse);
    // false no HUD (painel da vila sempre que estiver numa vila + os painéis fixados, sem mouse).
    public static void extract(GuiGraphicsExtractor graphics, Font font, int width, int height,
                               boolean interactive, int mouseX, int mouseY) {
        inventoryPinArea = sitesPinArea = materialsToggleArea = null;
        if (villageId < 0) {
            return;
        }
        // Painel da vila no canto superior esquerdo; o inventário fica logo abaixo dele.
        int belowHeader = PANEL_MARGIN;
        if (summary != null && summary.villageId() == villageId) {
            belowHeader = extractVillageHeader(graphics, font) + 4;
        }
        if (interactive ? inventoryOpen : inventoryPinned) {
            extractInventoryPanel(graphics, font, belowHeader, interactive, mouseX, mouseY);
        }
        if (interactive ? sitesOpen : sitesPinned) {
            extractSitesPanel(graphics, font, width, interactive);
        }
    }

    // Silhuetas 9x9 (estilo dos ícones "person" do Google): adulto e criança.
    private static final Identifier PERSON_ICON = ModRegistry.id("textures/gui/person.png");
    private static final Identifier CHILD_ICON = ModRegistry.id("textures/gui/child.png");
    private static final int ICON_SIZE = 9;

    // PAINEL DA VILA, numa linha só: o nome da vila e, logo depois, ícones de silhueta com
    // quantos adultos e crianças moram nela:   Jatobá   👤 2   🧒 1
    // Devolve a coordenada Y da borda de baixo, para o inventário ser desenhado logo abaixo.
    private static int extractVillageHeader(GuiGraphicsExtractor graphics, Font font) {
        String adults = String.valueOf(summary.adults());
        String children = String.valueOf(summary.children());
        int contentWidth = font.width(villageName) + 8
                + ICON_SIZE + 2 + font.width(adults) + 6
                + ICON_SIZE + 2 + font.width(children);
        int panelWidth = contentWidth + 14;
        int panelHeight = 20;
        int left = PANEL_MARGIN;
        int top = PANEL_MARGIN;

        graphics.nextStratum();
        graphics.fill(left, top, left + panelWidth, top + panelHeight, 0xE0202020);
        graphics.outline(left, top, panelWidth, panelHeight, 0xFF8B8B8B);

        int textY = top + 6;
        int iconY = top + 5; // o ícone tem 9 de altura e o texto 8: um pixel acima alinha os dois
        int x = left + 7;
        graphics.text(font, villageName, x, textY, 0xFFFFE080);
        x += font.width(villageName) + 8;
        x = extractIconCount(graphics, font, PERSON_ICON, adults, x, iconY, textY) + 6;
        extractIconCount(graphics, font, CHILD_ICON, children, x, iconY, textY);
        return top + panelHeight;
    }

    // Um ícone de silhueta seguido do número. Devolve onde o próximo item pode começar.
    private static int extractIconCount(GuiGraphicsExtractor graphics, Font font, Identifier icon, String count,
                                        int x, int iconY, int textY) {
        // blit da textura inteira (9x9), desenhada com 9x9 pixels.
        graphics.blit(RenderPipelines.GUI_TEXTURED, icon, x, iconY, 0.0f, 0.0f,
                ICON_SIZE, ICON_SIZE, ICON_SIZE, ICON_SIZE, ICON_SIZE, ICON_SIZE);
        x += ICON_SIZE + 2;
        graphics.text(font, count, x, textY, 0xFFFFFFFF);
        return x + font.width(count);
    }

    // O alfinete: cinza quando solto, amarelo quando fixado.
    private static void extractPin(GuiGraphicsExtractor graphics, int x, int y, boolean pinned) {
        int color = pinned ? 0xFFFFD34A : 0xFF8A8A8A;
        graphics.fill(x + 3, y, x + 7, y + 4, color);       // cabeça
        graphics.fill(x + 1, y + 4, x + 9, y + 5, color);   // aba
        graphics.fill(x + 4, y + 5, x + 6, y + 10, color);  // agulha
    }

    // Fundo, borda, título e (na visão) o alfinete de um painel. Devolve a área do alfinete.
    private static int @Nullable [] extractFrame(GuiGraphicsExtractor graphics, Font font, int left, int top, int panelWidth,
                                                 int panelHeight, Component title, boolean pinned, boolean interactive) {
        // nextStratum: desenha o painel numa "camada" acima de tudo que já foi desenhado.
        graphics.nextStratum();
        graphics.fill(left, top, left + panelWidth, top + panelHeight, 0xE0202020); // fundo escuro, levemente transparente
        graphics.outline(left, top, panelWidth, panelHeight, 0xFF8B8B8B);         // borda cinza
        // Título cortado se for comprido demais para caber antes do alfinete.
        int titleWidth = panelWidth - 7 - PIN_SIZE - 8;
        graphics.text(font, font.substrByWidth(title, titleWidth).getString(), left + 7, top + 6, 0xFFFFFFFF);
        if (!interactive) {
            return null; // no HUD não dá para clicar: nem desenha o alfinete
        }
        int pinX = left + panelWidth - PIN_SIZE - 4;
        int pinY = top + 4;
        extractPin(graphics, pinX, pinY, pinned);
        return new int[]{pinX - 2, pinY - 2, PIN_SIZE + 4, PIN_SIZE + 4};
    }

    // Inventário: uma grade de slots no canto superior esquerdo, como a de um baú.
    private static void extractInventoryPanel(GuiGraphicsExtractor graphics, Font font, int top,
                                              boolean interactive, int mouseX, int mouseY) {
        // Transforma o mapa {id: quantidade} numa lista de ItemStacks para desenhar.
        List<ItemStack> stacks = new ArrayList<>();
        List<Integer> counts = new ArrayList<>();
        if (inventory != null) {
            inventory.forEach((id, count) -> {
                ItemStack stack = stackOf(id);
                if (!stack.isEmpty()) {
                    stacks.add(stack);
                    counts.add(count);
                }
            });
        }
        int shown = Math.min(stacks.size(), COLUMNS * MAX_ROWS);
        int rows = Math.max(1, (shown + COLUMNS - 1) / COLUMNS); // arredonda para cima

        int panelWidth = COLUMNS * SLOT + 14;
        int panelHeight = rows * SLOT + 34;
        int left = PANEL_MARGIN; // "top" vem de fora: logo abaixo do painel da vila
        inventoryPinArea = extractFrame(graphics, font, left, top, panelWidth, panelHeight,
                Component.translatable("screen.villagemod.village_view.inventory"), inventoryPinned, interactive);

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
            // Mouse em cima do slot (só na visão): mostra o nome do item e a quantidade exata.
            if (interactive && mouseX >= x && mouseX < x + SLOT && mouseY >= y && mouseY < y + SLOT) {
                graphics.setTooltipForNextFrame(Component.translatable("screen.villagemod.village_view.item_tooltip",
                        stacks.get(i).getHoverName(), count), mouseX, mouseY);
            }
        }
        if (stacks.size() > shown) {
            graphics.text(font, Component.translatable("screen.villagemod.village_view.inventory_more", stacks.size() - shown),
                    gridLeft, gridTop + rows * SLOT + 2, 0xFFAAAAAA);
        }
    }

    // Construções, no canto superior direito: uma linha por obra.
    //   obra em andamento: ROSTO do construtor, nome, barra de progresso, o que ele está fazendo,
    //                      o que falta nos baús (vermelho) e a lista de materiais (que abre ao clicar)
    //   obras na fila: ícone de tijolos, nome e "na fila"
    private static void extractSitesPanel(GuiGraphicsExtractor graphics, Font font, int width, boolean interactive) {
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
        sitesPinArea = extractFrame(graphics, font, left, top, SITES_PANEL_WIDTH, panelHeight,
                Component.translatable("screen.villagemod.village_view.sites"), sitesPinned, interactive);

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
                    graphics.item(constructionIcon(), left + 6, y + 1);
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
                graphics.fill(barLeft, barTop, barLeft + barWidth, barTop + 5, 0xFF3A3A3A);
                graphics.fill(barLeft, barTop, barLeft + filled, barTop + 5, barColor);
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
                // "[+] Materiais (6)": clicável na visão, abre/fecha a lista completa de materiais.
                if (!materials.isEmpty()) {
                    lineY += 2;
                    Component header = Component.translatable(materialsExpanded
                            ? "screen.villagemod.village_view.materials_open"
                            : "screen.villagemod.village_view.materials_closed", materials.size());
                    graphics.text(font, header, barLeft, lineY, 0xFFFFE080);
                    if (interactive) {
                        materialsToggleArea = new int[]{barLeft, lineY - 2, SITES_PANEL_WIDTH - 26 - 6, 12};
                    }
                    lineY += MATERIALS_HEADER_HEIGHT - 2;
                    for (int m = 0; m < materialRows; m++) {
                        extractMaterialRow(graphics, font, materials.get(m), barLeft, lineY);
                        lineY += MATERIAL_ROW_HEIGHT;
                    }
                    if (materialsExpanded && materials.size() > MAX_MATERIAL_ROWS) {
                        graphics.text(font, Component.translatable("screen.villagemod.village_view.materials_more",
                                materials.size() - MAX_MATERIAL_ROWS), barLeft, lineY + 1, 0xFFAAAAAA);
                    }
                }
                y += SITE_ROW_HEIGHT + extra;
            } else {
                graphics.item(constructionIcon(), left + 6, y + 1);
                graphics.text(font, name, left + 26, y + 1, 0xFFFFFFFF);
                graphics.text(font, Component.translatable("screen.villagemod.village_view.queued"), left + 26, y + 12, 0xFFAAAAAA);
                y += SITE_ROW_HEIGHT;
            }
        }
        if (list.size() > rows) {
            graphics.text(font, Component.translatable("screen.villagemod.village_view.sites_more", list.size() - rows),
                    left + 7, y, 0xFFAAAAAA);
        }
    }

    // Uma linha da lista de materiais: ícone, nome e "tem/precisa" (verde se dá, vermelho se falta).
    private static void extractMaterialRow(GuiGraphicsExtractor graphics, Font font, VillageSitesPayload.MaterialInfo material, int x, int y) {
        ItemStack stack = stackOf(material.item());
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
        ItemStack stack = stackOf(first.getKey());
        Component itemName = stack.isEmpty() ? Component.literal(first.getKey()) : stack.getHoverName();
        Component text = Component.translatable("screen.villagemod.village_view.missing", first.getValue(), itemName);
        return missing.size() > 1
                ? Component.translatable("screen.villagemod.village_view.missing_more", text, missing.size() - 1)
                : text;
    }

    // O ItemStack de um id ("minecraft:oak_log"); vazio se o item não existe (mod removido, por exemplo).
    private static ItemStack stackOf(String id) {
        Identifier identifier = Identifier.tryParse(id);
        return identifier != null && BuiltInRegistries.ITEM.containsKey(identifier)
                ? new ItemStack(BuiltInRegistries.ITEM.getValue(identifier))
                : ItemStack.EMPTY;
    }
}
