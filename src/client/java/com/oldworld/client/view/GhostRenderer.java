package com.oldworld.client.view;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.QuadInstance;
import com.oldworld.network.BuildingReachPayload;
import com.oldworld.network.PlacementResultPayload;
import com.oldworld.network.RoadResultPayload;
import com.oldworld.network.VillageBuildingsPayload;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

// FANTASMAS de construção na visão da vila: os blocos da planta desenhados com a textura de verdade,
// mas quase invisíveis (dá para ver o terreno através deles).
//  - H6.3: a planta que o jogador está posicionando (segue o mouse; avermelhada onde não pode).
//  - H6.4: cada OBRA da vila, até ficar pronta: só os blocos que ainda faltam. Quando o construtor
//    coloca um bloco, o de verdade aparece no lugar e o fantasma daquele bloco some.
//
// Como desenha: no evento COLLECT_SUBMITS (a fase do 26.x em que entidades e blocos "entregam" o que
// querem desenhar), pega o MODELO de cada bloco (o mesmo do jogo) e manda os quads dele com uma cor
// de alfa baixo, no tipo de desenho translúcido dos blocos em movimento (o do pistão).
public final class GhostRenderer {
    private GhostRenderer() {
    }

    // Opacidade dos blocos-fantasma (0 = invisível, 255 = normal). "Quase invisíveis".
    private static final int ALPHA = 0x55;
    // Opacidade do "tapete" que mostra a área arrastada no chão.
    private static final int AREA_ALPHA = 0x80;
    private static final int WHITE = 0xFFFFFF;
    private static final int RED = 0xFF5050;
    // Luz cheia: o fantasma não fica escuro à noite nem embaixo de outra coisa.
    private static final int FULL_BRIGHT = 0xF000F0;
    // Encolhe um tiquinho cada bloco: o fantasma que coincide com um bloco do mundo (o piso no lugar da
    // grama) não "pisca" brigando com ele na mesma posição.
    private static final float SHRINK = 0.998f;

    // As partes do modelo de cada bloco (guardadas: o modelo de um estado não muda enquanto o jogo roda).
    private static final Map<BlockState, List<BlockStateModelPart>> PARTS = new HashMap<>();
    // Quantos blocos-fantasma foram desenhados no último quadro (para os testes).
    private static volatile int lastCount;
    private static int counting;

    public static void initialize() {
        LevelRenderEvents.COLLECT_SUBMITS.register(GhostRenderer::collect);
    }

    // Quantos blocos-fantasma apareceram no último quadro. Público para os testes.
    public static int ghostBlocks() {
        return lastCount;
    }

    private static void collect(LevelRenderContext context) {
        counting = 0;
        try {
            collectGhosts(context);
        } finally {
            lastCount = counting;
        }
    }

    private static void collectGhosts(LevelRenderContext context) {
        if (IsometricViewScreen.active() == null) {
            shownReach = null; // fechou a visão: a linha de alcance não fica "pendurada" para a próxima vez
            reachFade = 0;
            return; // fantasmas só na visão da vila
        }
        Minecraft client = Minecraft.getInstance();
        ClientLevel level = client.level;
        if (level == null) {
            return;
        }
        Vec3 camera = context.levelState().cameraRenderState.pos;
        // H6.4: as obras da vila, só os blocos que faltam.
        for (VillageBuildingsPayload.Shape shape : BuildingHighlight.shapes()) {
            if (shape.hasStates()) {
                submitShape(context, level, camera, shape, WHITE, true);
            }
        }
        // H6.3: a planta sendo posicionada, inteira (branca onde pode, vermelha onde não pode).
        // Arrastando uma área: uma por construção que cabe na área.
        PlacementResultPayload placing = PlacementMode.active() ? PlacementMode.result() : null;
        if (placing != null) {
            for (PlacementResultPayload.Tile tile : placing.tiles()) {
                if (tile.shape().hasStates()) {
                    submitShape(context, level, camera, tile.shape(), tile.ok() ? WHITE : RED, false);
                }
            }
        }
        // A ÁREA arrastada: a BORDA dela no chão, um "tapete" branco translúcido em cada bloco da beirada.
        int[] area = PlacementMode.active() ? PlacementMode.dragArea() : null;
        if (area != null) {
            submitArea(context, level, camera, area, true, WHITE);
        }
        // ALCANCE da construção selecionada (o mercado): a linha pelas ruas.
        BuildingReachPayload reach = fadeReach(BuildingInfoPanel.reach());
        if (reach != null) {
            submitReach(context, level, camera, reach, (int) Math.round(REACH_ALPHA * reachFade));
        }
        // RUA sendo arrastada: o chão inteiro dela pintado (branco = pode, vermelho = não pode).
        RoadResultPayload road = RoadMode.preview();
        if (road != null) {
            submitArea(context, level, camera, new int[]{road.minX(), road.minZ(), road.maxX(), road.maxZ()}, false,
                    road.ok() ? WHITE : RED);
        }
    }

