package com.villagemod.client.debug;

import com.villagemod.debug.VillageDebugPayload;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.world.phys.Vec3;

import java.util.List;

// Modo debug das vilas, lado CLIENTE: recebe a lista de vilas do servidor e desenha
// o limite de cada uma (como as bordas de chunk do F3+G).
//
// Para desenhar, usamos os "Gizmos" do Minecraft: formas de debug (linhas, textos)
// que o jogo junta a cada tick e desenha na tela até o próximo tick.
public final class VillageDebugRenderer {
    private VillageDebugRenderer() {
    }

    private static final int COLOR = 0xFFFFAA00;      // laranja (formato ARGB: opacidade, vermelho, verde, azul)
    private static final int SEGMENTS = 64;           // quantos pedaços de reta formam cada círculo
    private static final int VERTICAL_LINES = 16;     // quantas linhas verticais em volta
    private static final int RING_SPACING = 8;        // distância (em blocos) entre os anéis
    private static final int RINGS_BELOW = 2;         // anéis abaixo do marco
    private static final int RINGS_ABOVE = 4;         // anéis acima do marco

    // As vilas recebidas. "volatile": o pacote chega numa thread e o desenho roda em outra;
    // isso garante que as duas enxerguem sempre a lista mais nova.
    private static volatile List<VillageDebugPayload.Entry> villages = List.of();

    public static void initialize() {
        // Quando o pacote chega do servidor, guarda a lista (vazia = debug desligado).
        ClientPlayNetworking.registerGlobalReceiver(VillageDebugPayload.TYPE,
                (payload, context) -> villages = payload.enabled() ? payload.villages() : List.of());

        // Ao sair do mundo, limpa (o servidor também esquece que o debug estava ligado).
        ClientPlayConnectionEvents.DISCONNECT.register((listener, client) -> villages = List.of());

        // A cada tick do cliente, desenha.
        ClientTickEvents.END_CLIENT_TICK.register(VillageDebugRenderer::draw);
    }

    private static void draw(Minecraft client) {
        List<VillageDebugPayload.Entry> current = villages;
        if (current.isEmpty() || client.level == null) {
            return;
        }
        String dimension = client.level.dimension().identifier().toString();

        // collectPerTickGizmos: "abre" a coleta de gizmos deste tick. O try (...) fecha sozinho no fim.
        try (var ignored = client.collectPerTickGizmos()) {
            for (VillageDebugPayload.Entry village : current) {
                if (village.dimension().equals(dimension)) {
                    drawVillage(village);
                }
            }
        }
    }

    private static void drawVillage(VillageDebugPayload.Entry village) {
        // Centro do bloco do marco.
        double cx = village.x() + 0.5;
        double cz = village.z() + 0.5;
        double bottom = village.y() - RINGS_BELOW * RING_SPACING;
        double top = village.y() + RINGS_ABOVE * RING_SPACING;
        int r = village.radius();

        // Anéis horizontais: cada círculo é feito de SEGMENTS retas curtinhas.
        for (double y = bottom; y <= top; y += RING_SPACING) {
            for (int i = 0; i < SEGMENTS; i++) {
                Gizmos.line(pointOnCircle(cx, y, cz, r, i, SEGMENTS), pointOnCircle(cx, y, cz, r, i + 1, SEGMENTS), COLOR);
            }
        }
        // Linhas verticais em volta, ligando o anel de baixo ao de cima.
        for (int i = 0; i < VERTICAL_LINES; i++) {
            Gizmos.line(pointOnCircle(cx, bottom, cz, r, i, VERTICAL_LINES), pointOnCircle(cx, top, cz, r, i, VERTICAL_LINES), COLOR);
        }
        // Uma linha vertical no marco e o nome da vila em cima dele.
        Gizmos.line(new Vec3(cx, bottom, cz), new Vec3(cx, top, cz), COLOR);
        Gizmos.billboardTextOverBlock(village.name() + " (r=" + r + ")",
                new BlockPos(village.x(), village.y() + 1, village.z()), 0, COLOR, 1.0f);
    }

    // Ponto número "index" de "total" pontos espalhados igualmente num círculo (trigonometria: cos e sen).
    private static Vec3 pointOnCircle(double cx, double y, double cz, double radius, int index, int total) {
        double angle = 2 * Math.PI * index / total;
        return new Vec3(cx + radius * Math.cos(angle), y, cz + radius * Math.sin(angle));
    }
}
