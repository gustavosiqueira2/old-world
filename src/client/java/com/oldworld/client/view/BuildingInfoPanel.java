package com.oldworld.client.view;

import com.oldworld.core.construction.ConstructionSite;

import com.oldworld.network.BuildingInfoPayload;
import com.oldworld.network.BuildingReachPayload;
import com.oldworld.network.CancelConstructionPayload;
import com.oldworld.network.DeleteRoadPayload;
import com.oldworld.network.RequestBuildingInfoPayload;
import com.oldworld.network.RestyleBuildingPayload;
import com.oldworld.network.VillageBuildingsPayload;
import com.oldworld.network.VillageTasksPayload;
import com.oldworld.world.BuildReasons;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

// PAINEL DE INFORMAÇÕES da construção clicada na visão isométrica (canto inferior direito).
// Mostra tudo o que o servidor mandou (BuildingInfoPayload): nome, tipo, estado, motivo, progresso
// (da obra ou do próximo item), quem trabalha, receita, camas e quem dorme nelas, próximo nível,
// materiais da obra. Pede de novo a cada segundo enquanto a construção está selecionada.
public final class BuildingInfoPanel {
    private BuildingInfoPanel() {
    }

    private static final int WIDTH = 200;
    private static final int LINE = 10;            // altura de uma linha de texto
    private static final int FACE_ROW = 18;        // linha com o rosto de um trabalhador (16x16)
    private static final int BOTTOM_SPACE = 50;    // espaço de baixo da tela (barra de construção e, acima dela, as dicas)

    private static VillageBuildingsPayload.@Nullable Shape selected;
    @Nullable
    private static BuildingInfoPayload info;
    // O ALCANCE pelas ruas da construção selecionada (o mercado), ou null. O GhostRenderer desenha a linha.
    @Nullable
    private static BuildingReachPayload reach;
    private static int ticks;

