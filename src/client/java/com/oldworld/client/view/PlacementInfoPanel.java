package com.oldworld.client.view;

import com.oldworld.network.BlueprintPreviewPayload;
import com.oldworld.network.RequestBlueprintPreviewPayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

// INFORMAÇÕES do que o jogador está colocando (planta ou rua), ANCORADO no canto inferior direito, no lugar do
// painel de informações da construção. A barra de construção só tem ícones, então é aqui que aparecem:
//  - planta: o nome, o tipo, o custo em material (vermelho se a vila não tem) e as camas / vagas de trabalho;
//  - rua: o nome e um texto explicando como fazer.
// Os dados da planta vêm do servidor (RequestBlueprintPreviewPayload -> BlueprintPreviewPayload), uma vez por planta.
public final class PlacementInfoPanel {
    private PlacementInfoPanel() {
    }

    private static final int WIDTH = 160;
    private static final int LINE = 11;

    // Informações que já chegaram (por planta) e as já pedidas.
    private static final Map<String, BlueprintPreviewPayload> infos = new HashMap<>();
    private static final Set<String> requested = new HashSet<>();

    // Onde o painel foi desenhado no último quadro (para o clique não ir para o mundo), ou null.
    private static int @Nullable [] area;

    public static void initialize() {
        ClientPlayNetworking.registerGlobalReceiver(BlueprintPreviewPayload.TYPE, (payload, context) ->
                infos.put(payload.blueprintId(), payload));
        ClientPlayConnectionEvents.DISCONNECT.register((listener, client) -> {
            infos.clear();
            requested.clear();
        });
    }

    // As informações recebidas de uma planta (null se ainda não chegaram). Para os testes.
    @Nullable
    public static BlueprintPreviewPayload info(String blueprintId) {
        return infos.get(blueprintId);
    }

    // Aparece agora? (posicionando uma planta ou no modo rua)
    public static boolean visible() {
        return PlacementMode.active() || RoadMode.active();
    }

    // O retângulo desenhado no último quadro {x, y, largura, altura}, ou null. Para os testes.
    public static int @Nullable [] area() {
        return visible() ? area : null;
    }

    public static boolean isMouseOver(double x, double y) {
        int[] current = area();
        return current != null && x >= current[0] && x < current[0] + current[2]
                && y >= current[1] && y < current[1] + current[3];
    }

    public static void extract(GuiGraphicsExtractor graphics, Font font, int screenWidth, int screenHeight, int villageId) {
        area = null;
        Component title;
        List<Line> lines = new ArrayList<>();
        Component cost = null;
        boolean missing = false;
        String blueprintId = PlacementMode.blueprintId();
        if (blueprintId != null) {
            title = Component.translatable("blueprint." + blueprintId.replace(':', '.'));
            BlueprintPreviewPayload data = infos.get(blueprintId);
            if (data == null && requested.add(blueprintId)) {
                ClientPlayNetworking.send(new RequestBlueprintPreviewPayload(blueprintId));
            }
            if (data == null) {
                lines.add(new Line(Component.translatable("screen.oldworld.village_view.loading"), 0xFFAAAAAA));
            } else {
                lines.add(new Line(Component.translatable("building_category.oldworld." + data.category()), 0xFFAAAAAA));
                if (data.workforce() > 0) {
                    lines.add(new Line(Component.translatable("screen.oldworld.preview.workforce", data.workforce()),
                            0xFFDDDDDD));
                }
                if (data.workers() > 0) {
                    lines.add(new Line(Component.translatable("screen.oldworld.preview.workers", data.workers(),
                            Component.translatable("profession.oldworld." + data.profession())), 0xFFDDDDDD));
                }
                int have = VillagePanels.villageMaterial(villageId);
                missing = have >= 0 && have < data.material();
                cost = Component.translatable("screen.oldworld.preview.cost", data.material());
            }
        } else if (RoadMode.active()) {
            title = Component.translatable("screen.oldworld.preview.road");
            // Texto genérico, quebrado para caber na largura do painel.
            font.split(Component.translatable("screen.oldworld.preview.road.info"), WIDTH - 14)
                    .forEach(part -> lines.add(new Line(part, 0xFFDDDDDD)));
        } else {
            return;
        }

        int panelHeight = 18 + lines.size() * LINE + (cost == null ? 0 : 14) + 4;
        int left = screenWidth - WIDTH - VillagePanels.PANEL_MARGIN;
        int bottom = screenHeight - VillagePanels.PANEL_MARGIN;
        // Tela estreita: se o painel encostaria na barra de construção, fica acima dela (e acima do painel
        // da cadeia de produção e da linha de dicas, que sobem quando a cadeia está aberta).
        if (left < BuildMenu.right()) {
            bottom = BuildMenu.contentTop(screenHeight) - 14;
        }
        int top = Math.max(VillagePanels.PANEL_MARGIN, bottom - panelHeight);
        area = new int[]{left, top, WIDTH, panelHeight};
        VillagePanels.extractFrame(graphics, font, left, top, WIDTH, panelHeight, title, false, false, null);

        int y = top + 18;
        for (Line line : lines) {
            line.draw(graphics, font, left + 7, y);
            y += LINE;
        }
        if (cost != null) {
            // Custo: tábuas pequenas + "Custo: 10" (vermelho se a vila não tem).
            VillagePanels.extractSmallItem(graphics, VillagePanels.materialIcon(), left + 7, y + 1, 10);
            graphics.text(font, cost, left + 7 + 13, y + 2, missing ? 0xFFFF6060 : 0xFFFFFFFF);
        }
    }

    // Uma linha: texto inteiro (Component) ou um pedaço já quebrado (FormattedCharSequence).
    private record Line(Object text, int color) {
        void draw(GuiGraphicsExtractor graphics, Font font, int x, int y) {
            if (text instanceof Component component) {
                graphics.text(font, component, x, y, color);
            } else {
                graphics.text(font, (net.minecraft.util.FormattedCharSequence) text, x, y, color);
            }
        }
    }
}
