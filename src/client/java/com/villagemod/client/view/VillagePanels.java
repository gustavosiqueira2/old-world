package com.villagemod.client.view;

import com.villagemod.world.BuildReasons;
import com.villagemod.client.render.SettlerRenderer;
import com.villagemod.core.need.NeedReport;
import com.villagemod.core.need.NeedStatus;
import com.villagemod.core.need.NeedType;
import com.villagemod.core.village.SettlerKind;
import com.villagemod.core.work.WorkTask;
import com.villagemod.network.RequestVillageInventoryPayload;
import com.villagemod.network.RequestVillageResidentsPayload;
import com.villagemod.network.RequestVillageSummaryPayload;
import com.villagemod.network.RequestVillageTasksPayload;
import com.villagemod.network.SetTaskPriorityPayload;
import com.villagemod.network.VillageResidentsPayload;
import com.villagemod.network.VillageSummaryPayload;
import com.villagemod.network.VillageTasksPayload;
import com.villagemod.registry.ModItems;
import com.villagemod.world.VillageNeeds;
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
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

// Os PAINÉIS da vila (inventário, tarefas, moradores e necessidades): o estado, os dados e o desenho.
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
    // Espaço livre embaixo da tela para os botões e as dicas da visão (os painéis não descem até lá).
    private static final int BOTTOM_RESERVED = 40;
    // Inventário
    private static final int SLOT = 18;           // tamanho de um slot, em pixels (igual ao dos baús do jogo)
    private static final int COLUMNS = 9;
    private static final int MAX_ROWS = 6;
    // Tarefas
    static final int TASKS_PANEL_WIDTH = 200;
    private static final int TASK_BASE_HEIGHT = 32;        // nome, barra e linha do trabalhador
    private static final int TASK_GAP = 4;                 // espaço entre duas tarefas
    private static final int PRIORITY_SIZE = 14;           // o quadradinho com o número da prioridade
    static final int MISSING_LINE_HEIGHT = 10;     // linha extra "Faltam: ..." quando falta material
    private static final int MATERIALS_HEADER_HEIGHT = 12; // linha clicável "Materiais"
    static final int MATERIAL_ROW_HEIGHT = 17;     // uma linha por material (ícone 16x16)
    private static final int MAX_MATERIAL_ROWS = 10;
    // Moradores
    private static final int RESIDENTS_PANEL_WIDTH = 176;
    private static final int RESIDENT_ROW_HEIGHT = 20;
    // Necessidades (mesma largura das tarefas: ficam uma em cima da outra, na coluna da direita)
    private static final int NEED_ROW_HEIGHT = 32; // 3 linhas: nome/estado, estoque, saldo (H5.6)
    // Dados novos do servidor a cada 1 segundo, enquanto algum painel estiver visível.
    private static final int REFRESH_TICKS = 20;

    // Os ícones são criados na hora de desenhar (métodos), e NÃO em campos "static final": esta classe
    // carrega durante a inicialização do mod, ANTES de o Minecraft preparar os itens, e criar um
    // ItemStack nessa hora trava o jogo ("Components not bound yet").
    static ItemStack constructionIcon() {
        return new ItemStack(Items.BRICKS);
    }

    static ItemStack residentsIcon() {
        return new ItemStack(ModItems.SETTLER_SPAWN_EGG);
    }

    static ItemStack needsIcon() {
        return new ItemStack(Items.BREAD);
    }

    // O ícone de cada necessidade no painel.
    private static ItemStack needIcon(NeedType type) {
        return switch (type) {
            case FOOD -> new ItemStack(Items.BREAD);
        };
    }

    // ---- Estado ----
    // De qual vila são os dados mostrados (-1 = nenhuma) e o nome dela.
    //  - Na visão isométrica: a vila da visão.
    //  - Fora dela: a vila onde o jogador ESTÁ (o servidor diz qual é a cada segundo). Fora de
    //    todas as vilas, fica -1 e os painéis fixados somem; ao entrar em outra vila, mostram a nova.
    private static int villageId = -1;
    private static String villageName = "";
    // Aberto = aparece na visão isométrica. Fixado = aparece também fora dela, no HUD.
    // O pino é uma preferência do TIPO de painel (vale para qualquer vila), não de uma vila só.
    private static boolean inventoryOpen;
    private static boolean inventoryPinned;
    private static boolean tasksOpen;
    private static boolean tasksPinned;
    private static boolean residentsOpen;
    private static boolean residentsPinned;
    private static boolean needsOpen;
    private static boolean needsPinned;
    // Tarefas com a lista de materiais aberta (pela chave da tarefa).
    private static final Set<String> expandedTasks = new HashSet<>();
    // Dados recebidos do servidor (null = ainda esperando a primeira resposta).
    @Nullable
    private static VillageSummaryPayload summary;
    @Nullable
    private static Map<String, Integer> inventory;
    @Nullable
    private static VillageTasksPayload tasks;
    @Nullable
    private static VillageResidentsPayload residents;
    private static int refreshTimer;

    // Áreas clicáveis desenhadas no último quadro.
    private enum ClickKind { INVENTORY_PIN, TASKS_PIN, RESIDENTS_PIN, NEEDS_PIN, PRIORITY, MATERIALS }

    // Uma área clicável: retângulo (x, y, largura, altura), o que ela faz, e de qual tarefa é (se for).
    private record ClickArea(int x, int y, int width, int height, ClickKind kind, String taskKey, int priority) {
        boolean contains(double mouseX, double mouseY) {
            return mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height;
        }
    }

    private static final List<ClickArea> clickAreas = new ArrayList<>();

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
        //    (as necessidades vêm junto com ele);
        //  - inventário, tarefas e moradores, se esses painéis estiverem visíveis (na visão ou fixados).
        // Na visão: os dados da vila da visão. Fora dela: da vila ONDE O JOGADOR ESTÁ (id CURRENT = -1);
        // o servidor descobre qual é pela posição dele e responde (ou responde "nenhuma").
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            boolean inView = isViewOpen(client);
            if (client.player == null || (inView && villageId < 0) || --refreshTimer > 0) {
                return;
            }
            refreshTimer = REFRESH_TICKS;
            int requested = inView ? villageId : RequestVillageTasksPayload.CURRENT;
            ClientPlayNetworking.send(new RequestVillageSummaryPayload(requested));
            if (inView ? inventoryOpen : inventoryPinned) {
                ClientPlayNetworking.send(new RequestVillageInventoryPayload(requested));
            }
            if (inView ? tasksOpen : tasksPinned) {
                ClientPlayNetworking.send(new RequestVillageTasksPayload(requested));
            }
            if (inView ? residentsOpen : residentsPinned) {
                ClientPlayNetworking.send(new RequestVillageResidentsPayload(requested));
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
        tasksOpen |= tasksPinned;
        residentsOpen |= residentsPinned;
        needsOpen |= needsPinned;
        refreshTimer = 0;
    }

    public static int villageId() {
        return villageId;
    }

    // Respostas do servidor.
    //  - Na visão: só aceita se for da vila da visão (pode ser uma resposta atrasada de antes).
    //  - Fora dela: a resposta diz em qual vila o jogador está; se mudou, os painéis trocam de vila.
    public static void receiveInventory(int id, String name, Map<String, Integer> items) {
        if (acceptFrom(id, name)) {
            inventory = items;
        }
    }

    public static void receiveSummary(VillageSummaryPayload payload) {
        if (acceptFrom(payload.villageId(), payload.villageName())) {
            summary = payload;
        }
    }

    public static void receiveTasks(VillageTasksPayload payload) {
        if (acceptFrom(payload.villageId(), payload.villageName())) {
            tasks = payload;
        }
    }

    public static void receiveResidents(VillageResidentsPayload payload) {
        if (acceptFrom(payload.villageId(), payload.villageName())) {
            residents = payload;
        }
    }

    private static boolean acceptFrom(int id, String name) {
        if (isViewOpen(Minecraft.getInstance())) {
            return id == villageId;
        }
        switchVillage(id, name); // fora da visão: o servidor manda na vila mostrada (-1 = nenhuma)
        return id >= 0;
    }

    // Troca a vila dos painéis. Os dados da vila anterior são jogados fora, para não aparecer
    // o inventário de uma vila com as tarefas de outra.
    private static void switchVillage(int id, String name) {
        if (id != villageId) {
            villageId = id;
            summary = null;
            inventory = null;
            tasks = null;
            residents = null;
            expandedTasks.clear();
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

    public static boolean tasksOpen() {
        return tasksOpen;
    }

    public static boolean residentsOpen() {
        return residentsOpen;
    }

    public static boolean needsOpen() {
        return needsOpen;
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

    public static void toggleTasks() {
        tasksOpen = !tasksOpen;
        if (tasksOpen) {
            tasks = null;
            refreshTimer = 0;
        } else {
            tasksPinned = false;
        }
    }

    public static void toggleResidents() {
        residentsOpen = !residentsOpen;
        if (residentsOpen) {
            residents = null;
            refreshTimer = 0;
        } else {
            residentsPinned = false;
        }
    }

    // Os dados das necessidades vêm no resumo, que é pedido sempre: não precisa pedir nada aqui.
    public static void toggleNeeds() {
        needsOpen = !needsOpen;
        if (!needsOpen) {
            needsPinned = false;
        }
    }

    // Abre/fecha a lista de materiais de TODAS as tarefas que têm materiais (usado pelos testes).
    public static void toggleAllMaterials() {
        if (!expandedTasks.isEmpty()) {
            expandedTasks.clear();
        } else if (tasks != null) {
            tasks.tasks().forEach(task -> expandedTasks.add(task.key()));
        }
    }

    // ESC na visão: fecha os painéis SOLTOS. Devolve true se fechou algum (senão, o ESC sai da visão).
    public static boolean closeUnpinned() {
        boolean closed = false;
        if (inventoryOpen && !inventoryPinned) {
            inventoryOpen = false;
            closed = true;
        }
        if (tasksOpen && !tasksPinned) {
            tasksOpen = false;
            closed = true;
        }
        if (residentsOpen && !residentsPinned) {
            residentsOpen = false;
            closed = true;
        }
        if (needsOpen && !needsPinned) {
            needsOpen = false;
            closed = true;
        }
        return closed;
    }

    // Clique do mouse na visão: alfinetes, prioridade de uma tarefa ou a linha "Materiais".
    // button: 0 = esquerdo, 1 = direito.
    public static boolean mouseClicked(double x, double y, int button) {
        for (ClickArea area : clickAreas) {
            if (!area.contains(x, y)) {
                continue;
            }
            switch (area.kind()) {
                case INVENTORY_PIN -> inventoryPinned = !inventoryPinned;
                case TASKS_PIN -> tasksPinned = !tasksPinned;
                case RESIDENTS_PIN -> residentsPinned = !residentsPinned;
                case NEEDS_PIN -> needsPinned = !needsPinned;
                case MATERIALS -> {
                    if (!expandedTasks.remove(area.taskKey())) {
                        expandedTasks.add(area.taskKey());
                    }
                }
                case PRIORITY -> {
                    // Esquerdo: +1. Direito: -1. Quem confere os limites (1 a 9) de verdade é o servidor.
                    int next = WorkTask.clampPriority(area.priority() + (button == 1 ? -1 : 1));
                    if (next != area.priority()) {
                        ClientPlayNetworking.send(new SetTaskPriorityPayload(villageId, area.taskKey(), next));
                    }
                }
            }
            return true;
        }
        return false;
    }

    private static void reset() {
        villageId = -1;
        villageName = "";
        inventoryOpen = inventoryPinned = tasksOpen = tasksPinned = residentsOpen = residentsPinned = false;
        needsOpen = needsPinned = false;
        summary = null;
        inventory = null;
        tasks = null;
        residents = null;
        expandedTasks.clear();
    }

    // ---- Desenho ----

    // Desenha os painéis. interactive = true na visão isométrica (alfinetes, cliques e tooltips com o mouse);
    // false no HUD (painel da vila sempre que estiver numa vila + os painéis fixados, sem mouse).
    public static void extract(GuiGraphicsExtractor graphics, Font font, int width, int height,
                               boolean interactive, int mouseX, int mouseY) {
        clickAreas.clear();
        if (villageId < 0) {
            return;
        }
        // Coluna da ESQUERDA, de cima para baixo: painel da vila, inventário, moradores.
        int nextTop = PANEL_MARGIN;
        if (summary != null && summary.villageId() == villageId) {
            nextTop = extractVillageHeader(graphics, font) + 4;
        }
        if (interactive ? inventoryOpen : inventoryPinned) {
            nextTop = extractInventoryPanel(graphics, font, nextTop, interactive, mouseX, mouseY) + 4;
        }
        if (interactive ? residentsOpen : residentsPinned) {
            extractResidentsPanel(graphics, font, nextTop, height, interactive);
        }
        // Coluna da DIREITA, de cima para baixo: necessidades, tarefas.
        int rightTop = PANEL_MARGIN;
        if (interactive ? needsOpen : needsPinned) {
            rightTop = extractNeedsPanel(graphics, font, width, rightTop, interactive) + 4;
        }
        if (interactive ? tasksOpen : tasksPinned) {
            extractTasksPanel(graphics, font, width, rightTop, height, interactive, mouseX, mouseY);
        }
    }

    // Silhuetas 9x9 (estilo dos ícones "person" do Google): adulto e criança.
    private static final Identifier PERSON_ICON = ModRegistry.id("textures/gui/person.png");
    private static final Identifier CHILD_ICON = ModRegistry.id("textures/gui/child.png");
    // Bife 9x9 (o desenho da barra de fome, só que cinza como as silhuetas): total de comida.
    private static final Identifier FOOD_ICON = ModRegistry.id("textures/gui/food.png");
    private static final int ICON_SIZE = 9;

    // PAINEL DA VILA, numa linha só: o nome da vila e, logo depois, ícones de silhueta com
    // quantos adultos e crianças moram nela e o total de comida nos baús:   Jatobá   👤 2   🧒 1   🍴 12
    // O número da comida tem a cor do estado (verde OK, laranja baixa, vermelho faltando).
    // Devolve a coordenada Y da borda de baixo, para o próximo painel ser desenhado logo abaixo.
    private static int extractVillageHeader(GuiGraphicsExtractor graphics, Font font) {
        String adults = String.valueOf(summary.adults());
        String children = String.valueOf(summary.children());
        NeedReport food = findNeed(NeedType.FOOD);
        String foodText = food == null ? "" : String.valueOf(food.supply());
        int contentWidth = font.width(villageName) + 8
                + ICON_SIZE + 2 + font.width(adults) + 6
                + ICON_SIZE + 2 + font.width(children)
                + (food == null ? 0 : 6 + ICON_SIZE + 2 + font.width(foodText));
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
        x = extractIconCount(graphics, font, CHILD_ICON, children, x, iconY, textY) + 6;
        if (food != null) {
            extractIconCount(graphics, font, FOOD_ICON, foodText, x, iconY, textY, statusColor(food.status()));
        }
        return top + panelHeight;
    }

    // A necessidade pedida, montada com os números do resumo (null se o servidor não mandou).
    private static NeedReport findNeed(NeedType type) {
        for (VillageSummaryPayload.NeedInfo info : summary.needs()) {
            if (NeedType.fromId(info.need()) == type) {
                return new NeedReport(type, info.supply(), info.perDay());
            }
        }
        return null;
    }

    // Um ícone de silhueta seguido do número. Devolve onde o próximo item pode começar.
    private static int extractIconCount(GuiGraphicsExtractor graphics, Font font, Identifier icon, String count,
                                        int x, int iconY, int textY) {
        return extractIconCount(graphics, font, icon, count, x, iconY, textY, 0xFFFFFFFF);
    }

    private static int extractIconCount(GuiGraphicsExtractor graphics, Font font, Identifier icon, String count,
                                        int x, int iconY, int textY, int color) {
        // blit da textura inteira (9x9), desenhada com 9x9 pixels.
        graphics.blit(RenderPipelines.GUI_TEXTURED, icon, x, iconY, 0.0f, 0.0f,
                ICON_SIZE, ICON_SIZE, ICON_SIZE, ICON_SIZE, ICON_SIZE, ICON_SIZE);
        x += ICON_SIZE + 2;
        graphics.text(font, count, x, textY, color);
        return x + font.width(count);
    }

    // O alfinete: cinza quando solto, amarelo quando fixado.
    private static void extractPin(GuiGraphicsExtractor graphics, int x, int y, boolean pinned) {
        int color = pinned ? 0xFFFFD34A : 0xFF8A8A8A;
        graphics.fill(x + 3, y, x + 7, y + 4, color);       // cabeça
        graphics.fill(x + 1, y + 4, x + 9, y + 5, color);   // aba
        graphics.fill(x + 4, y + 5, x + 6, y + 10, color);  // agulha
    }

    // Fundo, borda, título e (na visão) o alfinete de um painel, que vira uma área clicável.
    static void extractFrame(GuiGraphicsExtractor graphics, Font font, int left, int top, int panelWidth,
                                     int panelHeight, Component title, boolean pinned, boolean interactive, ClickKind pinKind) {
        // nextStratum: desenha o painel numa "camada" acima de tudo que já foi desenhado.
        graphics.nextStratum();
        graphics.fill(left, top, left + panelWidth, top + panelHeight, 0xE0202020); // fundo escuro, levemente transparente
        graphics.outline(left, top, panelWidth, panelHeight, 0xFF8B8B8B);         // borda cinza
        // Título cortado se for comprido demais para caber antes do alfinete.
        int titleWidth = panelWidth - 7 - PIN_SIZE - 8;
        graphics.text(font, font.substrByWidth(title, titleWidth).getString(), left + 7, top + 6, 0xFFFFFFFF);
        if (!interactive) {
            return; // no HUD não dá para clicar: nem desenha o alfinete
        }
        int pinX = left + panelWidth - PIN_SIZE - 4;
        int pinY = top + 4;
        extractPin(graphics, pinX, pinY, pinned);
        clickAreas.add(new ClickArea(pinX - 2, pinY - 2, PIN_SIZE + 4, PIN_SIZE + 4, pinKind, "", 0));
    }

    // Inventário: uma grade de slots, como a de um baú. Devolve a coordenada Y da borda de baixo.
    private static int extractInventoryPanel(GuiGraphicsExtractor graphics, Font font, int top,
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
        extractFrame(graphics, font, left, top, panelWidth, panelHeight,
                Component.translatable("screen.villagemod.village_view.inventory"), inventoryPinned, interactive,
                ClickKind.INVENTORY_PIN);

        int gridLeft = left + 7;
        int gridTop = top + 18;
        if (inventory == null) {
            graphics.text(font, Component.translatable("screen.villagemod.village_view.loading"), gridLeft, gridTop + 5, 0xFFAAAAAA);
            return top + panelHeight;
        }
        if (stacks.isEmpty()) {
            graphics.text(font, Component.translatable("screen.villagemod.village_view.inventory_empty"), gridLeft, gridTop + 5, 0xFFAAAAAA);
            return top + panelHeight;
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
        return top + panelHeight;
    }

    // ---- Painel de TAREFAS (canto superior direito) ----
    // Uma "caixa" por tarefa, na ordem em que o distribuidor atende (prioridade maior primeiro):
    //   [5] (rosto)  Casa de Teste (nível 2)
    //                ████████░░░░  62%
    //                Ana - construindo
    //                Faltam: 20x Arenito              (só se faltar)
    //                [+] Materiais (4)                (clicável; aberto, lista cada material)
    // O [5] é a PRIORIDADE: clique esquerdo +1, direito -1.
    private static void extractTasksPanel(GuiGraphicsExtractor graphics, Font font, int width, int top, int height,
                                          boolean interactive, int mouseX, int mouseY) {
        List<VillageTasksPayload.TaskInfo> list = tasks == null ? List.of() : tasks.tasks();
        int left = width - TASKS_PANEL_WIDTH - PANEL_MARGIN;  // presa na direita ("top" vem de fora: abaixo das necessidades)
        int maxBottom = height - BOTTOM_RESERVED;

        // 1º passo: quantas tarefas cabem na tela (cada uma tem uma altura diferente).
        int contentHeight = 0;
        int shown = 0;
        for (VillageTasksPayload.TaskInfo task : list) {
            int taskHeight = taskHeight(task);
            if (top + 18 + contentHeight + taskHeight + MISSING_LINE_HEIGHT > maxBottom && shown > 0) {
                break;
            }
            contentHeight += taskHeight + TASK_GAP;
            shown++;
        }
        boolean more = shown < list.size();
        int panelHeight = 22 + Math.max(contentHeight, 14) + (more ? MISSING_LINE_HEIGHT : 0);
        Component title = Component.translatable("screen.villagemod.village_view.tasks", list.size());
        extractFrame(graphics, font, left, top, TASKS_PANEL_WIDTH, panelHeight, title, tasksPinned, interactive,
                ClickKind.TASKS_PIN);

        int y = top + 18;
        if (tasks == null) {
            graphics.text(font, Component.translatable("screen.villagemod.village_view.loading"), left + 7, y + 4, 0xFFAAAAAA);
            return;
        }
        if (list.isEmpty()) {
            graphics.text(font, Component.translatable("screen.villagemod.village_view.tasks_empty"), left + 7, y + 4, 0xFFAAAAAA);
            return;
        }
        // 2º passo: desenha as que cabem.
        for (int i = 0; i < shown; i++) {
            VillageTasksPayload.TaskInfo task = list.get(i);
            extractTask(graphics, font, task, left, y, interactive, mouseX, mouseY);
            y += taskHeight(task) + TASK_GAP;
        }
        if (more) {
            graphics.text(font, Component.translatable("screen.villagemod.village_view.tasks_more", list.size() - shown),
                    left + 7, y, 0xFFAAAAAA);
        }
    }

    // Altura da caixa de uma tarefa (depende de faltar material e da lista de materiais estar aberta).
    private static int taskHeight(VillageTasksPayload.TaskInfo task) {
        int height = TASK_BASE_HEIGHT;
        if (showsMissing(task)) {
            height += MISSING_LINE_HEIGHT;
        }
        if (BuildReasons.text(task.build().reason()) != null) {
            height += MISSING_LINE_HEIGHT;
        }
        if (!task.materials().isEmpty()) {
            height += MATERIALS_HEADER_HEIGHT;
            if (expandedTasks.contains(task.key())) {
                height += Math.min(task.materials().size(), MAX_MATERIAL_ROWS) * MATERIAL_ROW_HEIGHT;
                if (task.materials().size() > MAX_MATERIAL_ROWS) {
                    height += MISSING_LINE_HEIGHT;
                }
            }
        }
        return height;
    }

    private static void extractTask(GuiGraphicsExtractor graphics, Font font, VillageTasksPayload.TaskInfo task,
                                    int left, int y, boolean interactive, int mouseX, int mouseY) {
        VillageTasksPayload.BuildInfo build = task.build();

        // Prioridade: quadradinho colorido com o número.
        int priorityX = left + 6;
        int priorityY = y + 1;
        graphics.fill(priorityX, priorityY, priorityX + PRIORITY_SIZE, priorityY + PRIORITY_SIZE, priorityColor(task.priority()));
        graphics.outline(priorityX, priorityY, PRIORITY_SIZE, PRIORITY_SIZE, 0xFF000000);
        graphics.centeredText(font, String.valueOf(task.priority()), priorityX + PRIORITY_SIZE / 2, priorityY + 3, 0xFFFFFFFF);
        if (interactive) {
            clickAreas.add(new ClickArea(priorityX, priorityY, PRIORITY_SIZE, PRIORITY_SIZE, ClickKind.PRIORITY,
                    task.key(), task.priority()));
            if (mouseX >= priorityX && mouseX < priorityX + PRIORITY_SIZE && mouseY >= priorityY && mouseY < priorityY + PRIORITY_SIZE) {
                graphics.setTooltipForNextFrame(Component.translatable("screen.villagemod.village_view.priority_tooltip",
                        task.priority()), mouseX, mouseY);
            }
        }

        // Rosto de quem está trabalhando nela (ou tijolos, se ninguém).
        int faceX = left + 24;
        if (task.worker().present()) {
            extractFace(graphics, task.worker().kind(), task.worker().variant(), faceX, y + 1);
        } else {
            graphics.item(constructionIcon(), faceX, y + 1);
        }

        // Nome da planta.
        int textLeft = left + 44;
        int textWidth = TASKS_PANEL_WIDTH - 44 - 6;
        Component name = Component.translatable("blueprint." + build.blueprintId().replace(':', '.'));
        graphics.text(font, font.substrByWidth(name, textWidth).getString(), textLeft, y + 1, 0xFFFFFFFF);

        // Barra de progresso: laranja limpando, verde construindo, vermelha travada (faltando material).
        int barWidth = textWidth - 30;
        int barTop = y + 12;
        int filled = barWidth * build.percent() / 100;
        int barColor = task.blocked() ? 0xFFD04040 : build.clearing() ? 0xFFD9902B : 0xFF5FBF4A;
        graphics.fill(textLeft, barTop, textLeft + barWidth, barTop + 5, 0xFF3A3A3A);
        graphics.fill(textLeft, barTop, textLeft + filled, barTop + 5, barColor);
        graphics.text(font, build.percent() + "%", textLeft + barWidth + 4, barTop - 2, 0xFFFFFFFF);

        // Quem está nela e o que está fazendo; ou por que ninguém está.
        Component workerLine;
        if (task.blocked() && "queued".equals(task.status())) {
            // Na fila, ainda não começou: só começa com 100% do material nos baús.
            workerLine = Component.translatable("screen.villagemod.village_view.task_queued");
        } else if (task.blocked()) {
            workerLine = Component.translatable("screen.villagemod.village_view.task_blocked");
        } else if (task.worker().present()) {
            workerLine = Component.translatable("screen.villagemod.village_view.worker", task.worker().name(),
                    Component.translatable(phaseKey(task.status(), build)));
        } else {
            workerLine = Component.translatable("screen.villagemod.village_view.no_worker");
        }
        graphics.text(font, font.substrByWidth(workerLine, textWidth).getString(), textLeft, barTop + 8,
                task.blocked() ? 0xFFFF8080 : 0xFFAAAAAA);

        int lineY = barTop + 18;
        // Travada por falta de material (ou local de trabalho sem insumo): "Faltam: 20x Tábuas de Carvalho (+1)" em vermelho.
        if (showsMissing(task)) {
            graphics.text(font, font.substrByWidth(missingText(task.missing()), textWidth).getString(), textLeft, lineY, 0xFFFF6060);
            lineY += MISSING_LINE_HEIGHT;
        }
        // H5.5: por que a vila escolheu esta obra: "Motivo: Comida faltando" (azul claro).
        Component reason = BuildReasons.text(build.reason());
        if (reason != null) {
            Component line = Component.translatable("reason.villagemod.label", reason);
            graphics.text(font, font.substrByWidth(line, textWidth).getString(), textLeft, lineY, 0xFF80C8FF);
            lineY += MISSING_LINE_HEIGHT;
        }
        // "[+] Materiais (6)": clicável na visão, abre/fecha a lista completa de materiais desta tarefa.
        List<VillageTasksPayload.MaterialInfo> materials = task.materials();
        if (!materials.isEmpty()) {
            boolean expanded = expandedTasks.contains(task.key());
            Component header = Component.translatable(expanded
                    ? "screen.villagemod.village_view.materials_open"
                    : "screen.villagemod.village_view.materials_closed", materials.size());
            graphics.text(font, header, textLeft, lineY + 1, 0xFFFFE080);
            if (interactive) {
                clickAreas.add(new ClickArea(textLeft, lineY - 1, textWidth, MATERIALS_HEADER_HEIGHT, ClickKind.MATERIALS,
                        task.key(), 0));
            }
            lineY += MATERIALS_HEADER_HEIGHT;
            if (expanded) {
                int rows = Math.min(materials.size(), MAX_MATERIAL_ROWS);
                for (int m = 0; m < rows; m++) {
                    extractMaterialRow(graphics, font, materials.get(m), textLeft, lineY, textWidth);
                    lineY += MATERIAL_ROW_HEIGHT;
                }
                if (materials.size() > MAX_MATERIAL_ROWS) {
                    graphics.text(font, Component.translatable("screen.villagemod.village_view.materials_more",
                            materials.size() - MAX_MATERIAL_ROWS), textLeft, lineY + 1, 0xFFAAAAAA);
                }
            }
        }
    }

    // Cor do quadradinho de prioridade: azul-acinzentado (baixa), verde (normal), laranja (alta), vermelho (urgente).
    private static int priorityColor(int priority) {
        if (priority >= 9) {
            return 0xFFC03838;
        }
        if (priority >= 7) {
            return 0xFFC98226;
        }
        if (priority >= 4) {
            return 0xFF4C8A44;
        }
        return 0xFF54647E;
    }

    // ---- Painel de NECESSIDADES (coluna da direita, em cima) ----
    // Uma linha por necessidade:
    //   (pão)  Comida                  Baixa
    //          Estoque: 6 (para 2 dias)
    // Os números vêm no resumo da vila; os dias e o estado são calculados aqui com o NeedReport do core.
    // Devolve a coordenada Y da borda de baixo, para o painel de tarefas vir logo abaixo.
    private static int extractNeedsPanel(GuiGraphicsExtractor graphics, Font font, int width, int top, boolean interactive) {
        List<VillageSummaryPayload.NeedInfo> list = summary == null ? List.of() : summary.needs();
        int left = width - TASKS_PANEL_WIDTH - PANEL_MARGIN;
        int panelHeight = 22 + Math.max(list.size() * NEED_ROW_HEIGHT, 14);
        extractFrame(graphics, font, left, top, TASKS_PANEL_WIDTH, panelHeight,
                Component.translatable("screen.villagemod.village_view.needs"), needsPinned, interactive, ClickKind.NEEDS_PIN);

        int y = top + 18;
        if (summary == null) {
            graphics.text(font, Component.translatable("screen.villagemod.village_view.loading"), left + 7, y + 4, 0xFFAAAAAA);
            return top + panelHeight;
        }
        int textLeft = left + 26;
        int right = left + TASKS_PANEL_WIDTH - 6;
        for (VillageSummaryPayload.NeedInfo info : list) {
            NeedType type = NeedType.fromId(info.need());
            if (type == null) {
                continue; // necessidade que este cliente não conhece
            }
            NeedReport report = new NeedReport(type, info.supply(), info.perDay());
            graphics.item(needIcon(type), left + 6, y + 1);
            graphics.text(font, Component.translatable(type.nameKey()), textLeft, y + 1, 0xFFFFFFFF);
            Component status = Component.translatable(report.status().nameKey());
            graphics.text(font, status, right - font.width(status), y + 1, statusColor(report.status()));
            graphics.text(font, Component.translatable("screen.villagemod.village_view.need_supply",
                    report.supply(), VillageNeeds.daysText(report)), textLeft, y + 11, 0xFFAAAAAA);
            // H5.6: saldo por dia e quantos moradores ainda cabem: "+2 por dia: cabem mais 2".
            if (info.balance() != VillageSummaryPayload.NeedInfo.NO_BALANCE) {
                int balance = info.balance();
                String signed = balance > 0 ? "+" + balance : String.valueOf(balance);
                Component line = balance > 0
                        ? Component.translatable("screen.villagemod.village_view.need_balance_room", signed, balance)
                        : balance == 0
                        ? Component.translatable("screen.villagemod.village_view.need_balance_full", signed)
                        : Component.translatable("screen.villagemod.village_view.need_balance_short", signed);
                int color = balance > 0 ? 0xFF7FD46A : balance == 0 ? 0xFFE0A040 : 0xFFFF6060;
                graphics.text(font, font.substrByWidth(line, right - textLeft).getString(), textLeft, y + 21, color);
            }
            y += NEED_ROW_HEIGHT;
        }
        return top + panelHeight;
    }

    private static int statusColor(NeedStatus status) {
        return switch (status) {
            case OK -> 0xFF7FD46A;      // verde
            case LOW -> 0xFFE0A040;     // laranja
            case MISSING -> 0xFFFF6060; // vermelho
        };
    }

    // ---- Painel de MORADORES (coluna da esquerda, abaixo do inventário) ----
    // Uma linha por morador: rosto, nome e o que está fazendo agora.
    private static void extractResidentsPanel(GuiGraphicsExtractor graphics, Font font, int top, int height,
                                              boolean interactive) {
        List<VillageResidentsPayload.ResidentInfo> list = residents == null ? List.of() : residents.residents();
        int left = PANEL_MARGIN;
        int maxRows = Math.max(1, (height - BOTTOM_RESERVED - top - 22 - MISSING_LINE_HEIGHT) / RESIDENT_ROW_HEIGHT);
        int shown = Math.min(list.size(), maxRows);
        boolean more = shown < list.size();
        int panelHeight = 22 + Math.max(shown * RESIDENT_ROW_HEIGHT, 14) + (more ? MISSING_LINE_HEIGHT : 0);
        Component title = Component.translatable("screen.villagemod.village_view.residents", list.size());
        extractFrame(graphics, font, left, top, RESIDENTS_PANEL_WIDTH, panelHeight, title, residentsPinned, interactive,
                ClickKind.RESIDENTS_PIN);

        int y = top + 18;
        if (residents == null) {
            graphics.text(font, Component.translatable("screen.villagemod.village_view.loading"), left + 7, y + 4, 0xFFAAAAAA);
            return;
        }
        if (list.isEmpty()) {
            graphics.text(font, Component.translatable("screen.villagemod.village_view.residents_empty"), left + 7, y + 4, 0xFFAAAAAA);
            return;
        }
        int textWidth = RESIDENTS_PANEL_WIDTH - 26 - 6;
        for (int i = 0; i < shown; i++) {
            VillageResidentsPayload.ResidentInfo resident = list.get(i);
            extractFace(graphics, resident.kind(), resident.variant(), left + 6, y + 1);
            boolean away = resident.name().isEmpty();
            Component name = away
                    ? Component.translatable("screen.villagemod.village_view.resident_away")
                    : Component.literal(resident.name());
            // Com fome (não comeu na última refeição): aviso vermelho no fim da linha do nome.
            int nameWidth = textWidth;
            if (resident.hungry()) {
                Component hungry = Component.translatable("screen.villagemod.village_view.hungry");
                int hungryWidth = font.width(hungry);
                graphics.text(font, hungry, left + RESIDENTS_PANEL_WIDTH - 6 - hungryWidth, y + 1, 0xFFFF6060);
                nameWidth -= hungryWidth + 4;
            }
            graphics.text(font, font.substrByWidth(name, nameWidth).getString(), left + 26, y + 1, away ? 0xFFAAAAAA : 0xFFFFFFFF);
            graphics.text(font, font.substrByWidth(activityText(resident), textWidth).getString(), left + 26, y + 10,
                    "working".equals(resident.activity()) ? 0xFF7FD46A : 0xFFAAAAAA);
            y += RESIDENT_ROW_HEIGHT;
        }
        if (more) {
            graphics.text(font, Component.translatable("screen.villagemod.village_view.residents_more", list.size() - shown),
                    left + 7, y, 0xFFAAAAAA);
        }
    }

    // "Construindo: Casa Pequena", "Livre", "Dormindo"...
    private static Component activityText(VillageResidentsPayload.ResidentInfo resident) {
        if ("working".equals(resident.activity()) && "work".equals(resident.taskType())) {
            // Vaga num local de trabalho (H5.2): o rótulo é "profissão|planta" -> "Padeiro (Padaria)".
            String label = resident.taskLabel();
            int bar = label.indexOf('|');
            String profession = bar < 0 ? label : label.substring(0, bar);
            String blueprint = bar < 0 ? "" : label.substring(bar + 1);
            return Component.translatable("task.villagemod.work",
                    Component.translatable("profession.villagemod." + profession),
                    Component.translatable("blueprint." + blueprint.replace(':', '.')));
        }
        if ("working".equals(resident.activity())) {
            Component label = Component.translatable("blueprint." + resident.taskLabel().replace(':', '.'));
            return Component.translatable("task.villagemod." + resident.taskType(), label);
        }
        return Component.translatable("screen.villagemod.village_view.activity." + resident.activity());
    }

    // O ROSTO de um morador: o quadrado 8x8 que começa em (8, 8) da textura 64x64, desenhado com 16x16 pixels.
    static void extractFace(GuiGraphicsExtractor graphics, String kind, int variant, int x, int y) {
        Identifier skin = SettlerRenderer.textureFor(SettlerKind.fromId(kind), variant);
        graphics.blit(RenderPipelines.GUI_TEXTURED, skin, x, y, 8.0f, 8.0f, 16, 16, 8, 8, 64, 64);
    }

    // Uma linha da lista de materiais: ícone, nome e "tem/precisa" (verde se dá, vermelho se falta).
    static void extractMaterialRow(GuiGraphicsExtractor graphics, Font font, VillageTasksPayload.MaterialInfo material,
                                           int x, int y, int rowWidth) {
        ItemStack stack = stackOf(material.item());
        if (!stack.isEmpty()) {
            graphics.item(stack, x, y);
        }
        int color = material.enough() ? 0xFF7FD46A : 0xFFFF6060;
        // Quantidade à direita: "30/49" = a vila tem 30 de 49 que a obra ainda precisa.
        String amount = material.available() + "/" + material.remaining();
        int rightEdge = x + rowWidth;
        graphics.text(font, amount, rightEdge - font.width(amount), y + 4, color);
        // Nome do item, cortado se for comprido demais para caber antes da quantidade.
        Component name = stack.isEmpty() ? Component.literal(material.item()) : stack.getHoverName();
        int nameWidth = rightEdge - font.width(amount) - 4 - (x + 18);
        graphics.text(font, font.substrByWidth(name, nameWidth).getString(), x + 18, y + 4, 0xFFDDDDDD);
    }

    // Mostra a linha vermelha "Faltam: ..."? Obra travada por material, ou local de trabalho
    // pausado sem insumo (H5.4, ex.: padaria sem trigo).
    private static boolean showsMissing(VillageTasksPayload.TaskInfo task) {
        return !task.missing().isEmpty() && (task.blocked() || "no_input".equals(task.status()));
    }

    // Chave de tradução do que o trabalhador está fazendo.
    static String phaseKey(String status, VillageTasksPayload.BuildInfo build) {
        return switch (status) {
            case "fetching" -> "screen.villagemod.village_view.phase_fetching";
            case "waiting" -> "screen.villagemod.village_view.phase_waiting";
            case "building" -> "screen.villagemod.village_view.phase_building";
            case "clearing" -> "screen.villagemod.village_view.phase_clearing";
            // Locais de trabalho (H5.2).
            case "working" -> "screen.villagemod.village_view.phase_working";
            case "walking" -> "screen.villagemod.village_view.phase_walking";
            case "full" -> "screen.villagemod.village_view.phase_full";
            case "no_input" -> "screen.villagemod.village_view.phase_no_input";
            // Status ainda desconhecido (ninguém trabalhou nela desde que o mundo abriu): deduz pela fase.
            default -> build.clearing()
                    ? "screen.villagemod.village_view.phase_clearing"
                    : "screen.villagemod.village_view.phase_building";
        };
    }

    // "Faltam: 20x Tábuas de Carvalho" e, se faltar mais de um tipo de item, "(+N)".
    static Component missingText(Map<String, Integer> missing) {
        Map.Entry<String, Integer> first = missing.entrySet().iterator().next();
        ItemStack stack = stackOf(first.getKey());
        Component itemName = stack.isEmpty() ? Component.literal(first.getKey()) : stack.getHoverName();
        Component text = Component.translatable("screen.villagemod.village_view.missing", first.getValue(), itemName);
        return missing.size() > 1
                ? Component.translatable("screen.villagemod.village_view.missing_more", text, missing.size() - 1)
                : text;
    }

    // O ItemStack de um id ("minecraft:oak_log"); vazio se o item não existe (mod removido, por exemplo).
    static ItemStack stackOf(String id) {
        Identifier identifier = Identifier.tryParse(id);
        return identifier != null && BuiltInRegistries.ITEM.containsKey(identifier)
                ? new ItemStack(BuiltInRegistries.ITEM.getValue(identifier))
                : ItemStack.EMPTY;
    }
}