    // A borda da área no chão: um tapete branco (o modelo do tapete, fininho) em cima do bloco de chão de
    // cada coluna da BEIRADA da área, na altura do terreno (o meio fica com o chão normal, pedido do
    // usuário). Não entra na conta de ghostBlocks (só os prédios).
    // edgeOnly = só a beirada (área de construções); false = a área inteira (o chão de uma rua).
    private static void submitArea(LevelRenderContext context, ClientLevel level, Vec3 camera, int[] area,
                                   boolean edgeOnly, int rgb) {
        Map<BlockPos, BlockState> carpets = new HashMap<>();
        BlockState carpet = Blocks.CARPET.white().defaultBlockState();
        for (int x = area[0]; x < area[2]; x++) {
            for (int z = area[1]; z < area[3]; z++) {
                boolean edge = x == area[0] || x == area[2] - 1 || z == area[1] || z == area[3] - 1;
                if (edgeOnly && !edge) {
                    continue;
                }
                BlockPos column = new BlockPos(x, 0, z);
                if (!level.isLoaded(column)) {
                    continue;
                }
                int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
                carpets.put(new BlockPos(x, y, z), carpet);
            }
        }
        submitGhosts(context, level, camera, carpets, rgb, AREA_ALPHA);
    }

    // Opacidade da linha de alcance (bem visível em cima da rua).
    private static final int REACH_ALPHA = 0xC0;

    // ALCANCE (pedido do usuário, parecido com as linhas do gráfico do GitKraken): uma linha de "tapetes" pela
    // linha do meio das ruas, saindo da rua do prédio e seguindo as ligações. A cor vai de VERDE (na porta)
    // para AMARELO (meio do alcance) e chega no VERMELHO no último bloco que ainda recebe o efeito.
    // A linha APARECE e SOME devagar (pedido do usuário): a opacidade sobe de 0 até o normal ao selecionar
    // e desce até 0 ao tirar a seleção. Enquanto some, continua desenhando a ÚLTIMA linha recebida.
    private static final double REACH_FADE_SECONDS = 0.35;
    @Nullable
    private static BuildingReachPayload shownReach;
    // 0 = invisível, 1 = opacidade normal.
    private static double reachFade;
    private static long lastFadeNanos;

    // Avança a animação (pelo relógio de verdade, não pelos ticks: os testes aceleram os ticks)
    // e diz qual linha desenhar agora (ou null).
    @Nullable
    private static BuildingReachPayload fadeReach(@Nullable BuildingReachPayload target) {
        long now = System.nanoTime();
        double step = lastFadeNanos == 0 ? 0 : (now - lastFadeNanos) / 1e9 / REACH_FADE_SECONDS;
        lastFadeNanos = now;
        if (target != null) {
            if (shownReach != null && (shownReach.buildingId() != target.buildingId() || shownReach.site() != target.site())) {
                reachFade = 0; // outro prédio: a linha nova começa a aparecer do zero
            }
            shownReach = target; // a mais nova (o servidor manda de novo a cada segundo)
            reachFade = Math.min(1, reachFade + step);
        } else {
            reachFade = Math.max(0, reachFade - step);
            if (reachFade == 0) {
                shownReach = null;
            }
        }
        return shownReach;
    }

    // A linha de alcance desenhada agora (também enquanto some), ou null. O ReachMarkers usa para os "+".
    @Nullable
    public static BuildingReachPayload shownReach() {
        return shownReach;
    }

    // Opacidade atual da linha de alcance (0 a 1). Público para os testes.
    public static double reachFade() {
        return reachFade;
    }

