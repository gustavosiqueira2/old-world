package com.oldworld.client.view;

import com.oldworld.core.economy.ProductionChain;
import com.oldworld.network.BlueprintCatalogPayload;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

// BARRA DE CONSTRUÇÃO da visão da vila, embaixo no centro (pedido do usuário, referência em docs/ui):
// sem texto, só botões com ícone, organizados em GRUPOS.
//
//   +------------------------------------------------+
//   | [martelo] | [rua] [casa] [armazém] | [rosto]    |   <- grupo "build" aberto
//   +------------------------------------------------+
//   | [martelo] [rosto] | [mina] [pão] ... [mercado] |   <- grupo "work" aberto
//   +------------------------------------------------+
//
// CADEIAS DE PRODUÇÃO (ProductionChain): no grupo "work", depois dos prédios de trabalho, um botão por
// cadeia (o ícone do produto, ex.: pão). Clicar abre um PAINEL ACIMA da barra com uma etapa por botão,
// ligadas por setas, e cada etapa coloca o prédio dela:
//
//            +---------------------+
//            | [trigo]  ->  [pão]  |     <- trigo = Fazenda de Trigo, pão = Padaria
//            +---------------------+
// Os prédios de uma cadeia só aparecem dentro dela (não repetem soltos no grupo).
//
//  - Os botões grandes são os GRUPOS. Clicar abre o grupo (e fecha o outro); clicar de novo fecha.
//  - O grupo aberto EXPANDE logo depois do botão dele (entre ele e o próximo grupo), com linhas separadoras:
//    cada botão é UMA PLANTA (clicou = já começa a posicionar, PlacementMode) ou a RUA (RoadMode).
//      grupo "build" (martelo): ruas, casas e armazém;
//      grupo "work" (rosto):    trabalho, centro da vila e estruturas (o mercado).
//  - Mouse em cima de um botão: tooltip com o nome, o custo em material e (se a vila não pode ter) o motivo.
//  - Planta que a vila não pode ter (ex.: já tem uma praça): botão apagado, não clica.
//
// A lista de plantas vem do servidor (BlueprintCatalog) e é pedida de novo a cada segundo enquanto um
// grupo está aberto, porque o que a vila pode ter muda (ex.: a praça ficou pronta).
// Tudo aqui é desenhado e clicado à mão (sem os Button do jogo), porque os botões mudam a cada quadro.
public final class BuildMenu {
    private BuildMenu() {
    }

    // Os grupos, na ordem da barra.
    public static final String GROUP_BUILD = "build";
    public static final String GROUP_WORK = "work";
    public static final List<String> GROUPS = List.of(GROUP_BUILD, GROUP_WORK);
    // O botão da rua (as plantas usam o id delas como chave).
    public static final String ROAD = "road";
    // O botão de uma cadeia de produção: "chain:" + id da cadeia (ex.: "chain:bread").
    public static final String CHAIN_PREFIX = "chain:";

    // As categorias de planta (ids da BuildingCategory) de cada grupo.
    private static List<String> categoriesOf(String group) {
        return group.equals(GROUP_BUILD) ? List.of("house", "storage") : List.of("work", "center", "strut");
    }

    // Tamanhos, em pixels da GUI.
    public static final int SLOT = 22;          // um botão (o item tem 16x16, no meio)
    private static final int GAP = 2;           // espaço entre dois botões
    private static final int PADDING = 3;       // espaço entre a borda da barra e os botões
    private static final int SEPARATOR = 9;     // a linha entre os grupos e os botões do grupo aberto
    private static final int ARROW = 16;        // o espaço da seta entre duas etapas de uma cadeia
    private static final int PANEL_GAP = 2;     // espaço entre o painel da cadeia e a barra
    public static final int BOTTOM_MARGIN = 6;  // distância da barra até a borda de baixo da tela
    public static final int BAR_HEIGHT = SLOT + PADDING * 2;
    private static final int REFRESH_TICKS = 20;

