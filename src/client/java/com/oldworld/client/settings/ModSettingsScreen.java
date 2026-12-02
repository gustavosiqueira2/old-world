package com.oldworld.client.settings;

import com.oldworld.network.ModSettingsPayload;
import com.oldworld.network.RequestModSettingsPayload;
import com.oldworld.network.SetModSettingPayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

// TELA DE CONFIGURAÇÕES do mod (tecla K, trocável em Opções > Controles), como a de outros mods.
// Uma linha por configuração liga/desliga: o nome, o botão "Ligado/Desligado" e um botão "i" que mostra,
// com o mouse em cima, o que ela faz e o comando equivalente.
// As linhas do CLIENTE (ClientSettings, ex.: nuvens na visão da vila) vêm por último e mudam na hora.
// Quem guarda o estado das outras é o SERVIDOR (world/ModSettings): ao abrir, a tela pede (RequestModSettingsPayload);
// cada clique manda SetModSettingPayload e o servidor responde com o estado novo, que redesenha a tela.
// Tudo fica dentro de um PAINEL com fundo escuro e borda (o mesmo estilo dos painéis da visão da vila),
// centralizado na tela: título em cima, as linhas e o botão "Concluído" embaixo.
public class ModSettingsScreen extends Screen {

    private static final int ROW_HEIGHT = 24;
    private static final int PANEL_WIDTH = 300;
    private static final int TOGGLE_WIDTH = 70;
    private static final int INFO_WIDTH = 20;
    private static final int PADDING = 10;        // da borda do painel até o conteúdo
    private static final int TITLE_HEIGHT = 22;   // espaço do título (com a linha embaixo dele)
    private static final int DONE_GAP = 8;        // espaço entre a última linha e o "Concluído"
    private static final int PANEL_COLOR = 0xE0202020;  // igual aos painéis da visão da vila
    private static final int BORDER_COLOR = 0xFF8B8B8B;

    // O painel, calculado no init (muda com o tamanho da janela e o número de linhas).
    private int panelLeft;
    private int panelTop;
    private int panelRight;
    private int panelBottom;

    // A última resposta do servidor (null = ainda não chegou).
    @Nullable
    private static ModSettingsPayload settings;

    // Onde escrever o nome de cada linha (montado no init, desenhado no extractRenderState).
    private final List<Label> labels = new ArrayList<>();

    private record Label(Component text, int x, int y, int color) {
    }

    public ModSettingsScreen() {
        super(Component.translatable("screen.oldworld.settings.title"));
    }

    public static void initialize() {
        ClientPlayNetworking.registerGlobalReceiver(ModSettingsPayload.TYPE, (payload, context) -> {
            settings = payload;
            if (context.client().gui.screen() instanceof ModSettingsScreen screen) {
                screen.rebuildWidgets(); // mostra o estado novo
            }
        });
        ClientPlayConnectionEvents.DISCONNECT.register((listener, client) -> settings = null);
    }

    // Abre a tela (pede o estado atual ao servidor).
    public static void open(Minecraft client) {
        ClientPlayNetworking.send(RequestModSettingsPayload.INSTANCE);
        client.setScreenAndShow(new ModSettingsScreen());
    }

    // A última resposta do servidor (para os testes).
    @Nullable
    public static ModSettingsPayload settings() {
        return settings;
    }

