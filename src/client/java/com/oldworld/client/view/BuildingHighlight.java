package com.oldworld.client.view;

import com.oldworld.network.RequestVillageBuildingsPayload;
import com.oldworld.network.VillageBuildingsPayload;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.joml.Vector3fc;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

// DESTAQUE da construção embaixo do mouse, na visão isométrica (pedido do usuário: parecido com o
// brilho da flecha espectral, mas mais fraco).
//
// Como funciona:
//  1) O servidor manda o FORMATO de cada construção da vila (VillageBuildingsPayload): a caixa e
//     quais blocos dela são "de verdade" na planta.
//  2) A cada quadro, a tela pergunta "o que está embaixo do mouse?": um RAIO sai da câmera passando
//     pelo ponto do mouse na tela; o primeiro bloco que ele acerta diz qual construção é (pick).
//  3) A cada quadro, desenhamos por cima do mundo só a SILHUETA (o contorno de fora) da construção,
//     uma linha de 1 pixel branca e meio transparente, como o brilho da flecha (veja drawSilhouette).
public final class BuildingHighlight {
    private BuildingHighlight() {
    }

    private static final int REFRESH_TICKS = 100;       // pede o formato de novo a cada 5 segundos (obras mudam)
    private static final double MAX_RAY = 1024;         // alcance do raio do mouse (a câmera fica longe)

    private static volatile List<VillageBuildingsPayload.Shape> shapes = List.of();
    private static int shapesVillage = -1;
    private static VillageBuildingsPayload.@Nullable Shape hovered;
    // A construção CLICADA (o painel de informações mostra ela). Continua com contorno mesmo sem o mouse em cima.
    private static VillageBuildingsPayload.@Nullable Shape selected;
    private static int ticks;

    public static void initialize() {
        ClientPlayNetworking.registerGlobalReceiver(VillageBuildingsPayload.TYPE, (payload, context) -> {
            IsometricViewScreen view = IsometricViewScreen.active();
            if (view != null && view.villageId() == payload.villageId()) {
                shapes = payload.shapes();
                shapesVillage = payload.villageId();
                // A construção selecionada pode ter mudado (pincel ou melhoria trocaram a planta): acha a MESMA
                // pelo número e pega o formato novo, ou tira a seleção se ela não existe mais.
                if (selected != null) {
                    VillageBuildingsPayload.Shape old = selected;
                    selected = shapes.stream().filter(s -> s.sameBuilding(old)).findFirst().orElse(null);
                    if (selected == null) {
                        BuildingInfoPanel.select(null);
                    } else {
                        BuildingInfoPanel.updateShape(selected); // a mesma construção: o painel não recomeça
                    }
                }
            }
        });
        ClientPlayConnectionEvents.DISCONNECT.register((listener, client) -> clear());
        ClientTickEvents.END_CLIENT_TICK.register(BuildingHighlight::tick);
    }

    // A visão fechou (ou desconectou): esquece tudo.
    public static void clear() {
        shapes = List.of();
        shapesVillage = -1;
        hovered = null;
        selected = null;
    }

    public static VillageBuildingsPayload.@Nullable Shape selected() {
        return selected;
    }

    // As construções recebidas da vila da visão (as obras vêm com os blocos, para o fantasma, H6.4).
    static List<VillageBuildingsPayload.Shape> shapes() {
        return shapes;
    }

    // Pede o formato das construções AGORA (ex.: o jogador acabou de criar uma obra e quer ver o fantasma).
    static void refresh(int villageId) {
        ClientPlayNetworking.send(new RequestVillageBuildingsPayload(villageId));
    }

    // Clique com o botão esquerdo no mundo: seleciona a construção embaixo do mouse (ou nenhuma, se
    // clicou no chão vazio). Devolve true se mudou alguma coisa.
    public static boolean selectHovered() {
        if (hovered == selected) {
            return false;
        }
        selected = hovered;
        BuildingInfoPanel.select(selected);
        return true;
    }

