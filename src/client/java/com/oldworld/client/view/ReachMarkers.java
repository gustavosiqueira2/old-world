package com.oldworld.client.view;

import com.oldworld.network.BuildingReachPayload;
import com.oldworld.network.VillageBuildingsPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.util.ArrayList;
import java.util.List;

// INDICADOR em cima de cada construção AFETADA pelo alcance da construção selecionada (pedido do usuário):
// ao clicar no mercado, cada casa no alcance ganha um selo verde pequeno com "+" em cima dela.
// O sinal tem um OPOSTO de propósito: um efeito ruim no futuro (ex.: barulho de uma oficina) usa o
// mesmo selo, vermelho com "-" (drawBadge(..., positive = false, ...)).
// Aparece e some junto com a linha (mesma opacidade: GhostRenderer.reachFade).
//
// SELO DE "PARADO" (pedido do usuário): o tempo todo, cada construção com MENOS workforce do que precisa
// (local de trabalho com vaga vazia, obra sem construtor; a lista vem do servidor no resumo da vila) ganha um
// selo vermelho com o símbolo de pausa (||). Só um selo por construção: o de INTERAÇÃO (o "+" do alcance)
// tem prioridade, então quem está com o "+" agora não ganha o de parado.
public final class ReachMarkers {
    private ReachMarkers() {
    }

    private static final int GREEN = 0x3CB043;
    private static final int GREEN_BORDER = 0x1A5E20;
    private static final int RED = 0xD83A3A;
    private static final int RED_BORDER = 0x6E1414;
    private static final int WHITE = 0xFFFFFF;

    // Quantos selos foram desenhados no último quadro. Público para os testes.
    private static volatile int lastDrawn;
    // Quantos selos de PARADO foram desenhados no último quadro. Público para os testes.
    private static volatile int lastStoppedDrawn;

    public static int lastDrawn() {
        return lastDrawn;
    }

    public static int lastStoppedDrawn() {
        return lastStoppedDrawn;
    }

    // Chamado pela visão da vila a cada quadro, por cima do mundo.
    public static void extract(GuiGraphicsExtractor graphics, double fov) {
        // Primeiro os selos de interação: eles dizem quem já tem selo (prioridade).
        List<BuildingReachPayload.Target> withBadge = new ArrayList<>();
        extractReach(graphics, fov, withBadge);
        extractStopped(graphics, fov, withBadge);
    }

    // Os "+" em cima das construções no alcance da construção selecionada. Guarda em withBadge quem ganhou um.
    private static void extractReach(GuiGraphicsExtractor graphics, double fov, List<BuildingReachPayload.Target> withBadge) {
        int drawn = 0;
        try {
            BuildingReachPayload reach = GhostRenderer.shownReach();
            int alpha = (int) Math.round(255 * GhostRenderer.reachFade());
            if (reach == null || alpha <= 4) { // alfa perto de 0 pode virar "opaco": nem desenha
                return;
            }
            for (BuildingReachPayload.Target target : reach.affected()) {
                VillageBuildingsPayload.Shape shape = shapeOf(target);
                if (shape == null) {
                    continue;
                }
                // Um pouco acima do meio do telhado.
                double[] p = BuildingHighlight.projectToGui(shape.x() + shape.sizeX() / 2.0,
                        shape.y() + shape.sizeY() + 1.0, shape.z() + shape.sizeZ() / 2.0, fov);
                if (p == null) {
                    continue;
                }
                moveTo(graphics, p);
                drawBadge(graphics, 0, 0, true, alpha);
                graphics.pose().popMatrix();
                withBadge.add(target);
                drawn++;
            }
        } finally {
            lastDrawn = drawn;
        }
    }

    // Os selos vermelhos de PARADO (falta workforce), menos em quem já tem o selo de interação.
    private static void extractStopped(GuiGraphicsExtractor graphics, double fov, List<BuildingReachPayload.Target> withBadge) {
        int drawn = 0;
        for (BuildingReachPayload.Target target : VillagePanels.understaffed()) {
            if (withBadge.contains(target)) { // record: compara número e obra/prédio
                continue;
            }
            VillageBuildingsPayload.Shape shape = shapeOf(target);
            if (shape == null) {
                continue;
            }
            double[] p = BuildingHighlight.projectToGui(shape.x() + shape.sizeX() / 2.0,
                    shape.y() + shape.sizeY() + 1.0, shape.z() + shape.sizeZ() / 2.0, fov);
            if (p == null) {
                continue;
            }
            moveTo(graphics, p);
            drawStoppedBadge(graphics, 0, 0);
            graphics.pose().popMatrix();
            drawn++;
        }
        lastStoppedDrawn = drawn;
    }