    // Cores (as mesmas dos outros painéis, com o dourado da referência para o que está aberto/escolhido).
    private static final int BAR_COLOR = 0xE0202020;
    private static final int BORDER_COLOR = 0xFF8B8B8B;
    private static final int SLOT_COLOR = 0xFF2C2C2C;
    private static final int SLOT_HOVER_COLOR = 0xFF404040;
    private static final int SLOT_BORDER = 0xFF555555;
    private static final int SELECTED_BORDER = 0xFFFFD34A;

    // Grupo aberto (GROUP_BUILD / GROUP_WORK) ou null = só os botões dos grupos.
    @Nullable
    private static String open;
    // Cadeia de produção aberta (id, ex.: "bread"), com o painel dela acima da barra; null = nenhuma.
    @Nullable
    private static String openChain;
    private static int ticks;

    // Os botões desenhados no último quadro (para os cliques, o mouse e os testes).
    // key = o grupo, ROAD, CHAIN_PREFIX + id da cadeia, ou o id da planta; entry = a planta (null nos grupos,
    // na rua e nas cadeias); chain = a cadeia do botão (só no botão da cadeia).
    private record Slot(int x, int y, String key, BlueprintCatalogPayload.@Nullable Entry entry, boolean group,
                        @Nullable ProductionChain chain) {
        boolean contains(double mouseX, double mouseY) {
            return mouseX >= x && mouseX < x + SLOT && mouseY >= y && mouseY < y + SLOT;
        }
    }

    private static final List<Slot> slots = new ArrayList<>();
    // Retângulo da barra no último quadro.
    private static int barLeft;
    private static int barTop;
    private static int barRight;
    private static int barBottom;
    // Retângulo do painel da cadeia no último quadro (tudo 0 = não desenhado).
    private static int panelLeft;
    private static int panelTop;
    private static int panelRight;
    private static int panelBottom;