    // Seleciona a construção com esta planta e este canto, se ela já chegou do servidor. Para os testes.
    public static boolean select(String blueprintId, int x, int y, int z) {
        for (VillageBuildingsPayload.Shape shape : shapes) {
            if (shape.blueprintId().equals(blueprintId) && shape.x() == x && shape.y() == y && shape.z() == z) {
                selected = shape;
                BuildingInfoPanel.select(shape);
                return true;
            }
        }
        return false;
    }

    // Seleciona o trecho de rua que cobre a coluna (x, z), se ele já chegou do servidor. Para os testes.
    public static boolean selectRoad(int x, int z) {
        for (VillageBuildingsPayload.Shape shape : shapes) {
            if (shape.road() && x >= shape.x() && x < shape.x() + shape.sizeX()
                    && z >= shape.z() && z < shape.z() + shape.sizeZ()) {
                selected = shape;
                BuildingInfoPanel.select(shape);
                return true;
            }
        }
        return false;
    }

    // ESC: tira a seleção. Devolve true se havia alguma.
    public static boolean deselect() {
        if (selected == null) {
            return false;
        }
        selected = null;
        BuildingInfoPanel.select(null);
        return true;
    }

    // A construção que o mouse está apontando agora (ou null). Público para os testes.
    public static VillageBuildingsPayload.@Nullable Shape hovered() {
        return hovered;
    }

    private static void tick(Minecraft client) {
        IsometricViewScreen view = IsometricViewScreen.active();
        if (view == null || client.level == null) {
            return;
        }
        // Pede o formato ao abrir a visão (outra vila) e de tempos em tempos.
        if (shapesVillage != view.villageId() ? ticks % 20 == 0 : ticks % REFRESH_TICKS == 0) {
            ClientPlayNetworking.send(new RequestVillageBuildingsPayload(view.villageId()));
        }
        ticks++;
    }

    // ---- 2) O que está embaixo do mouse ----

    // mouseX/mouseY e width/height em coordenadas da tela (GUI); fov = FOV vertical da visão, em graus.
    public static void updateHover(double mouseX, double mouseY, int width, int height, double fov) {
        hovered = null;
        if (shapes.isEmpty()) {
            return;
        }
        // OUTLINE: acerta o formato que aparece na tela (o trigo também conta, não só blocos sólidos).
        BlockHitResult hit = pick(mouseX, mouseY, width, height, fov, ClipContext.Fluid.NONE);
        if (hit != null) {
            BlockPos pos = hit.getBlockPos();
            for (VillageBuildingsPayload.Shape shape : shapes) {
                if (shape.contains(pos.getX(), pos.getY(), pos.getZ())) {
                    hovered = shape;
                    return;
                }
            }
        }
    }

    // O bloco que está embaixo do mouse (ou null): um raio sai da câmera passando pelo ponto do mouse.
    // Também usado pelo modo posicionar (H6.3), que quer acertar a água (fluid = ANY) para mostrar o
    // fantasma em cima dela.
    static @Nullable BlockHitResult pick(double mouseX, double mouseY, int width, int height, double fov,
                                         ClipContext.Fluid fluid) {
        Minecraft client = Minecraft.getInstance();
        ClientLevel level = client.level;
        if (level == null || width <= 0 || height <= 0) {
            return null;
        }
        Camera camera = client.gameRenderer.mainCamera();
        Vec3 from = camera.position();
        // O mouse em "coordenadas normalizadas": -1 (esquerda/baixo) a +1 (direita/cima).
        double nx = 2.0 * mouseX / width - 1.0;
        double ny = 1.0 - 2.0 * mouseY / height;
        // Metade da abertura da lente: quanto o raio se inclina na borda da tela.
        double tanHalf = Math.tan(Math.toRadians(fov / 2.0));
        double aspect = (double) width / height;
        Vector3fc forward = camera.forwardVector();
        Vector3fc up = camera.upVector();
        Vector3fc left = camera.leftVector();
        double sideways = nx * tanHalf * aspect; // positivo = para a direita (o contrário de "left")
        double upwards = ny * tanHalf;
        Vec3 direction = new Vec3(
                forward.x() - left.x() * sideways + up.x() * upwards,
                forward.y() - left.y() * sideways + up.y() * upwards,
                forward.z() - left.z() * sideways + up.z() * upwards).normalize();
        Vec3 to = from.add(direction.scale(MAX_RAY));
        BlockHitResult hit = level.clip(new ClipContext(from, to, ClipContext.Block.OUTLINE, fluid, CollisionContext.empty()));
        return hit.getType() == HitResult.Type.BLOCK ? hit : null;
    }