    public static void initialize() {
        ClientPlayNetworking.registerGlobalReceiver(BuildingInfoPayload.TYPE, (payload, context) -> {
            VillageBuildingsPayload.Shape current = selected;
            // Só aceita a resposta da construção que ainda está selecionada (pelo NÚMERO dela: a planta pode
            // ter mudado no meio do caminho, com o pincel, e continua sendo a mesma casa).
            if (current != null && current.buildingId() == payload.buildingId() && current.site() == payload.site()) {
                info = payload;
            }
        });
        ClientPlayNetworking.registerGlobalReceiver(BuildingReachPayload.TYPE, (payload, context) -> {
            VillageBuildingsPayload.Shape current = selected;
            if (current != null && !current.road() && current.buildingId() == payload.buildingId()
                    && current.site() == payload.site()) {
                reach = payload;
            }
        });
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            IsometricViewScreen view = IsometricViewScreen.active();
            VillageBuildingsPayload.Shape current = selected;
            if (view != null && current != null && !current.road() && ++ticks % 20 == 0) {
                request(view.villageId(), current);
            }
        });
    }

    // Seleciona (ou tira a seleção, com null). Pede as informações na hora.
    static void select(VillageBuildingsPayload.@Nullable Shape shape) {
        selected = shape;
        info = null;
        reach = null;
        ticks = 0;
        IsometricViewScreen view = IsometricViewScreen.active();
        if (shape != null && view != null && !shape.road()) { // trecho de rua: o painel não precisa do servidor
            request(view.villageId(), shape);
        }
    }

    // A MESMA construção chegou com formato novo (o pincel trocou a planta): troca só o formato, SEM apagar
    // as informações (o painel não pisca nem volta a "Carregando...").
    static void updateShape(VillageBuildingsPayload.Shape shape) {
        selected = shape;
    }

    // O alcance pelas ruas da construção selecionada (ou null). Público para os testes.
    @Nullable
    public static BuildingReachPayload reach() {
        return selected == null ? null : reach;
    }

    // As informações recebidas (ou null). Público para os testes.
    @Nullable
    public static BuildingInfoPayload info() {
        return info;
    }

    private static void request(int villageId, VillageBuildingsPayload.Shape shape) {
        ClientPlayNetworking.send(new RequestBuildingInfoPayload(villageId, shape.buildingId(), shape.site()));
    }

    // ---- Desenho ----

    // Cada linha do painel: a altura e como desenhar (em x, y). Montamos a lista primeiro para saber
    // a altura do painel, e depois desenhamos de cima para baixo.
    private interface Row {
        int height();

        void draw(GuiGraphicsExtractor graphics, Font font, int x, int y, int width);
    }

    private record TextRow(Component text, int color) implements Row {
        @Override
        public int height() {
            return LINE;
        }

        @Override
        public void draw(GuiGraphicsExtractor graphics, Font font, int x, int y, int width) {
            graphics.text(font, font.substrByWidth(text, width).getString(), x, y, color);
        }
    }

    // Barra de progresso com o texto à direita.
    private record BarRow(int percent, int color, Component label) implements Row {
        @Override
        public int height() {
            return LINE + 2;
        }

        @Override
        public void draw(GuiGraphicsExtractor graphics, Font font, int x, int y, int width) {
            String percentText = percent + "%";
            int barWidth = width - font.width(percentText) - 4;
            graphics.text(font, font.substrByWidth(label, width).getString(), x, y, 0xFFDDDDDD);
            int barTop = y + LINE;
            graphics.fill(x, barTop, x + barWidth, barTop + 4, 0xFF3A3A3A);
            graphics.fill(x, barTop, x + barWidth * Math.clamp(percent, 0, 100) / 100, barTop + 4, color);
            graphics.text(font, percentText, x + barWidth + 4, barTop - 2, 0xFFFFFFFF);
        }
    }

    // Uma linha com o ícone de WORKFORCE e um texto ("Workforce: 1/2").
    private record WorkforceRow(Component text, int color) implements Row {
        @Override
        public int height() {
            return FACE_ROW;
        }

        @Override
        public void draw(GuiGraphicsExtractor graphics, Font font, int x, int y, int width) {
            VillagePanels.extractWorkforceIcon(graphics, x, y);
            graphics.text(font, font.substrByWidth(text, width - 20).getString(), x + 20, y + 4, color);
        }
    }

    private record SpaceRow(int height) implements Row {
        @Override
        public void draw(GuiGraphicsExtractor graphics, Font font, int x, int y, int width) {
        }
    }

    // H6.4: botão "Cancelar obra" (só em obra pedida pelo jogador que ainda não começou).
    // Ao desenhar, guarda onde ficou, para o clique.
    private record CancelRow() implements Row {
        @Override
        public int height() {
            return CANCEL_HEIGHT + 4;
        }

        @Override
        public void draw(GuiGraphicsExtractor graphics, Font font, int x, int y, int width) {
            Component text = Component.translatable("screen.oldworld.building.cancel");
            int buttonWidth = font.width(text) + 12;
            int top = y + 3;
            graphics.fill(x, top, x + buttonWidth, top + CANCEL_HEIGHT - 1, 0xFF5A2020);
            graphics.outline(x, top, buttonWidth, CANCEL_HEIGHT - 1, 0xFFC05050);
            graphics.text(font, text, x + 6, top + 3, 0xFFFFD0D0);
            cancelArea = new int[]{x, top, buttonWidth, CANCEL_HEIGHT - 1};
        }
    }

    // RUA: botão "Apagar rua" (painel de um trecho de rua selecionado). Guarda onde ficou, para o clique.
    private record DeleteRoadRow() implements Row {
        @Override
        public int height() {
            return CANCEL_HEIGHT + 4;
        }

        @Override
        public void draw(GuiGraphicsExtractor graphics, Font font, int x, int y, int width) {
            Component text = Component.translatable("screen.oldworld.road.delete");
            int buttonWidth = font.width(text) + 12;
            int top = y + 3;
            graphics.fill(x, top, x + buttonWidth, top + CANCEL_HEIGHT - 1, 0xFF5A2020);
            graphics.outline(x, top, buttonWidth, CANCEL_HEIGHT - 1, 0xFFC05050);
            graphics.text(font, text, x + 6, top + 3, 0xFFFFD0D0);
            deleteRoadArea = new int[]{x, top, buttonWidth, CANCEL_HEIGHT - 1};
        }
    }

    // Onde o botão "Apagar rua" foi desenhado no último quadro, ou null. Para o clique e os testes.
    private static int @Nullable [] deleteRoadArea;

    public static int @Nullable [] deleteRoadButton() {
        return deleteRoadArea;
    }

    // Clique em "Apagar rua": pede ao servidor para apagar o trecho (pelo retângulo dele) e tira a seleção.
    // Público para os testes.
    public static void deleteRoad(int villageId, VillageBuildingsPayload.Shape road) {
        ClientPlayNetworking.send(new DeleteRoadPayload(villageId, road.x(), road.z(),
                road.x() + road.sizeX(), road.z() + road.sizeZ()));
        BuildingHighlight.deselect();
        BuildingHighlight.refresh(villageId); // o contorno some e os trechos vizinhos chegam já juntados
    }

    // FAZENDA: o botão com o ícone do campo (trigo) e "3/20" (campos que tem / máximo); clicar planta mais um,
    // ligado a ela.
    // Cheio (20/20): o botão aparece apagado e não faz nada.
    private record FieldsRow(BuildingInfoPayload.FieldsInfo fields) implements Row {
        @Override
        public int height() {
            return CANCEL_HEIGHT + 4;
        }

        @Override
        public void draw(GuiGraphicsExtractor graphics, Font font, int x, int y, int width) {
            boolean full = fields.count() >= fields.max();
            // Só o botão: ícone pequeno + "3/20" (quantos campos a fazenda tem / o máximo).
            Component text = Component.literal(fields.count() + "/" + fields.max());
            int left = x;
            int buttonWidth = 4 + 12 + 3 + font.width(text) + 6;
            int top = y + 2;
            graphics.fill(left, top, left + buttonWidth, top + CANCEL_HEIGHT, full ? 0xFF303030 : 0xFF2E4A22);
            graphics.outline(left, top, buttonWidth, CANCEL_HEIGHT, full ? 0xFF606060 : 0xFF7FC060);
            VillagePanels.extractSmallItem(graphics, VillagePanels.stackOf(fields.icon()), left + 4, top + 1, 12);
            graphics.text(font, text, left + 4 + 12 + 3, top + 3, full ? 0xFF808080 : 0xFFE0FFD0);
            fieldsArea = full ? null : new int[]{left, top, buttonWidth, CANCEL_HEIGHT};
        }
    }

    // Onde o botão "Plantar campo" foi desenhado no último quadro, ou null. Para o clique e os testes.
    private static int @Nullable [] fieldsArea;

    public static int @Nullable [] addFieldButton() {
        return fieldsArea;
    }

    // Clique no botão do campo: começa a posicionar o campo LIGADO a este prédio (o canto dele vai junto).
    public static void addField(BuildingInfoPayload data) {
        BuildingInfoPayload.FieldsInfo fields = data.fields();
        if (!fields.present() || fields.count() >= fields.max()) {
            return;
        }
        PlacementMode.startLinked(data.villageId(), fields.blueprintId(), fields.sizeX(), fields.sizeZ(),
                data.x() + "," + data.y() + "," + data.z());
    }

    // PINCEL (canto superior direito do painel, casa pronta com variações): troca para o próximo modelo.
    private static final int BRUSH_SIZE = 10;
    // Onde o pincel foi desenhado no último quadro {x, y, largura, altura}, ou null. Para o clique e os testes.
    private static int @Nullable [] brushArea;

    public static int @Nullable [] restyleButton() {
        return brushArea;
    }

    // Clique no pincel: pede ao servidor a troca. A seleção continua a mesma (é a mesma casa, com o mesmo
    // número); só a planta dela muda. Público para os testes.
    public static void restyle(BuildingInfoPayload data) {
        if (data.nextStyle().isEmpty()) {
            return;
        }
        ClientPlayNetworking.send(new RestyleBuildingPayload(data.villageId(), data.buildingId()));
        BuildingHighlight.refresh(data.villageId()); // o contorno pega o formato novo logo
    }

    private static boolean inside(int @Nullable [] area, double mouseX, double mouseY) {
        return area != null && mouseX >= area[0] && mouseX < area[0] + area[2]
                && mouseY >= area[1] && mouseY < area[1] + area[3];
    }

    private static final int CANCEL_HEIGHT = 14;
    // Onde o botão de cancelar foi desenhado no último quadro {x, y, largura, altura}, ou null se não apareceu.
    private static int @Nullable [] cancelArea;

    // Onde está o botão "Cancelar obra" {x, y, largura, altura} em pixels da GUI, ou null. Para os testes.
    public static int @Nullable [] cancelButton() {
        return cancelArea;
    }

    // Clique na visão: o botão "Cancelar obra". Devolve true se o clique foi nele.
    public static boolean mouseClicked(double mouseX, double mouseY) {
        VillageBuildingsPayload.Shape shape = selected;
        IsometricViewScreen view = IsometricViewScreen.active();
        if (shape != null && shape.road() && view != null && inside(deleteRoadArea, mouseX, mouseY)) {
            deleteRoad(view.villageId(), shape);
            return true;
        }
        BuildingInfoPayload current = info;
        if (current != null && inside(brushArea, mouseX, mouseY)) {
            restyle(current);
            return true;
        }
        int[] fieldsButton = fieldsArea;
        if (fieldsButton != null && current != null && mouseX >= fieldsButton[0] && mouseX < fieldsButton[0] + fieldsButton[2]
                && mouseY >= fieldsButton[1] && mouseY < fieldsButton[1] + fieldsButton[3]) {
            addField(current);
            return true;
        }
        int[] area = cancelArea;
        BuildingInfoPayload data = info;
        if (area == null || data == null || mouseX < area[0] || mouseX >= area[0] + area[2]
                || mouseY < area[1] || mouseY >= area[1] + area[3]) {
            return false;
        }
        cancel(data);
        return true;
    }

    // Pede ao servidor para cancelar a obra (ele confere de novo) e tira a seleção. Público para os testes.
    public static void cancel(BuildingInfoPayload data) {
        ClientPlayNetworking.send(new CancelConstructionPayload(data.villageId(), data.blueprintId(),
                data.x(), data.y(), data.z()));
        BuildingHighlight.deselect();
        BuildingHighlight.refresh(data.villageId()); // o fantasma e o contorno da obra somem logo
    }

    // A obra pode ser cancelada? Pedida pelo jogador e ainda na fila (sem começar). Público para os testes.
    public static boolean canCancel(BuildingInfoPayload data) {
        return data.site() && "player".equals(data.reason()) && "queued".equals(data.status());
    }

    // Desenha o painel (só na visão, com alguma construção selecionada).
    public static void extract(GuiGraphicsExtractor graphics, Font font, int screenWidth, int screenHeight) {
        VillageBuildingsPayload.Shape current = selected;
        if (current == null) {
            return;
        }
        BuildingInfoPayload data = current.road() ? null : info;
        Component title = current.road()
                ? Component.translatable("screen.oldworld.preview.road")
                : Component.translatable("blueprint." + current.blueprintId().replace(':', '.'));
        List<Row> rows = current.road()
                ? roadRows(current)
                : data == null
                ? List.of(new TextRow(Component.translatable("screen.oldworld.village_view.loading"), 0xFFAAAAAA))
                : rows(data);

        int contentHeight = rows.stream().mapToInt(Row::height).sum();
        int panelHeight = 20 + contentHeight + 4;
        int left = screenWidth - WIDTH - VillagePanels.PANEL_MARGIN;
        int top = Math.max(VillagePanels.PANEL_MARGIN, screenHeight - BOTTOM_SPACE - panelHeight);
        // Tela pequena: as linhas que não cabem são cortadas, e o fundo também não pode passar do espaço
        // (antes ele descia por cima da barra de botões embaixo).
        panelHeight = Math.min(panelHeight, screenHeight - BOTTOM_SPACE - top);
        VillagePanels.extractFrame(graphics, font, left, top, WIDTH, panelHeight, title, false, false, null);
        brushArea = null;
        if (data != null && !data.nextStyle().isEmpty()) {
            extractBrush(graphics, left + WIDTH - BRUSH_SIZE - 4, top + 4);
        }

        int y = top + 18;
        int maxY = screenHeight - BOTTOM_SPACE - 4;
        cancelArea = null; // o CancelRow guarda a posição de novo se for desenhado
        fieldsArea = null; // idem para o botão de plantar campo
        deleteRoadArea = null; // idem para o botão de apagar rua
        for (Row row : rows) {
            if (y + row.height() > maxY) {
                break; // tela pequena: corta o que não cabe
            }
            row.draw(graphics, font, left + 7, y, WIDTH - 14);
            y += row.height();
        }
    }

    // O botãozinho do pincel: fundo, borda e o ícone do pincel (o item do jogo) pequeno.
    private static void extractBrush(GuiGraphicsExtractor graphics, int x, int y) {
        graphics.fill(x, y, x + BRUSH_SIZE, y + BRUSH_SIZE, 0xFF3A3A3A);
        graphics.outline(x, y, BRUSH_SIZE, BRUSH_SIZE, 0xFF8B8B8B);
        VillagePanels.extractSmallItem(graphics, new ItemStack(Items.BRUSH), x + 1, y + 1, BRUSH_SIZE - 2);
        brushArea = new int[]{x, y, BRUSH_SIZE, BRUSH_SIZE};
    }

    // Trecho de rua: o tamanho no chão e o botão de apagar.
    private static List<Row> roadRows(VillageBuildingsPayload.Shape road) {
        return List.of(
                new TextRow(Component.translatable("screen.oldworld.road.size", road.sizeX(), road.sizeZ()), 0xFFAAAAAA),
                new DeleteRoadRow());
    }

    // Monta as linhas a partir das informações.
    private static List<Row> rows(BuildingInfoPayload data) {
        List<Row> rows = new ArrayList<>();
        // Tipo e nível: "Casa · Nível 1".
        Component category = data.category().isEmpty()
                ? Component.empty()
                : Component.translatable("building_category.oldworld." + data.category());
        rows.add(new TextRow(Component.translatable("screen.oldworld.building.kind", category, data.level()), 0xFFAAAAAA));

        if (data.site()) {
            siteRows(data, rows);
        } else {
            buildingRows(data, rows);
        }

        // Próximo nível.
        if (!data.upgradeTo().isEmpty()) {
            rows.add(new TextRow(Component.translatable("screen.oldworld.building.upgrade",
                    Component.translatable("blueprint." + data.upgradeTo().replace(':', '.'))), 0xFFAAAAAA));
        }
        return rows;
    }

    private static void siteRows(BuildingInfoPayload data, List<Row> rows) {
        // Estado: em obra, ou na fila esperando material.
        boolean queued = "queued".equals(data.status());
        rows.add(new TextRow(Component.translatable(queued
                ? "screen.oldworld.village_view.task_queued"
                : "screen.oldworld.building.state_site"), queued ? 0xFFFF8080 : 0xFFE0A040));
        Component reason = BuildReasons.text(data.reason());
        if (reason != null) {
            rows.add(new TextRow(Component.translatable("reason.oldworld.label", reason), 0xFF80C8FF));
        }
        // H6.4: obra pedida pelo jogador que ainda não começou pode ser cancelada (o botão vem logo aqui,
        // perto do topo, para não ser cortado em tela pequena).
        if (canCancel(data)) {
            rows.add(new CancelRow());
        }
        if (data.fields().present()) {
            rows.add(new FieldsRow(data.fields()));
        }
        priorityRow(data, rows);

        // Progresso da fase atual (a mesma conta do painel de tarefas).
        VillageTasksPayload.BuildInfo build = new VillageTasksPayload.BuildInfo(data.blueprintId(), data.progress(),
                data.clearSteps(), data.buildSteps(), "");
        rows.add(new BarRow(build.percent(), build.clearing() ? 0xFFD9902B : 0xFF5FBF4A,
                Component.translatable(build.clearing()
                        ? "screen.oldworld.building.phase_clearing"
                        : "screen.oldworld.building.phase_building")));
        missingRow(data, rows);

        // Workforce na obra (1 por obra, por enquanto).
        rows.add(new SpaceRow(2));
        if (data.workers() <= 0) {
            rows.add(new TextRow(Component.translatable("screen.oldworld.building.no_builder"), 0xFFAAAAAA));
        } else {
            rows.add(new WorkforceRow(Component.translatable("screen.oldworld.building.builder", data.workers(),
                    Component.translatable(VillagePanels.phaseKey(data.status(), build))), 0xFFDDDDDD));
        }
        workforceGivenRow(data, rows);

    }

    private static void buildingRows(BuildingInfoPayload data, List<Row> rows) {
        rows.add(new TextRow(Component.translatable("screen.oldworld.building.state_done"), 0xFF7FD46A));
        if (data.fields().present()) {
            rows.add(new FieldsRow(data.fields())); // a fazenda: campos e o botão de plantar mais um
        }

        // Local de trabalho: profissão, prioridade, receita, progresso do próximo ciclo e trabalhadores.
        if (data.slots() > 0) {
            rows.add(new TextRow(Component.translatable("screen.oldworld.building.profession",
                    Component.translatable("profession.oldworld." + data.profession())), 0xFFDDDDDD));
            priorityRow(data, rows);
            if (!data.outputs().isEmpty()) {
                Component recipe = data.inputs().isEmpty()
                        ? Component.translatable("screen.oldworld.building.recipe_free", itemsText(data.outputs()))
                        : Component.translatable("screen.oldworld.building.recipe",
                                itemsText(data.inputs()), itemsText(data.outputs()));
                rows.add(new TextRow(recipe, 0xFFDDDDDD));
                String hours = String.format(Locale.ROOT, "%.2f", data.cycleTicks() / 1000.0)
                        .replaceAll("0+$", "").replaceAll("\\.$", "");
                rows.add(new TextRow(Component.translatable("screen.oldworld.building.cycle", hours), 0xFFAAAAAA));
                int percent = data.cycleTicks() <= 0 ? 0 : data.progress() * 100 / data.cycleTicks();
                rows.add(new BarRow(percent, "no_input".equals(data.status()) || "full".equals(data.status())
                        || "stock_full".equals(data.status())
                        ? 0xFFD04040 : 0xFF5FBF4A, data.status().isEmpty()
                        ? Component.translatable("screen.oldworld.building.next_cycle")
                        : Component.translatable("screen.oldworld.building.status",
                                Component.translatable(VillagePanels.phaseKey(data.status(),
                                        new VillageTasksPayload.BuildInfo("", 0, 0, 0, ""))))));
                missingRow(data, rows);
            }
            rows.add(new SpaceRow(2));
            rows.add(new WorkforceRow(Component.translatable("screen.oldworld.building.workers",
                    data.workers(), data.slots()), 0xFFFFE080));
            if (data.workers() <= 0) {
                rows.add(new TextRow(Component.translatable("screen.oldworld.building.no_workers"), 0xFFAAAAAA));
            }
        }

        // Casa: quanto workforce ela dá para a vila.
        workforceGivenRow(data, rows);
    }

    // "Dá +2 de workforce à vila" (casas; na obra, "vai dar").
    private static void workforceGivenRow(BuildingInfoPayload data, List<Row> rows) {
        if (data.workforce() > 0) {
            rows.add(new SpaceRow(2));
            rows.add(new TextRow(Component.translatable(data.site()
                    ? "screen.oldworld.building.workforce_planned"
                    : "screen.oldworld.building.workforce_given", data.workforce()), 0xFFFFE080));
        }
    }

    private static void priorityRow(BuildingInfoPayload data, List<Row> rows) {
        if (data.priority() > 0) {
            rows.add(new TextRow(Component.translatable("screen.oldworld.building.priority", data.priority()), 0xFFAAAAAA));
        }
    }

    private static void missingRow(BuildingInfoPayload data, List<Row> rows) {
        if (!data.missing().isEmpty()) {
            rows.add(new TextRow(VillagePanels.missingText(data.missing()), 0xFFFF6060));
        }
    }

    // "3x Trigo, 1x Pão"
    private static Component itemsText(Map<String, Integer> items) {
        MutableComponent text = Component.empty();
        boolean first = true;
        for (Map.Entry<String, Integer> entry : items.entrySet()) {
            ItemStack stack = VillagePanels.stackOf(entry.getKey());
            Component name = ConstructionSite.MISSING_MATERIAL.equals(entry.getKey())
                    ? Component.translatable("resource.oldworld.material") // a mina: material de construção
                    : stack.isEmpty() ? Component.literal(entry.getKey()) : stack.getHoverName();
            if (!first) {
                text.append(", ");
            }
            text.append(entry.getValue() + "x ").append(name);
            first = false;
        }
        return text;
    }
}
