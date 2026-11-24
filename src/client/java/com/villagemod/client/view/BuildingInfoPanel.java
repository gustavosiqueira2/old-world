package com.villagemod.client.view;

import com.villagemod.network.BuildingInfoPayload;
import com.villagemod.network.RequestBuildingInfoPayload;
import com.villagemod.network.VillageBuildingsPayload;
import com.villagemod.network.VillageTasksPayload;
import com.villagemod.world.BuildReasons;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.item.ItemStack;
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
    private static final int MAX_MATERIALS = 5;    // materiais mostrados (o resto vira "+N")
    private static final int BOTTOM_SPACE = 36;    // espaço de baixo da tela (botões e dicas)

    private static VillageBuildingsPayload.@Nullable Shape selected;
    @Nullable
    private static BuildingInfoPayload info;
    private static int ticks;

    public static void initialize() {
        ClientPlayNetworking.registerGlobalReceiver(BuildingInfoPayload.TYPE, (payload, context) -> {
            VillageBuildingsPayload.Shape current = selected;
            // Só aceita a resposta da construção que ainda está selecionada.
            if (current != null && current.blueprintId().equals(payload.blueprintId()) && current.x() == payload.x()
                    && current.y() == payload.y() && current.z() == payload.z()) {
                info = payload;
            }
        });
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            IsometricViewScreen view = IsometricViewScreen.active();
            VillageBuildingsPayload.Shape current = selected;
            if (view != null && current != null && ++ticks % 20 == 0) {
                request(view.villageId(), current);
            }
        });
    }

    // Seleciona (ou tira a seleção, com null). Pede as informações na hora.
    static void select(VillageBuildingsPayload.@Nullable Shape shape) {
        selected = shape;
        info = null;
        ticks = 0;
        IsometricViewScreen view = IsometricViewScreen.active();
        if (shape != null && view != null) {
            request(view.villageId(), shape);
        }
    }

    // As informações recebidas (ou null). Público para os testes.
    @Nullable
    public static BuildingInfoPayload info() {
        return info;
    }

    private static void request(int villageId, VillageBuildingsPayload.Shape shape) {
        ClientPlayNetworking.send(new RequestBuildingInfoPayload(villageId, shape.blueprintId(), shape.x(), shape.y(), shape.z()));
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

    private record WorkerRow(VillageTasksPayload.WorkerInfo worker) implements Row {
        @Override
        public int height() {
            return FACE_ROW;
        }

        @Override
        public void draw(GuiGraphicsExtractor graphics, Font font, int x, int y, int width) {
            if (worker.present()) {
                VillagePanels.extractFace(graphics, worker.kind(), worker.variant(), x, y);
            }
            graphics.text(font, font.substrByWidth(Component.literal(worker.name()), width - 20).getString(),
                    x + 20, y + 4, 0xFFFFFFFF);
        }
    }

    private record MaterialRow(VillageTasksPayload.MaterialInfo material) implements Row {
        @Override
        public int height() {
            return VillagePanels.MATERIAL_ROW_HEIGHT;
        }

        @Override
        public void draw(GuiGraphicsExtractor graphics, Font font, int x, int y, int width) {
            VillagePanels.extractMaterialRow(graphics, font, material, x, y, width);
        }
    }

    private record SpaceRow(int height) implements Row {
        @Override
        public void draw(GuiGraphicsExtractor graphics, Font font, int x, int y, int width) {
        }
    }

    // Desenha o painel (só na visão, com alguma construção selecionada).
    public static void extract(GuiGraphicsExtractor graphics, Font font, int screenWidth, int screenHeight) {
        VillageBuildingsPayload.Shape current = selected;
        if (current == null) {
            return;
        }
        BuildingInfoPayload data = info;
        Component title = Component.translatable("blueprint." + current.blueprintId().replace(':', '.'));
        List<Row> rows = data == null
                ? List.of(new TextRow(Component.translatable("screen.villagemod.village_view.loading"), 0xFFAAAAAA))
                : rows(data);

        int contentHeight = rows.stream().mapToInt(Row::height).sum();
        int panelHeight = 20 + contentHeight + 4;
        int left = screenWidth - WIDTH - VillagePanels.PANEL_MARGIN;
        int top = Math.max(VillagePanels.PANEL_MARGIN, screenHeight - BOTTOM_SPACE - panelHeight);
        VillagePanels.extractFrame(graphics, font, left, top, WIDTH, panelHeight, title, false, false, null);

        int y = top + 18;
        int maxY = screenHeight - BOTTOM_SPACE - 4;
        for (Row row : rows) {
            if (y + row.height() > maxY) {
                break; // tela pequena: corta o que não cabe
            }
            row.draw(graphics, font, left + 7, y, WIDTH - 14);
            y += row.height();
        }
    }

    // Monta as linhas a partir das informações.
    private static List<Row> rows(BuildingInfoPayload data) {
        List<Row> rows = new ArrayList<>();
        // Tipo e nível: "Casa · Nível 1".
        Component category = data.category().isEmpty()
                ? Component.empty()
                : Component.translatable("building_category.villagemod." + data.category());
        rows.add(new TextRow(Component.translatable("screen.villagemod.building.kind", category, data.level()), 0xFFAAAAAA));

        if (data.site()) {
            siteRows(data, rows);
        } else {
            buildingRows(data, rows);
        }

        // Próximo nível.
        if (!data.upgradeTo().isEmpty()) {
            rows.add(new TextRow(Component.translatable("screen.villagemod.building.upgrade",
                    Component.translatable("blueprint." + data.upgradeTo().replace(':', '.'))), 0xFFAAAAAA));
        }
        return rows;
    }

    private static void siteRows(BuildingInfoPayload data, List<Row> rows) {
        // Estado: em obra, ou na fila esperando material.
        boolean queued = "queued".equals(data.status());
        rows.add(new TextRow(Component.translatable(queued
                ? "screen.villagemod.village_view.task_queued"
                : "screen.villagemod.building.state_site"), queued ? 0xFFFF8080 : 0xFFE0A040));
        Component reason = BuildReasons.text(data.reason());
        if (reason != null) {
            rows.add(new TextRow(Component.translatable("reason.villagemod.label", reason), 0xFF80C8FF));
        }
        priorityRow(data, rows);

        // Progresso da fase atual (a mesma conta do painel de tarefas).
        VillageTasksPayload.BuildInfo build = new VillageTasksPayload.BuildInfo(data.blueprintId(), data.progress(),
                data.clearSteps(), data.buildSteps(), "");
        rows.add(new BarRow(build.percent(), build.clearing() ? 0xFFD9902B : 0xFF5FBF4A,
                Component.translatable(build.clearing()
                        ? "screen.villagemod.building.phase_clearing"
                        : "screen.villagemod.building.phase_building")));
        missingRow(data, rows);

        // Construtor.
        rows.add(new SpaceRow(2));
        if (data.workers().isEmpty()) {
            rows.add(new TextRow(Component.translatable("screen.villagemod.building.no_builder"), 0xFFAAAAAA));
        } else {
            VillageTasksPayload.WorkerInfo worker = data.workers().getFirst();
            rows.add(new TextRow(Component.translatable("screen.villagemod.building.builder",
                    Component.translatable(VillagePanels.phaseKey(data.status(), build))), 0xFFAAAAAA));
            rows.add(new WorkerRow(worker));
        }

        // Materiais que ainda faltam colocar (tem/precisa).
        if (!data.materials().isEmpty()) {
            rows.add(new TextRow(Component.translatable("screen.villagemod.building.materials"), 0xFFFFE080));
            int shown = Math.min(MAX_MATERIALS, data.materials().size());
            for (int i = 0; i < shown; i++) {
                rows.add(new MaterialRow(data.materials().get(i)));
            }
            if (data.materials().size() > shown) {
                rows.add(new TextRow(Component.translatable("screen.villagemod.village_view.materials_more",
                        data.materials().size() - shown), 0xFFAAAAAA));
            }
        }
    }

    private static void buildingRows(BuildingInfoPayload data, List<Row> rows) {
        rows.add(new TextRow(Component.translatable("screen.villagemod.building.state_done"), 0xFF7FD46A));

        // Local de trabalho: profissão, prioridade, receita, progresso do próximo ciclo e trabalhadores.
        if (data.slots() > 0) {
            rows.add(new TextRow(Component.translatable("screen.villagemod.building.profession",
                    Component.translatable("profession.villagemod." + data.profession())), 0xFFDDDDDD));
            priorityRow(data, rows);
            if (!data.outputs().isEmpty()) {
                Component recipe = data.inputs().isEmpty()
                        ? Component.translatable("screen.villagemod.building.recipe_free", itemsText(data.outputs()))
                        : Component.translatable("screen.villagemod.building.recipe",
                                itemsText(data.inputs()), itemsText(data.outputs()));
                rows.add(new TextRow(recipe, 0xFFDDDDDD));
                String hours = String.format(Locale.ROOT, "%.2f", data.cycleTicks() / 1000.0)
                        .replaceAll("0+$", "").replaceAll("\\.$", "");
                rows.add(new TextRow(Component.translatable("screen.villagemod.building.cycle", hours), 0xFFAAAAAA));
                int percent = data.cycleTicks() <= 0 ? 0 : data.progress() * 100 / data.cycleTicks();
                rows.add(new BarRow(percent, "no_input".equals(data.status()) || "full".equals(data.status())
                        ? 0xFFD04040 : 0xFF5FBF4A, data.status().isEmpty()
                        ? Component.translatable("screen.villagemod.building.next_cycle")
                        : Component.translatable("screen.villagemod.building.status",
                                Component.translatable(VillagePanels.phaseKey(data.status(),
                                        new VillageTasksPayload.BuildInfo("", 0, 0, 0, ""))))));
                missingRow(data, rows);
            }
            rows.add(new SpaceRow(2));
            rows.add(new TextRow(Component.translatable("screen.villagemod.building.workers",
                    data.workers().size(), data.slots()), 0xFFFFE080));
            if (data.workers().isEmpty()) {
                rows.add(new TextRow(Component.translatable("screen.villagemod.building.no_workers"), 0xFFAAAAAA));
            }
            for (VillageTasksPayload.WorkerInfo worker : data.workers()) {
                rows.add(new WorkerRow(worker));
            }
        }

        // Camas e quem dorme nelas.
        if (data.beds() > 0) {
            rows.add(new SpaceRow(2));
            rows.add(new TextRow(Component.translatable("screen.villagemod.building.beds",
                    data.bedOwners().size(), data.beds()), 0xFFFFE080));
            for (String owner : data.bedOwners()) {
                rows.add(new TextRow(Component.literal("• " + owner), 0xFFDDDDDD));
            }
        }
    }

    private static void priorityRow(BuildingInfoPayload data, List<Row> rows) {
        if (data.priority() > 0) {
            rows.add(new TextRow(Component.translatable("screen.villagemod.building.priority", data.priority()), 0xFFAAAAAA));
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
            Component name = stack.isEmpty() ? Component.literal(entry.getKey()) : stack.getHoverName();
            if (!first) {
                text.append(", ");
            }
            text.append(entry.getValue() + "x ").append(name);
            first = false;
        }
        return text;
    }
}