    // ---- 3) A silhueta ----

    // Cor da linha: o pixel colado na construção mais forte, o de fora mais fraco (borda suave, sem degraus).
    private static final int INNER_COLOR = 0xC8FFFFFF;
    private static final int OUTER_COLOR = 0x48FFFFFF;
    private static final int PADDING = 3;           // margem em volta da área da construção na tela
    private static final int RECOMPUTE_TICKS = 10;  // recalcula pelo menos a cada meio segundo (a obra cresce)

    // Desenha a SILHUETA (só o contorno de fora, como o brilho da flecha espectral) da construção
    // selecionada e da que está embaixo do mouse. Chamado pela tela a cada quadro, por cima do mundo.
    // fov = FOV vertical da visão, em graus.
    public static void extractOutline(GuiGraphicsExtractor graphics, double fov) {
        Minecraft client = Minecraft.getInstance();
        if (client.level == null) {
            return;
        }
        VillageBuildingsPayload.Shape chosen = selected;
        VillageBuildingsPayload.Shape shape = hovered;
        // Desenha em PIXELS DE VERDADE da janela (não nos pixels da GUI, que com escala 3 ou 4 viram
        // degraus grandes): diminui a escala da GUI só durante este desenho.
        float guiScale = (float) client.getWindow().getGuiScale();
        graphics.pose().pushMatrix();
        graphics.pose().scale(1.0f / guiScale, 1.0f / guiScale);
        if (chosen != null) {
            drawSilhouette(graphics, client, chosen, fov, 0, false, WHITE);
        }
        if (shape != null && !same(shape, chosen)) {
            drawSilhouette(graphics, client, shape, fov, 1, false, WHITE);
        }
        graphics.pose().popMatrix();
    }

    // Um ponto do mundo na tela, em pixels da GUI ({x, y}), ou null se está atrás da câmera.
    static double @Nullable [] projectToGui(double x, double y, double z, double fov) {
        Minecraft client = Minecraft.getInstance();
        int width = client.getWindow().getWidth();
        int height = client.getWindow().getHeight();
        double[] p = new Projector(client.gameRenderer.mainCamera(), width, height, fov).project(x, y, z);
        if (p == null) {
            return null;
        }
        double guiScale = client.getWindow().getGuiScale();
        return new double[]{p[0] / guiScale, p[1] / guiScale};
    }

    private static final int WHITE = 0xFFFFFF;

    // FANTASMA (H6.3): a silhueta de uma planta que AINDA NÃO existe no mundo, na cor "rgb" (0xRRGGBB).
    // Usa só a planta (não olha o mundo), por isso aparece inteira. Os blocos translúcidos do fantasma
    // são desenhados no mundo pelo GhostRenderer; aqui é só o contorno por cima deles.
    public static void extractGhost(GuiGraphicsExtractor graphics, VillageBuildingsPayload.Shape shape, double fov, int rgb) {
        Minecraft client = Minecraft.getInstance();
        if (client.level == null) {
            return;
        }
        float guiScale = (float) client.getWindow().getGuiScale();
        graphics.pose().pushMatrix();
        graphics.pose().scale(1.0f / guiScale, 1.0f / guiScale);
        drawSilhouette(graphics, client, shape, fov, 2, true, rgb);
        graphics.pose().popMatrix();
    }

    private static boolean same(VillageBuildingsPayload.Shape a, VillageBuildingsPayload.@Nullable Shape b) {
        return b != null && a.blueprintId().equals(b.blueprintId()) && a.x() == b.x() && a.y() == b.y() && a.z() == b.z();
    }