    public static void initialize() {
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            IsometricViewScreen view = IsometricViewScreen.active();
            if (view != null && open != null && ++ticks % REFRESH_TICKS == 0) {
                BlueprintCatalog.request(view.villageId());
            }
        });
    }

    // Clique num GRUPO: abre (fechando o outro) ou, se já estava aberto, fecha.
    // Trocar de grupo desiste da planta/rua que estava sendo posicionada.
    public static void toggleGroup(String group) {
        PlacementMode.stop();
        RoadMode.stop();
        openChain = null;
        if (group.equals(open)) {
            open = null;
            return;
        }
        open = group;
        ticks = 0;
        IsometricViewScreen view = IsometricViewScreen.active();
        if (view != null) {
            BlueprintCatalog.request(view.villageId()); // pede na hora, para não esperar 1 segundo
        }
    }

    // Fecha o grupo aberto (e o que estava sendo posicionado). Devolve true se havia grupo aberto (o ESC usa).
    public static boolean close() {
        boolean wasOpen = open != null;
        open = null;
        openChain = null;
        PlacementMode.stop();
        RoadMode.stop();
        return wasOpen;
    }

    @Nullable
    public static String openGroup() {
        return open;
    }

    // A cadeia de produção aberta (id) ou null.
    @Nullable
    public static String openChain() {
        return openChain;
    }

    // Abre/fecha o painel de uma cadeia (clicar de novo fecha). Trocar de cadeia desiste do que estava
    // sendo posicionado.
    public static void toggleChain(String chainId) {
        PlacementMode.stop();
        RoadMode.stop();
        openChain = chainId.equals(openChain) ? null : chainId;
    }

    // O mouse está em cima da barra ou do painel da cadeia? (então o clique e o destaque não vão para o mundo)
    public static boolean isMouseOver(double x, double y) {
        boolean overBar = x >= barLeft && x < barRight && y >= barTop && y < barBottom;
        boolean overPanel = x >= panelLeft && x < panelRight && y >= panelTop && y < panelBottom;
        return overBar || overPanel;
    }

    // O X da direita da barra no último quadro (o painel do canto inferior direito não pode encostar nela).
    public static int right() {
        return barRight;
    }

    // O Y de cima da barra (as dicas e o painel de informações ficam acima dela).
    public static int top(int screenHeight) {
        return screenHeight - BOTTOM_MARGIN - BAR_HEIGHT;
    }

    // O Y de cima do que a barra ocupa, contando o painel da cadeia aberta (a linha de dicas sobe junto).
    public static int contentTop(int screenHeight) {
        return openChain == null ? top(screenHeight) : top(screenHeight) - PANEL_GAP - BAR_HEIGHT;
    }

    // Clique: num grupo abre/fecha; numa planta começa a posicionar (de novo nela = desiste); na rua liga/desliga
    // o modo rua. Qualquer clique dentro da barra fica com ela (não seleciona a construção atrás).
    public static boolean mouseClicked(double x, double y, int villageId) {
        if (!isMouseOver(x, y)) {
            return false;
        }
        for (Slot slot : slots) {
            if (!slot.contains(x, y)) {
                continue;
            }
            if (slot.group()) {
                toggleGroup(slot.key());
            } else if (slot.chain() != null) {
                toggleChain(slot.chain().id());
            } else if (slot.key().equals(ROAD)) {
                RoadMode.toggle(villageId);
            } else if (slot.entry() != null && !slot.entry().isBlocked()) {
                if (slot.key().equals(PlacementMode.blueprintId())) {
                    PlacementMode.stop();
                } else {
                    RoadMode.stop();
                    PlacementMode.start(villageId, slot.entry());
                }
            }
            break;
        }
        return true;
    }

    // O meio de um botão desenhado no último quadro (grupo, ROAD ou id da planta), em pixels da GUI;
    // null se ele não está na tela. Para os testes clicarem.
    public static double @Nullable [] buttonCenter(String key) {
        for (Slot slot : slots) {
            if (slot.key().equals(key)) {
                return new double[]{slot.x() + SLOT / 2.0, slot.y() + SLOT / 2.0};
            }
        }
        return null;
    }

    // ---- Desenho ----

    // Um botão do grupo aberto: a rua, uma planta ou uma cadeia de produção.
    private record Button(String key, BlueprintCatalogPayload.@Nullable Entry entry, @Nullable ProductionChain chain) {
    }

    public static void extract(GuiGraphicsExtractor graphics, Font font, int width, int height, int villageId,
                               int mouseX, int mouseY) {
        slots.clear();
        panelLeft = panelTop = panelRight = panelBottom = 0;
        // Os botões do grupo aberto: a rua (só no martelo), as plantas dele e, no trabalho, as cadeias
        // logo depois dos prédios de trabalho. Plantas de uma cadeia ficam só dentro dela.
        List<Button> buttons = new ArrayList<>();
        String group = open;
        if (group != null) {
            if (group.equals(GROUP_BUILD)) {
                buttons.add(new Button(ROAD, null, null));
            }
            if (BlueprintCatalog.received(villageId)) {
                for (String category : categoriesOf(group)) {
                    for (BlueprintCatalogPayload.Entry entry : BlueprintCatalog.of(category)) {
                        if (!ProductionChain.inAnyChain(entry.id())) {
                            buttons.add(new Button(entry.id(), entry, null));
                        }
                    }
                    if (category.equals("work")) {
                        for (ProductionChain chain : ProductionChain.ALL) {
                            buttons.add(new Button(CHAIN_PREFIX + chain.id(), null, chain));
                        }
                    }
                }
            }
        }
        // Largura: os grupos + (com um aberto) uma linha antes e, se ele não é o último, outra depois dos botões.
        // Cada botão conta com o GAP depois dele; no fim da barra o último GAP sai. Com o grupo aberto por
        // último, o último botão é uma PLANTA (o GAP dela já foi tirado no "- GAP" dos grupos), então não
        // tira de novo (antes tirava, e a borda direita ficava 2 px mais fina que a esquerda).
        boolean openIsLast = group != null && group.equals(GROUPS.getLast());
        int contentWidth = GROUPS.size() * (SLOT + GAP) - GAP;
        if (group != null) {
            contentWidth += SEPARATOR - GAP + buttons.size() * (SLOT + GAP) + (openIsLast ? 0 : SEPARATOR - GAP);
        }
        int barWidth = contentWidth + PADDING * 2;
        barLeft = (width - barWidth) / 2;
        barTop = top(height);
        barRight = barLeft + barWidth;
        barBottom = barTop + BAR_HEIGHT;

        graphics.nextStratum();
        graphics.fill(barLeft, barTop, barRight, barBottom, BAR_COLOR);
        graphics.outline(barLeft, barTop, barWidth, BAR_HEIGHT, BORDER_COLOR);

        int x = barLeft + PADDING;
        int y = barTop + PADDING;
        List<Component> tooltip = null;
        List<Slot> blocked = new ArrayList<>();
        List<Slot> chainButtons = new ArrayList<>(); // ganham a bolinha de "abre uma cadeia"
        Slot chainSlot = null; // o botão da cadeia aberta (o painel fica em cima dele)
        int have = VillagePanels.villageMaterial(villageId);
        for (String g : GROUPS) {
            // O botão do grupo.
            Slot groupSlot = new Slot(x, y, g, null, true, null);
            slots.add(groupSlot);
            extractSlot(graphics, groupSlot, g.equals(group), mouseX, mouseY);
            if (g.equals(GROUP_BUILD)) {
                graphics.item(new ItemStack(Items.MACE), x + 3, y + 3); // o "martelo" da construção
            } else {
                VillagePanels.extractWorkforceIcon(graphics, x + 3, y + 3); // a silhueta do workforce: trabalho
            }
            if (groupSlot.contains(mouseX, mouseY)) {
                tooltip = List.of(Component.translatable("screen.oldworld.build_menu.group." + g));
            }
            x += SLOT + GAP;
            if (!g.equals(group)) {
                continue;
            }
            // O grupo aberto expande AQUI, entre ele e o próximo grupo: linha, botões, linha.
            x = separator(graphics, x, y);
            for (Button button : buttons) {
                BlueprintCatalogPayload.Entry entry = button.entry();
                ProductionChain chain = button.chain();
                Slot slot = new Slot(x, y, button.key(), entry, false, chain);
                slots.add(slot);
                boolean selected = chain != null ? chain.id().equals(openChain)
                        : entry == null ? RoadMode.active() : button.key().equals(PlacementMode.blueprintId());
                extractSlot(graphics, slot, selected, mouseX, mouseY);
                ItemStack icon = chain != null ? VillagePanels.stackOf(chain.icon())
                        : entry == null ? new ItemStack(Items.DIRT_PATH) : VillagePanels.stackOf(entry.icon());
                graphics.item(icon.isEmpty() ? new ItemStack(Items.BRICKS) : icon, x + 3, y + 3);
                if (entry != null && entry.isBlocked()) {
                    blocked.add(slot);
                }
                if (chain != null) {
                    chainButtons.add(slot);
                    if (chain.id().equals(openChain)) {
                        chainSlot = slot;
                    }
                }
                if (slot.contains(mouseX, mouseY)) {
                    tooltip = chain != null ? List.of(Component.translatable(chain.nameKey()))
                            : entry == null ? List.of(Component.translatable("screen.oldworld.road.button"))
                            : tooltipOf(entry, have);
                }
                x += SLOT + GAP;
            }
            if (!openIsLast) {
                x = separator(graphics, x, y);
            }
        }
        // O painel da cadeia aberta, acima da barra.
        if (chainSlot != null) {
            List<Component> panelTooltip = extractChainPanel(graphics, chainSlot, width, have, blocked, mouseX, mouseY);
            if (panelTooltip != null) {
                tooltip = panelTooltip;
            }
        } else if (BlueprintCatalog.received(villageId)) {
            openChain = null; // o botão da cadeia não está mais na barra: o painel fecha junto
        }
        // Plantas bloqueadas ficam "apagadas": um véu escuro POR CIMA do ícone (numa camada acima dele).
        if (!blocked.isEmpty()) {
            graphics.nextStratum();
            for (Slot slot : blocked) {
                graphics.fill(slot.x() + 1, slot.y() + 1, slot.x() + SLOT - 1, slot.y() + SLOT - 1, 0xB0202020);
            }
        }
        // Botões que abrem uma CADEIA: uma bolinha branca no meio da borda de cima (pedido do usuário),
        // numa camada acima do ícone.
        if (!chainButtons.isEmpty()) {
            graphics.nextStratum();
            for (Slot slot : chainButtons) {
                extractChainDot(graphics, slot.x() + SLOT / 2, slot.y());
            }
        }
        if (tooltip != null) {
            graphics.setComponentTooltipForNextFrame(font, tooltip, mouseX, mouseY);
        }
    }

    // O PAINEL da cadeia de produção: uma etapa por botão (o ícone do que ela produz), com uma seta entre
    // duas etapas, centralizado em cima do botão da cadeia. Cada etapa é a planta dela (clicou = posiciona).
    // Devolve o tooltip do botão embaixo do mouse (ou null).
    @Nullable
    private static List<Component> extractChainPanel(GuiGraphicsExtractor graphics, Slot chainSlot, int screenWidth,
                                                     int have, List<Slot> blocked, int mouseX, int mouseY) {
        ProductionChain chain = chainSlot.chain();
        int steps = chain.steps().size();
        int panelWidth = PADDING * 2 + steps * SLOT + (steps - 1) * ARROW;
        int left = chainSlot.x() + SLOT / 2 - panelWidth / 2;
        left = Math.clamp(left, 2, Math.max(2, screenWidth - panelWidth - 2)); // não sai da tela
        int top = barTop - PANEL_GAP - BAR_HEIGHT;
        panelLeft = left;
        panelTop = top;
        panelRight = left + panelWidth;
        panelBottom = top + BAR_HEIGHT;

        graphics.nextStratum();
        graphics.fill(panelLeft, panelTop, panelRight, panelBottom, BAR_COLOR);
        graphics.outline(panelLeft, panelTop, panelWidth, BAR_HEIGHT, BORDER_COLOR);

        List<Component> tooltip = null;
        int x = left + PADDING;
        int y = top + PADDING;
        for (int i = 0; i < steps; i++) {
            ProductionChain.Step step = chain.steps().get(i);
            BlueprintCatalogPayload.Entry entry = findEntry(step.blueprintId());
            Slot slot = new Slot(x, y, step.blueprintId(), entry, false, null);
            slots.add(slot);
            extractSlot(graphics, slot, step.blueprintId().equals(PlacementMode.blueprintId()), mouseX, mouseY);
            graphics.item(VillagePanels.stackOf(step.icon()), x + 3, y + 3);
            if (entry == null || entry.isBlocked()) {
                blocked.add(slot); // planta que a vila não pode ter (ou que não veio do servidor): apagada
            }
            if (slot.contains(mouseX, mouseY) && entry != null) {
                tooltip = tooltipOf(entry, have);
            }
            x += SLOT;
            if (i < steps - 1) {
                extractArrow(graphics, x, y + SLOT / 2);
                x += ARROW;
            }
        }
        return tooltip;
    }

    // A bolinha dos botões de cadeia, centrada em (cx, cy): um "+" de 3x3 pixels brancos (nesse tamanho
    // parece redondo) com um contorno escuro em volta, para aparecer em cima da borda cinza do botão.
    private static void extractChainDot(GuiGraphicsExtractor graphics, int cx, int cy) {
        int outline = 0xFF1A1A1A;
        graphics.fill(cx - 1, cy - 2, cx + 2, cy + 3, outline); // contorno (um "+" maior)
        graphics.fill(cx - 2, cy - 1, cx + 3, cy + 2, outline);
        int white = 0xFFFFFFFF;
        graphics.fill(cx, cy - 1, cx + 1, cy + 2, white);       // a bolinha
        graphics.fill(cx - 1, cy, cx + 2, cy + 1, white);
    }

    // Uma seta "->" feita de retângulos, de x até x + ARROW, na altura yMid.
    private static void extractArrow(GuiGraphicsExtractor graphics, int x, int yMid) {
        int color = 0xFFDDDDDD;
        graphics.fill(x + 3, yMid - 1, x + ARROW - 5, yMid + 1, color); // o corpo
        for (int i = 0; i < 4; i++) {                                   // a ponta (um triângulo)
            graphics.fill(x + ARROW - 7 + i, yMid - 4 + i, x + ARROW - 6 + i, yMid + 4 - i, color);
        }
    }

    // A planta com este id na lista que veio do servidor (null se não veio).
    private static BlueprintCatalogPayload.@Nullable Entry findEntry(String blueprintId) {
        for (BlueprintCatalogPayload.Entry entry : BlueprintCatalog.all()) {
            if (entry.id().equals(blueprintId)) {
                return entry;
            }
        }
        return null;
    }

    // Uma linha separadora vertical. x = logo depois do último botão (com o GAP dele); devolve o x do próximo.
    private static int separator(GuiGraphicsExtractor graphics, int x, int y) {
        x -= GAP; // o espaço do separador entra no lugar do GAP
        int lineX = x + SEPARATOR / 2;
        graphics.fill(lineX, y + 2, lineX + 1, y + SLOT - 2, BORDER_COLOR);
        return x + SEPARATOR;
    }

    // O fundo de um botão: mais claro com o mouse em cima, borda dourada quando aberto/escolhido.
    private static void extractSlot(GuiGraphicsExtractor graphics, Slot slot, boolean selected, int mouseX, int mouseY) {
        boolean hover = slot.contains(mouseX, mouseY);
        graphics.fill(slot.x(), slot.y(), slot.x() + SLOT, slot.y() + SLOT, hover ? SLOT_HOVER_COLOR : SLOT_COLOR);
        graphics.outline(slot.x(), slot.y(), SLOT, SLOT, selected ? SELECTED_BORDER : SLOT_BORDER);
    }

    // Tooltip de uma planta: o nome, o custo (vermelho se a vila ainda não tem o material) e o motivo do bloqueio.
    private static List<Component> tooltipOf(BlueprintCatalogPayload.Entry entry, int have) {
        List<Component> lines = new ArrayList<>();
        lines.add(Component.translatable(nameKey(entry.id())));
        boolean missing = have >= 0 && have < entry.material();
        lines.add(Component.translatable("screen.oldworld.build_menu.cost", entry.material())
                .withStyle(missing ? ChatFormatting.RED : ChatFormatting.GRAY));
        if (entry.isBlocked()) {
            lines.add(blockedText(entry).copy().withStyle(ChatFormatting.RED));
        }
        return lines;
    }

    // "A vila já tem um centro: Praça" (a tradução de cada motivo fica em screen.oldworld.build_menu.blocked.*).
    public static Component blockedText(BlueprintCatalogPayload.Entry entry) {
        Component blocking = entry.blockingId().isEmpty() ? Component.empty()
                : Component.translatable(nameKey(entry.blockingId()));
        return Component.translatable("screen.oldworld.build_menu.blocked." + entry.blocked(), blocking);
    }

    // Mesma regra do Blueprint.nameKey (do core): "oldworld:e_fac_bread" -> "blueprint.oldworld.e_fac_bread".
    private static String nameKey(String blueprintId) {
        return "blueprint." + blueprintId.replace(':', '.');
    }
}
