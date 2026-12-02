package com.oldworld.client.view;

import com.oldworld.network.OpenVillageViewPayload;
import com.oldworld.world.SiteFinder;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

// CÍRCULO DO RAIO DA VILA no chão, na visão da vila (pedido do usuário).
// O círculo segue o terreno: cada ponto fica na altura do chão daquele lugar.
// No modo posicionar (H6.3) aparece também uma linha mais fraca no LIMITE ONDE DÁ PARA CONSTRUIR
// (SiteFinder.usableRadius: o raio menos uma folga fixa): um prédio que passa dela fica vermelho com "Fora do raio da vila".
//
// Desenha com os Gizmos do jogo (como o modo debug, VillageDebugRenderer): linhas que o jogo junta a
// cada tick e desenha até o próximo.
public final class VillageRangeRenderer {
    private VillageRangeRenderer() {
    }

    private static final int RANGE_COLOR = 0xC0FFFFFF;     // branco, um pouco transparente
    private static final int BUILD_LIMIT_COLOR = 0x70FFFFFF;
    private static final float RANGE_WIDTH = 3.0f;
    private static final float BUILD_LIMIT_WIDTH = 2.0f;
    private static final double ABOVE_GROUND = 0.08;       // um pouco acima do chão (para não sumir dentro dele)
    private static final int AREA_COLOR = 0xE0FFFFFF;      // a área arrastada no modo posicionar
    private static final float AREA_WIDTH = 3.0f;

    public static void initialize() {
        ClientTickEvents.END_CLIENT_TICK.register(VillageRangeRenderer::draw);
    }

    private static void draw(Minecraft client) {
        IsometricViewScreen view = IsometricViewScreen.active();
        ClientLevel level = client.level;
        if (view == null || level == null) {
            return;
        }
        OpenVillageViewPayload village = view.village();
        try (var ignored = client.collectPerTickGizmos()) {
            drawCircle(level, village, village.radius(), RANGE_COLOR, RANGE_WIDTH);
            if (PlacementMode.active()) {
                drawCircle(level, village, SiteFinder.usableRadius(village.radius()), BUILD_LIMIT_COLOR, BUILD_LIMIT_WIDTH);
                int[] area = PlacementMode.dragArea();
                if (area != null) {
                    drawArea(level, village, area);
                }
            }
        }
    }

    // A ÁREA sendo arrastada (segurar o esquerdo no modo posicionar): o retângulo no chão, bloco a bloco,
    // cada ponto na altura do chão. {minX, minZ, maxX, maxZ}, max excluso.
    private static void drawArea(ClientLevel level, OpenVillageViewPayload village, int[] area) {
        int minX = area[0];
        int minZ = area[1];
        int maxX = area[2];
        int maxZ = area[3];
        for (int x = minX; x < maxX; x++) {
            Gizmos.line(groundAt(level, village, x, minZ), groundAt(level, village, x + 1, minZ), AREA_COLOR, AREA_WIDTH);
            Gizmos.line(groundAt(level, village, x, maxZ), groundAt(level, village, x + 1, maxZ), AREA_COLOR, AREA_WIDTH);
        }
        for (int z = minZ; z < maxZ; z++) {
            Gizmos.line(groundAt(level, village, minX, z), groundAt(level, village, minX, z + 1), AREA_COLOR, AREA_WIDTH);
            Gizmos.line(groundAt(level, village, maxX, z), groundAt(level, village, maxX, z + 1), AREA_COLOR, AREA_WIDTH);
        }
    }

    // Um ponto da borda de um bloco, na altura do chão daquele lugar.
    private static Vec3 groundAt(ClientLevel level, OpenVillageViewPayload village, double x, double z) {
        BlockPos column = BlockPos.containing(x, village.y(), z);
        double y = level.isLoaded(column)
                ? level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column.getX(), column.getZ())
                : village.y();
        return new Vec3(x, y + ABOVE_GROUND, z);
    }

    // Um círculo de retas curtas (cerca de 1 bloco cada), cada ponta na altura do chão.
    private static void drawCircle(ClientLevel level, OpenVillageViewPayload village, double radius, int color, float width) {
        double cx = village.x() + 0.5;
        double cz = village.z() + 0.5;
        int segments = Math.max(64, (int) Math.ceil(2 * Math.PI * radius));
        Vec3 previous = groundPoint(level, village, cx, cz, radius, 0, segments);
        for (int i = 1; i <= segments; i++) {
            Vec3 point = groundPoint(level, village, cx, cz, radius, i, segments);
            Gizmos.line(previous, point, color, width);
            previous = point;
        }
    }

    private static Vec3 groundPoint(ClientLevel level, OpenVillageViewPayload village, double cx, double cz,
                                    double radius, int index, int total) {
        double angle = 2 * Math.PI * index / total;
        double x = cx + radius * Math.cos(angle);
        double z = cz + radius * Math.sin(angle);
        BlockPos column = BlockPos.containing(x, village.y(), z);
        // Pedaço do mundo não carregado: usa a altura do marco (não força carregar nada).
        double y = level.isLoaded(column)
                ? level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column.getX(), column.getZ())
                : village.y();
        return new Vec3(x, y + ABOVE_GROUND, z);
    }
}