    // Um bloco conta como parte da construção se a PLANTA tem bloco ali e o MUNDO também
    // (numa obra pela metade, a silhueta segue só o que já foi construído).
    private static boolean solid(ClientLevel level, VillageBuildingsPayload.Shape shape, int dx, int dy, int dz) {
        return shape.isSolid(dx, dy, dz)
                && !level.getBlockState(new BlockPos(shape.x() + dx, shape.y() + dy, shape.z() + dz)).isAir();
    }

    // As 6 direções de face de um bloco: {dx, dy, dz}.
    private static final int[][] FACES = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};

    // O resultado guardado de uma silhueta: retângulos {x0, y, x1, cor} já prontos para desenhar.
    // Só recalcula quando a câmera mexe, a janela muda ou passa meio segundo (cache[0] = selecionada,
    // cache[1] = embaixo do mouse).
    private record Cached(String key, List<int[]> runs) {
    }

    // cache[2] = o fantasma do modo posicionar (H6.3).
    private static final Cached[] cache = new Cached[3];

    // ghost = true: desenha pela planta, sem olhar o mundo. rgb = cor da linha.
    private static void drawSilhouette(GuiGraphicsExtractor graphics, Minecraft client, VillageBuildingsPayload.Shape shape,
                                       double fov, int slot, boolean ghost, int rgb) {
        int width = client.getWindow().getWidth();
        int height = client.getWindow().getHeight();
        Camera camera = client.gameRenderer.mainCamera();
        Vec3 pos = camera.position();
        String key = shape.blueprintId() + "@" + shape.x() + "," + shape.y() + "," + shape.z() + "|" + pos + "|"
                + camera.yRot() + "|" + camera.xRot() + "|" + width + "x" + height + "|" + fov + "|" + (ticks / RECOMPUTE_TICKS)
                + "|" + ghost + "|" + rgb;
        Cached cached = cache[slot];
        if (cached == null || !cached.key().equals(key)) {
            cached = new Cached(key, computeRuns(client.level, camera, shape, width, height, fov, ghost, rgb));
            cache[slot] = cached;
        }
        for (int[] run : cached.runs()) {
            graphics.fill(run[0], run[1], run[2], run[1] + 1, run[3]);
        }
    }

    // Como funciona:
    //  1) Descobre o retângulo da tela onde a construção aparece (projetando os 8 cantos da caixa).
    //  2) "Pinta" numa máscara (1 casinha por pixel) a área coberta pela construção: cada face de bloco
    //     virada para a câmera e encostada no ar é projetada na tela (vira um quadrilátero) e preenchida.
    //  3) A borda: pixels FORA da máscara encostados nela = linha forte; os encostados nessa linha = linha
    //     fraca. Fica um contorno de 2 pixels, só por fora, sem nenhuma linha por dentro.
    private static List<int[]> computeRuns(ClientLevel level, Camera camera, VillageBuildingsPayload.Shape shape,
                                           int width, int height, double fov, boolean ghost, int rgb) {
        Projector projector = new Projector(camera, width, height, fov);
        // 1) Retângulo da construção na tela.
        double minX = Double.MAX_VALUE;
        double minY = Double.MAX_VALUE;
        double maxX = -Double.MAX_VALUE;
        double maxY = -Double.MAX_VALUE;
        for (int corner = 0; corner < 8; corner++) {
            double[] p = projector.project(shape.x() + ((corner & 1) != 0 ? shape.sizeX() : 0),
                    shape.y() + ((corner & 2) != 0 ? shape.sizeY() : 0),
                    shape.z() + ((corner & 4) != 0 ? shape.sizeZ() : 0));
            if (p == null) {
                return List.of(); // parte atrás da câmera: não desenha
            }
            minX = Math.min(minX, p[0]);
            minY = Math.min(minY, p[1]);
            maxX = Math.max(maxX, p[0]);
            maxY = Math.max(maxY, p[1]);
        }
        int left = Math.max(0, (int) Math.floor(minX) - PADDING);
        int top = Math.max(0, (int) Math.floor(minY) - PADDING);
        int right = Math.min(width, (int) Math.ceil(maxX) + PADDING);
        int bottom = Math.min(height, (int) Math.ceil(maxY) + PADDING);
        int w = right - left;
        int h = bottom - top;
        if (w <= 0 || h <= 0) {
            return List.of();
        }

        // 2) A máscara (só do retângulo, não da tela toda).
        Region region = new Region(left, top, w, h);
        for (int dy = 0; dy < shape.sizeY(); dy++) {
            for (int dz = 0; dz < shape.sizeZ(); dz++) {
                for (int dx = 0; dx < shape.sizeX(); dx++) {
                    if (!(ghost ? shape.isSolid(dx, dy, dz) : solid(level, shape, dx, dy, dz))) {
                        continue;
                    }
                    for (int[] face : FACES) {
                        // Face encostada em outro bloco da construção: fica escondida, não precisa pintar.
                        if (!(ghost ? shape.isSolid(dx + face[0], dy + face[1], dz + face[2])
                                : solid(level, shape, dx + face[0], dy + face[1], dz + face[2]))) {
                            fillFace(region, projector, shape.x() + dx, shape.y() + dy, shape.z() + dz, face);
                        }
                    }
                }
            }
        }

        // 3) As duas linhas da borda: 1 = forte (encosta na máscara), 2 = fraca (encosta na forte).
        byte[] ring = new byte[w * h];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                if (!region.mask[y * w + x] && touches(region.mask, null, w, h, x, y)) {
                    ring[y * w + x] = 1;
                }
            }
        }
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                if (!region.mask[y * w + x] && ring[y * w + x] == 0 && touches(null, ring, w, h, x, y)) {
                    ring[y * w + x] = 2;
                }
            }
        }
        // As cores: a linha forte e a fraca, na cor pedida (branco no destaque).
        int inner = (INNER_COLOR & 0xFF000000) | rgb;
        int outer = (OUTER_COLOR & 0xFF000000) | rgb;
        // Linha por linha: pixels seguidos do mesmo tipo viram um retângulo só.
        List<int[]> runs = new ArrayList<>();
        for (int y = 0; y < h; y++) {
            int start = -1;
            int kind = 0;
            for (int x = 0; x <= w; x++) {
                int current = x < w ? ring[y * w + x] : 0;
                if (current != kind) {
                    if (kind != 0) {
                        runs.add(new int[]{left + start, top + y, left + x, kind == 1 ? inner : outer});
                    }
                    start = x;
                    kind = current;
                }
            }
        }
        return runs;
    }

    // O pixel (x, y) encosta (dos lados ou na diagonal) num pixel da máscara (ou num pixel 1 do anel)?
    private static boolean touches(boolean @Nullable [] mask, byte @Nullable [] ring, int w, int h, int x, int y) {
        for (int oy = -1; oy <= 1; oy++) {
            for (int ox = -1; ox <= 1; ox++) {
                int nx = x + ox;
                int ny = y + oy;
                if (nx < 0 || ny < 0 || nx >= w || ny >= h) {
                    continue;
                }
                if (mask != null ? mask[ny * w + nx] : ring[ny * w + nx] == 1) {
                    return true;
                }
            }
        }
        return false;
    }

    // A parte da tela que estamos pintando.
    private static final class Region {
        final int left;
        final int top;
        final int w;
        final int h;
        final boolean[] mask;

        Region(int left, int top, int w, int h) {
            this.left = left;
            this.top = top;
            this.w = w;
            this.h = h;
            this.mask = new boolean[w * h];
        }
    }

    // Projeta a face do bloco (x, y, z) na direção "face" e preenche na máscara, se ela estiver virada
    // para a câmera.
    private static void fillFace(Region region, Projector projector, int x, int y, int z, int[] face) {
        // Centro da face e teste "virada para a câmera": a câmera está do lado de fora da face?
        double cx = x + 0.5 + face[0] * 0.5;
        double cy = y + 0.5 + face[1] * 0.5;
        double cz = z + 0.5 + face[2] * 0.5;
        if ((projector.camX - cx) * face[0] + (projector.camY - cy) * face[1] + (projector.camZ - cz) * face[2] <= 0) {
            return;
        }
        // Eixo da face (0 = x, 1 = y, 2 = z) e os dois eixos livres, que vão de 0 a 1 nos cantos.
        int fixed = face[0] != 0 ? 0 : face[1] != 0 ? 1 : 2;
        int a = (fixed + 1) % 3;
        int b = (fixed + 2) % 3;
        int[][] steps = {{0, 0}, {1, 0}, {1, 1}, {0, 1}}; // em volta, em ordem (quadrilátero convexo)
        double[][] corners = new double[4][];
        for (int i = 0; i < 4; i++) {
            double[] p = {x, y, z};
            p[fixed] += face[fixed] > 0 ? 1 : 0;
            p[a] += steps[i][0];
            p[b] += steps[i][1];
            double[] screen = projector.project(p[0], p[1], p[2]);
            if (screen == null) {
                return; // atrás da câmera
            }
            corners[i] = new double[]{screen[0] - region.left, screen[1] - region.top};
        }
        fillQuad(region.mask, region.w, region.h, corners);
    }

    // Preenche um quadrilátero convexo: cada pixel cujo centro fica do mesmo lado das 4 arestas.
    private static void fillQuad(boolean[] mask, int width, int height, double[][] q) {
        double minX = Math.min(Math.min(q[0][0], q[1][0]), Math.min(q[2][0], q[3][0]));
        double maxX = Math.max(Math.max(q[0][0], q[1][0]), Math.max(q[2][0], q[3][0]));
        double minY = Math.min(Math.min(q[0][1], q[1][1]), Math.min(q[2][1], q[3][1]));
        double maxY = Math.max(Math.max(q[0][1], q[1][1]), Math.max(q[2][1], q[3][1]));
        int x0 = Math.max(0, (int) Math.floor(minX));
        int x1 = Math.min(width - 1, (int) Math.ceil(maxX));
        int y0 = Math.max(0, (int) Math.floor(minY));
        int y1 = Math.min(height - 1, (int) Math.ceil(maxY));
        for (int py = y0; py <= y1; py++) {
            for (int px = x0; px <= x1; px++) {
                if (mask[py * width + px]) {
                    continue;
                }
                double sx = px + 0.5;
                double sy = py + 0.5;
                boolean positive = false;
                boolean negative = false;
                for (int i = 0; i < 4; i++) {
                    double[] p1 = q[i];
                    double[] p2 = q[(i + 1) % 4];
                    double cross = (p2[0] - p1[0]) * (sy - p1[1]) - (p2[1] - p1[1]) * (sx - p1[0]);
                    positive |= cross > 0;
                    negative |= cross < 0;
                }
                if (!(positive && negative)) {
                    mask[py * width + px] = true;
                }
            }
        }
    }

    // Leva um ponto do mundo para a tela (em pixels da janela), com a mesma câmera e lente da visão.
    private static final class Projector {
        final double camX;
        final double camY;
        final double camZ;
        private final int width;
        private final int height;
        private final Vector3fc forward;
        private final Vector3fc up;
        private final Vector3fc left;
        private final double tanV;
        private final double tanH;

        Projector(Camera camera, int width, int height, double fov) {
            Vec3 pos = camera.position();
            this.camX = pos.x;
            this.camY = pos.y;
            this.camZ = pos.z;
            this.width = width;
            this.height = height;
            this.forward = camera.forwardVector();
            this.up = camera.upVector();
            this.left = camera.leftVector();
            this.tanV = Math.tan(Math.toRadians(fov / 2.0));
            this.tanH = tanV * width / height;
        }

        // {x, y} na tela, ou null se o ponto está atrás da câmera.
        double @Nullable [] project(double x, double y, double z) {
            double dx = x - camX;
            double dy = y - camY;
            double dz = z - camZ;
            double depth = dx * forward.x() + dy * forward.y() + dz * forward.z();
            if (depth < 0.05) {
                return null;
            }
            double right = -(dx * left.x() + dy * left.y() + dz * left.z());
            double upward = dx * up.x() + dy * up.y() + dz * up.z();
            return new double[]{
                    (right / (depth * tanH) + 1.0) / 2.0 * width,
                    (1.0 - upward / (depth * tanV)) / 2.0 * height};
        }
    }
}