    @Override
    protected void init() {
        labels.clear();
        ModSettingsPayload current = settings;
        int serverRows = current == null ? 1 : Math.max(1, current.settings().size());
        // Depois das do servidor, as do cliente (ClientSettings), que não esperam resposta de ninguém.
        List<String> clientIds = ClientSettings.ids();
        int rows = serverRows + clientIds.size();
        // O painel em volta: centralizado na tela.
        int panelHeight = PADDING + TITLE_HEIGHT + rows * ROW_HEIGHT + DONE_GAP + 20 + PADDING;
        panelLeft = (width - PANEL_WIDTH) / 2 - PADDING;
        panelRight = panelLeft + PANEL_WIDTH + PADDING * 2;
        panelTop = Math.max(4, (height - panelHeight) / 2);
        panelBottom = panelTop + panelHeight;
        int top = panelTop + PADDING + TITLE_HEIGHT; // onde começa a primeira linha
        int left = (width - PANEL_WIDTH) / 2;
        int right = left + PANEL_WIDTH;
        if (current != null) {
            for (int i = 0; i < current.settings().size(); i++) {
                ModSettingsPayload.Entry entry = current.settings().get(i);
                int y = top + i * ROW_HEIGHT;
                // Nome (e, se tiver, o contexto: a vila do "construir sozinha").
                Component name = Component.translatable("settings.oldworld." + entry.id());
                if (!entry.context().isEmpty()) {
                    name = Component.translatable("screen.oldworld.settings.with_context", name, entry.context());
                }
                labels.add(new Label(name, left, y + 6, entry.available() ? 0xFFFFFFFF : 0xFF808080));
                // Ligado / Desligado.
                Button toggle = addRenderableWidget(Button.builder(
                                Component.translatable(entry.enabled() ? "options.on" : "options.off"),
                                button -> ClientPlayNetworking.send(new SetModSettingPayload(entry.id(), !entry.enabled())))
                        .bounds(right - INFO_WIDTH - 4 - TOGGLE_WIDTH, y, TOGGLE_WIDTH, 20)
                        .build());
                toggle.active = entry.available();
                if (!entry.available()) {
                    toggle.setTooltip(Tooltip.create(Component.translatable(
                            "settings.oldworld." + entry.id() + ".unavailable")));
                }
                // "i": com o mouse em cima, o que faz e o comando.
                addRenderableWidget(Button.builder(Component.literal("i"), button -> {
                        })
                        .bounds(right - INFO_WIDTH, y, INFO_WIDTH, 20)
                        .tooltip(Tooltip.create(Component.translatable("settings.oldworld." + entry.id() + ".info")))
                        .build());
            }
        }
        // Linhas do cliente: o clique muda o valor aqui mesmo (e salva no arquivo) e redesenha a tela.
        for (int i = 0; i < clientIds.size(); i++) {
            String id = clientIds.get(i);
            boolean enabled = ClientSettings.get(id);
            int y = top + (serverRows + i) * ROW_HEIGHT;
            labels.add(new Label(Component.translatable("settings.oldworld." + id), left, y + 6, 0xFFFFFFFF));
            addRenderableWidget(Button.builder(Component.translatable(enabled ? "options.on" : "options.off"),
                            button -> {
                                ClientSettings.set(id, !enabled);
                                rebuildWidgets();
                            })
                    .bounds(right - INFO_WIDTH - 4 - TOGGLE_WIDTH, y, TOGGLE_WIDTH, 20)
                    .build());
            addRenderableWidget(Button.builder(Component.literal("i"), button -> {
                    })
                    .bounds(right - INFO_WIDTH, y, INFO_WIDTH, 20)
                    .tooltip(Tooltip.create(Component.translatable("settings.oldworld." + id + ".info")))
                    .build());
        }
        addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, button -> onClose())
                .bounds(width / 2 - 100, top + rows * ROW_HEIGHT + DONE_GAP, 200, 20)
                .build());
    }

    // O fundo: o normal das telas (mundo escurecido) e, por cima dele, o painel. Desenhado aqui (e não no
    // extractRenderState) para ficar ATRÁS dos botões.
    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractBackground(graphics, mouseX, mouseY, partialTick);
        graphics.fill(panelLeft, panelTop, panelRight, panelBottom, PANEL_COLOR);
        graphics.outline(panelLeft, panelTop, panelRight - panelLeft, panelBottom - panelTop, BORDER_COLOR);
        // Linha separando o título das configurações.
        int lineY = panelTop + PADDING + TITLE_HEIGHT - 7;
        graphics.fill(panelLeft + PADDING, lineY, panelRight - PADDING, lineY + 1, 0xFF555555);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);
        graphics.centeredText(font, title, width / 2, panelTop + PADDING + 1, 0xFFFFE080);
        if (settings == null) {
            graphics.centeredText(font, Component.translatable("screen.oldworld.settings.loading"), width / 2,
                    panelTop + PADDING + TITLE_HEIGHT + 6, 0xFFA0A0A0);
        }
        for (Label label : labels) {
            graphics.text(font, label.text(), label.x(), label.y(), label.color());
        }
    }

    // Não pausa o jogo: a construção instantânea, por exemplo, já age com a tela aberta.
    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