    // Leva o "lápis" até o ponto p (em pixels da GUI) para desenhar o selo em (0, 0). Feche com popMatrix().
    // Por que não arredondar p para pixels da GUI: com escala 3 ou 4, cada pixel da GUI são 3 ou 4 pixels
    // da janela. Ao mexer a câmera o mundo anda liso, mas o selo pulava de 3 em 3 pixels (X e Y em
    // momentos diferentes): parecia tremer. Aqui arredonda para o pixel REAL da janela, então o selo
    // anda junto com o mundo e continua nítido (as bordas caem certinho nos pixels da tela).
    private static void moveTo(GuiGraphicsExtractor graphics, double[] p) {
        double guiScale = Minecraft.getInstance().getWindow().getGuiScale();
        float x = (float) (Math.round(p[0] * guiScale) / guiScale);
        float y = (float) (Math.round(p[1] * guiScale) / guiScale);
        graphics.pose().pushMatrix();
        graphics.pose().translate(x, y);
    }

    // A forma da construção afetada (a que a visão já conhece), ou null.
    private static VillageBuildingsPayload.Shape shapeOf(BuildingReachPayload.Target target) {
        for (VillageBuildingsPayload.Shape shape : BuildingHighlight.shapes()) {
            if (!shape.road() && shape.buildingId() == target.buildingId() && shape.site() == target.site()) {
                return shape;
            }
        }
        return null;
    }

    // O SELO: um quadrado com borda escura e o sinal branco no meio, com uma pontinha embaixo apontando
    // para a construção. positive = verde com "+"; senão vermelho com "-". (cx, cy) = o meio do selo.
    static void drawBadge(GuiGraphicsExtractor graphics, int cx, int cy, boolean positive, int alpha) {
        int a = alpha << 24;
        int fill = a | (positive ? GREEN : RED);
        int border = a | (positive ? GREEN_BORDER : RED_BORDER);
        int white = a | WHITE;
        // Borda e fundo (9x9, pequeno e parado: o usuário achou o maior com movimento informação demais).
        graphics.fill(cx - 4, cy - 4, cx + 5, cy + 5, border);
        graphics.fill(cx - 3, cy - 3, cx + 4, cy + 4, fill);
        // A pontinha embaixo (um triângulo de 2 linhas).
        graphics.fill(cx - 1, cy + 5, cx + 2, cy + 6, border);
        graphics.fill(cx, cy + 6, cx + 1, cy + 7, border);
        // O sinal: a barra deitada (o "-") e, se for bom, a barra em pé (vira "+").
        graphics.fill(cx - 2, cy, cx + 3, cy + 1, white);
        if (positive) {
            graphics.fill(cx, cy - 2, cx + 1, cy + 3, white);
        }
    }

    // O selo de PARADO: o mesmo formato (quadrado 9x9 com a pontinha), vermelho, com o símbolo de pausa:
    // duas barrinhas brancas em pé (||).
    static void drawStoppedBadge(GuiGraphicsExtractor graphics, int cx, int cy) {
        int border = 0xFF000000 | RED_BORDER;
        int white = 0xFF000000 | WHITE;
        graphics.fill(cx - 4, cy - 4, cx + 5, cy + 5, border);
        graphics.fill(cx - 3, cy - 3, cx + 4, cy + 4, 0xFF000000 | RED);
        graphics.fill(cx - 1, cy + 5, cx + 2, cy + 6, border);
        graphics.fill(cx, cy + 6, cx + 1, cy + 7, border);
        graphics.fill(cx - 2, cy - 2, cx, cy + 3, white);     // barra da esquerda (2 de largura)
        graphics.fill(cx + 1, cy - 2, cx + 3, cy + 3, white); // barra da direita (o meio fica vermelho)
    }
}