    private static void submitReach(LevelRenderContext context, ClientLevel level, Vec3 camera,
                                    BuildingReachPayload reach, int alpha) {
        if (alpha <= 0) {
            return;
        }
        BlockState carpet = Blocks.CARPET.white().defaultBlockState();
        // Um grupo por distância (cada distância tem a sua cor).
        Map<Integer, Map<BlockPos, BlockState>> byDistance = new HashMap<>();
        for (BuildingReachPayload.Cell cell : reach.cells()) {
            if (!level.isLoaded(new BlockPos(cell.x(), 0, cell.z()))) {
                continue;
            }
            int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, cell.x(), cell.z());
            byDistance.computeIfAbsent(cell.distance(), d -> new HashMap<>()).put(new BlockPos(cell.x(), y, cell.z()), carpet);
        }
        byDistance.forEach((distance, carpets) ->
                submitGhosts(context, level, camera, carpets, reachColor(distance, reach.reach()), alpha));
    }

    // A cor da linha numa distância: verde -> amarelo (metade) -> vermelho (no alcance). 0xRRGGBB.
    public static int reachColor(int distance, int reach) {
        double t = reach <= 0 ? 1 : Math.clamp((double) distance / reach, 0, 1);
        int green = 0x30E040;
        int yellow = 0xFFE030;
        int red = 0xFF3030;
        return t < 0.5 ? mix(green, yellow, t * 2) : mix(yellow, red, (t - 0.5) * 2);
    }

    private static int mix(int a, int b, double t) {
        int r = (int) Math.round(((a >> 16) & 0xFF) + (((b >> 16) & 0xFF) - ((a >> 16) & 0xFF)) * t);
        int g = (int) Math.round(((a >> 8) & 0xFF) + (((b >> 8) & 0xFF) - ((a >> 8) & 0xFF)) * t);
        int bl = (int) Math.round((a & 0xFF) + ((b & 0xFF) - (a & 0xFF)) * t);
        return (r << 16) | (g << 8) | bl;
    }

    // onlyMissing = true: pula os blocos que o mundo já tem (obra pela metade).
    private static void submitShape(LevelRenderContext context, ClientLevel level, Vec3 camera,
                                    VillageBuildingsPayload.Shape shape, int rgb, boolean onlyMissing) {
        // Os blocos da planta por posição (para saber se o vizinho de um bloco também é fantasma).
        Map<BlockPos, BlockState> ghosts = new HashMap<>();
        int next = 0;
        for (int dy = 0; dy < shape.sizeY(); dy++) {
            for (int dz = 0; dz < shape.sizeZ(); dz++) {
                for (int dx = 0; dx < shape.sizeX(); dx++) {
                    if (!shape.isSolid(dx, dy, dz)) {
                        continue;
                    }
                    // states está na ordem dos bits (x, depois z, depois y), a mesma deste laço.
                    BlockState state = next < shape.states().size() ? shape.states().get(next) : null;
                    next++;
                    if (state == null) {
                        continue;
                    }
                    BlockPos pos = new BlockPos(shape.x() + dx, shape.y() + dy, shape.z() + dz);
                    if (onlyMissing && level.getBlockState(pos).is(state.getBlock())) {
                        continue; // já construído: o bloco de verdade está no lugar
                    }
                    ghosts.put(pos, state);
                }
            }
        }
        counting += ghosts.size();
        submitGhosts(context, level, camera, ghosts, rgb, ALPHA);
    }

    // Desenha os blocos-fantasma (bloco -> estado) com a cor e a opacidade dadas.
    private static void submitGhosts(LevelRenderContext context, ClientLevel level, Vec3 camera,
                                     Map<BlockPos, BlockState> ghosts, int rgb, int alpha) {
        if (ghosts.isEmpty()) {
            return;
        }
        RenderType type = RenderTypes.translucentMovingBlock();
        int color = (alpha << 24) | rgb;
        PoseStack pose = context.poseStack();
        ghosts.forEach((pos, state) -> {
            List<BakedQuad> quads = visibleQuads(level, ghosts, pos, state);
            if (quads.isEmpty()) {
                return;
            }
            pose.pushPose();
            // Posição relativa à câmera (o mundo é desenhado com a câmera na origem).
            pose.translate(pos.getX() - camera.x + 0.5, pos.getY() - camera.y + 0.5, pos.getZ() - camera.z + 0.5);
            pose.scale(SHRINK, SHRINK, SHRINK);
            pose.translate(-0.5, -0.5, -0.5);
            context.submitNodeCollector().submitCustomGeometry(pose, type, (posePart, consumer) -> {
                QuadInstance instance = new QuadInstance();
                instance.setColor(color);
                instance.setLightCoords(FULL_BRIGHT);
                instance.setOverlayCoords(OverlayTexture.NO_OVERLAY);
                for (BakedQuad quad : quads) {
                    consumer.putBakedQuad(posePart, quad, instance);
                }
            });
            pose.popPose();
        });
    }

    // Os quads do bloco que aparecem: as faces encostadas num bloco sólido (do fantasma ou do mundo)
    // ficam escondidas e não são desenhadas (senão as camadas translúcidas se somam e escurecem).
    private static List<BakedQuad> visibleQuads(ClientLevel level, Map<BlockPos, BlockState> ghosts,
                                                BlockPos pos, BlockState state) {
        List<BakedQuad> quads = new ArrayList<>();
        for (BlockStateModelPart part : partsOf(state)) {
            quads.addAll(part.getQuads(null)); // faces que não dependem de vizinho
            for (Direction direction : Direction.values()) {
                BlockPos neighbor = pos.relative(direction);
                BlockState other = ghosts.get(neighbor);
                if (other == null) {
                    other = level.getBlockState(neighbor);
                }
                if (!other.isSolidRender()) {
                    quads.addAll(part.getQuads(direction));
                }
            }
        }
        return quads;
    }

    private static List<BlockStateModelPart> partsOf(BlockState state) {
        return PARTS.computeIfAbsent(state, s -> {
            List<BlockStateModelPart> parts = new ArrayList<>();
            // Semente fixa: blocos com variações aleatórias (grama, pedra) escolhem sempre a mesma.
            Minecraft.getInstance().getModelManager().getBlockStateModelSet().get(s)
                    .collectParts(RandomSource.create(42L), parts);
            return parts;
        });
    }
}
