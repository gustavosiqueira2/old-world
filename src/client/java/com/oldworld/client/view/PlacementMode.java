package com.oldworld.client.view;

import com.oldworld.network.BlueprintCatalogPayload;
import com.oldworld.network.CheckPlacementPayload;
import com.oldworld.network.PlacementResultPayload;
import com.oldworld.network.VillageBuildingsPayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

// MODO POSICIONAR (H6.3): depois de clicar numa planta do menu de construção, um FANTASMA do prédio
// segue o mouse no chão. Branco = pode construir ali (o normal, pedido do usuário); vermelho = não pode,
// com o motivo perto do mouse.
//
// Quem decide se pode é o SERVIDOR, com as mesmas regras que a vila usa para escolher terreno sozinha
// (SiteFinder.checkSpot):
//   o mouse muda de bloco -> CheckPlacementPayload -> PlacementResultPayload (fantasma + motivo)
// Assim o cliente nunca precisa copiar as regras, e o clique de confirmação é conferido de novo lá.
//
// Clique esquerdo confirma; clique direito ou ESC cancela e volta para o painel de construção.
//
// VARIAÇÕES (as casas): o botão "Casa" é um GRUPO de plantas. Ao começar, o cliente sorteia uma SEMENTE e a
// manda em todo pedido; com ela o servidor escolhe a casa de cada lote (sempre a mesma para o mesmo lote).
// Assim o fantasma já mostra a casa sorteada, e arrastando cada lote novo ganha a sua.
public final class PlacementMode {
    private PlacementMode() {
    }

    private static final int OK_COLOR = 0xFFFFFF; // branco: poder colocar é o normal, só o "não pode" chama atenção
    private static final int BAD_COLOR = 0xFF5555;
    private static final int WAITING_COLOR = 0xFFFFFF;

    // A planta sendo posicionada (null = modo desligado), de qual vila, e o tamanho dela (para o mouse
    // ficar no MEIO do prédio, não no canto).
    @Nullable
    private static String blueprintId;
    private static int villageId = -1;
    private static int sizeX;
    private static int sizeZ;
    private static boolean modular;
    // A semente do sorteio das variações (nova a cada vez que o jogador escolhe a planta no menu).
    private static long seed;
    // O último canto perguntado ao servidor (MIN_VALUE = nenhum ainda). Arrastando, é o canto ATUAL.
    private static int askedX = Integer.MIN_VALUE;
    private static int askedZ = Integer.MIN_VALUE;
    // ARRASTE (segurar o esquerdo): o canto onde ele começou, ou null sem arrastar. A área vai desse canto
    // até o atual, e o servidor enche com quantas construções couberem.
    private static int @Nullable [] dragStart;
    // Planta que é PARTE de outra (o campo da fazenda): o canto do prédio principal, "x,y,z"; "" = nenhum.
    private static String link = "";
    // A última resposta do servidor para esta planta (null = esperando a primeira).
    @Nullable
    private static PlacementResultPayload result;

    public static void initialize() {
        ClientPlayNetworking.registerGlobalReceiver(PlacementResultPayload.TYPE, (payload, context) -> {
            String current = blueprintId;
            if (current == null || payload.villageId() != villageId || !payload.blueprintId().equals(current)) {
                return; // resposta velha (o jogador já cancelou ou trocou de planta)
            }
            result = payload;
            if (payload.confirm() && payload.placed() > 0) {
                // Lugar aceito: o servidor criou a obra ali (H6.4). Sai do modo posicionar (o grupo da barra de
                // construção continua aberto) e pede as construções de novo, para o fantasma da obra aparecer na hora.
                int village = villageId;
                stop();
                BuildingHighlight.refresh(village);
            }
        });
        ClientPlayConnectionEvents.DISCONNECT.register((listener, client) -> stop());
    }

    // Começa a posicionar um CAMPO ligado a um prédio (o botão de trigo do painel da fazenda).
    // O campo não está no menu: monta uma "entrada" só com o que o modo precisa (id e tamanho).
    // A barra de construção continua como estava (o grupo aberto fica aberto), igual às outras plantas.
    public static void startLinked(int village, String blueprintId, int sizeX, int sizeZ, String mainLink) {
        RoadMode.stop();
        start(village, new BlueprintCatalogPayload.Entry(blueprintId, "work", sizeX, 1, sizeZ, 0, true, ""));
        link = mainLink;
    }

    // Ligado a qual prédio (para os testes): "x,y,z" ou "".
    public static String link() {
        return link;
    }

    // Começa a posicionar uma planta do menu (só as que a vila pode ter).
    public static void start(int village, BlueprintCatalogPayload.Entry entry) {
        link = "";
        blueprintId = entry.id();
        villageId = village;
        sizeX = entry.sizeX();
        sizeZ = entry.sizeZ();
        modular = entry.modular();
        seed = java.util.concurrent.ThreadLocalRandom.current().nextLong();
        askedX = Integer.MIN_VALUE;
        askedZ = Integer.MIN_VALUE;
        dragStart = null;
        result = null;
    }

    public static void stop() {
        blueprintId = null;
        dragStart = null;
        villageId = -1;
        result = null;
    }

    public static boolean active() {
        return blueprintId != null;
    }

    @Nullable
    public static String blueprintId() {
        return blueprintId;
    }

    // A última resposta do servidor (ou null). Público para os testes.
    @Nullable
    public static PlacementResultPayload result() {
        return result;
    }

    // Clique direito ou ESC: cancela. Devolve true se estava posicionando (o painel volta a aparecer).
    public static boolean cancel() {
        boolean wasActive = active();
        stop();
        return wasActive;
    }

    // Apertou o esquerdo: começa um ARRASTE no canto atual (soltar sem mexer = uma construção só).
    public static void beginDrag() {
        if (blueprintId != null && askedX != Integer.MIN_VALUE) {
            dragStart = new int[]{askedX, askedZ};
        }
    }

    // Arrastando agora?
    public static boolean dragging() {
        return dragStart != null;
    }

    // Soltou o esquerdo (ou clique simples): pede ao servidor para confirmar a área (ou o lugar atual).
    // A resposta (com confirm = true) fecha o modo se alguma obra foi criada; se nenhuma pôde, o fantasma
    // continua vermelho com o motivo.
    public static void confirm() {
        String current = blueprintId;
        int[] start = dragStart;
        dragStart = null;
        if (current != null && askedX != Integer.MIN_VALUE) {
            int startX = start != null ? start[0] : askedX;
            int startZ = start != null ? start[1] : askedZ;
            ClientPlayNetworking.send(new CheckPlacementPayload(villageId, current, startX, startZ, askedX, askedZ, true,
                    link, seed));
        }
    }

    // O retângulo da área no chão {minX, minZ, maxX, maxZ} (max excluso), só enquanto arrasta
    // (o VillageRangeRenderer desenha). null = não está arrastando.
    public static int @Nullable [] dragArea() {
        PlacementResultPayload current = result;
        if (dragStart == null || current == null || current.tiles().size() < 1) {
            return null;
        }
        return new int[]{current.minX(), current.minZ(), current.maxX(), current.maxZ()};
    }

    // A cada quadro: acha o bloco embaixo do mouse e, se o fantasma mudou de lugar, pergunta ao servidor.
    // A água conta (Fluid.ANY), para o fantasma aparecer em cima dela (e ficar vermelho).
    public static void update(double mouseX, double mouseY, int width, int height, double fov) {
        String current = blueprintId;
        if (current == null) {
            return;
        }
        BlockHitResult hit = BuildingHighlight.pick(mouseX, mouseY, width, height, fov, ClipContext.Fluid.ANY);
        if (hit == null) {
            return; // mouse no céu: o fantasma fica onde estava
        }
        BlockPos pos = hit.getBlockPos();
        int cornerX = pos.getX() - sizeX / 2;
        int cornerZ = pos.getZ() - sizeZ / 2;
        if (modular) {
            int[] snapped = snap(cornerX, cornerZ, sizeX, sizeZ, modularNeighbors());
            cornerX = snapped[0];
            cornerZ = snapped[1];
        }
        if (cornerX != askedX || cornerZ != askedZ) {
            askedX = cornerX;
            askedZ = cornerZ;
            int[] start = dragStart;
            ClientPlayNetworking.send(start == null
                    ? new CheckPlacementPayload(villageId, current, cornerX, cornerZ, cornerX, cornerZ, false, link, seed)
                    : new CheckPlacementPayload(villageId, current, start[0], start[1], cornerX, cornerZ, false, link, seed));
        }
    }

    // Quanto o fantasma de um lote modular "pula" para encostar no vizinho (em blocos).
    public static final int SNAP_DISTANCE = 2;

    // Os lotes modulares da vila (prédios e obras), como {x, z, largura, profundidade}.
    private static List<int[]> modularNeighbors() {
        Set<String> modularIds = new HashSet<>();
        // As construções guardam a variação ("oldworld:e_house_4"), então entram todas as variações do botão.
        BlueprintCatalog.all().stream().filter(BlueprintCatalogPayload.Entry::modular)
                .forEach(entry -> modularIds.addAll(entry.variants()));
        List<int[]> neighbors = new ArrayList<>();
        for (VillageBuildingsPayload.Shape shape : BuildingHighlight.shapes()) {
            if (modularIds.contains(shape.blueprintId())) {
                neighbors.add(new int[]{shape.x(), shape.z(), shape.sizeX(), shape.sizeZ()});
            }
        }
        return neighbors;
    }

    // ÍMÃ dos lotes modulares: se o canto (x, z) está a até SNAP_DISTANCE blocos de ENCOSTAR num vizinho
    // (lado com lado) ou de ALINHAR com ele (mesma linha), puxa para lá. Cada eixo é ajustado sozinho,
    // então o fantasma encaixa encostado E alinhado, como uma rua de casas. Longe de todos, não muda.
    // Devolve {x, z}. Público para os testes.
    public static int[] snap(int x, int z, int width, int depth, List<int[]> neighbors) {
        int bestX = x;
        int bestZ = z;
        int distX = SNAP_DISTANCE + 1;
        int distZ = SNAP_DISTANCE + 1;
        for (int[] n : neighbors) {
            int nx = n[0];
            int nz = n[1];
            int nw = n[2];
            int nd = n[3];
            // Só vizinhos perto (o lote, aumentado do ímã, encosta no fantasma).
            boolean near = x < nx + nw + SNAP_DISTANCE && nx - SNAP_DISTANCE < x + width
                    && z < nz + nd + SNAP_DISTANCE && nz - SNAP_DISTANCE < z + depth;
            if (!near) {
                continue;
            }
            // Em x: encostar do lado direito, do esquerdo, alinhar a borda esquerda ou a direita.
            for (int candidate : new int[]{nx + nw, nx - width, nx, nx + nw - width}) {
                if (Math.abs(candidate - x) < distX) {
                    distX = Math.abs(candidate - x);
                    bestX = candidate;
                }
            }
            for (int candidate : new int[]{nz + nd, nz - depth, nz, nz + nd - depth}) {
                if (Math.abs(candidate - z) < distZ) {
                    distZ = Math.abs(candidate - z);
                    bestZ = candidate;
                }
            }
        }
        return new int[]{bestX, bestZ};
    }

    // O fantasma (por cima do mundo) e, perto do mouse, "Clique para construir aqui" ou o motivo.
    public static void extract(GuiGraphicsExtractor graphics, Font font, int mouseX, int mouseY, double fov) {
        PlacementResultPayload current = result;
        if (blueprintId == null) {
            return;
        }
        Component text;
        int color;
        if (current == null) {
            text = Component.translatable("screen.oldworld.placement.waiting");
            color = WAITING_COLOR;
        } else if (current.tiles().size() > 1) {
            // ÁREA: quantas vão ser construídas e quantas não cabem (os fantasmas 3D mostram cada uma).
            int ok = current.okCount();
            int skipped = current.tiles().size() - ok;
            color = ok > 0 ? OK_COLOR : BAD_COLOR;
            text = ok == 0 ? Component.translatable("screen.oldworld.placement.problem." + current.problem())
                    : skipped == 0 ? Component.translatable("screen.oldworld.placement.area", ok)
                    : Component.translatable("screen.oldworld.placement.area_skipped", ok, skipped);
        } else {
            boolean ok = current.ok();
            color = ok ? OK_COLOR : BAD_COLOR;
            BuildingHighlight.extractGhost(graphics, current.shape(), fov, color);
            text = ok ? Component.translatable("screen.oldworld.placement.ok")
                    : Component.translatable("screen.oldworld.placement.problem." + current.problem());
        }
        // Texto com um fundo escuro, um pouco abaixo e à direita do mouse (para não ficar embaixo dele).
        int x = mouseX + 12;
        int y = mouseY + 10;
        int textWidth = font.width(text);
        graphics.nextStratum();
        graphics.fill(x - 3, y - 3, x + textWidth + 3, y + 11, 0xC0101010);
        graphics.text(font, text, x, y, 0xFF000000 | color);
    }
}
