package com.oldworld.client.view;

import com.oldworld.network.PlaceRoadPayload;
import com.oldworld.network.RoadResultPayload;
import com.oldworld.network.SurroundRoadPayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import org.jspecify.annotations.Nullable;

// MODO RUA na visão da vila (botão Ruas): segura o esquerdo onde a rua começa, arrasta e solta.
// A rua é sempre RETA (o servidor escolhe o eixo em que o mouse andou mais) e fica pronta na hora.
// Enquanto arrasta, o chão da rua aparece pintado (branco = pode, vermelho = não pode). Sem arrastar,
// mostra só o bloco embaixo do mouse. Continua no modo depois de fazer uma rua (para fazer outra);
// clique direito, ESC ou o botão de novo saem.
public final class RoadMode {
    private RoadMode() {
    }

    private static final int OK_COLOR = 0xFFFFFF;
    private static final int BAD_COLOR = 0xFF5555;

    private static boolean active;
    private static int villageId = -1;
    // O bloco embaixo do mouse por último (MIN_VALUE = nenhum) e onde o arraste começou (null = sem arrastar).
    private static int hoverX = Integer.MIN_VALUE;
    private static int hoverZ = Integer.MIN_VALUE;
    private static int @Nullable [] dragStart;
    // O mouse está em cima de uma construção (prédio ou obra)? Aí o texto vira "duplo clique para cercar".
    private static boolean overBuilding;
    // A última resposta do servidor (a rua já reta, ou o motivo de não poder).
    @Nullable
    private static RoadResultPayload result;

    public static void initialize() {
        ClientPlayNetworking.registerGlobalReceiver(RoadResultPayload.TYPE, (payload, context) -> {
            if (!active || payload.villageId() != villageId) {
                return; // resposta velha
            }
            // Rua feita: limpa a prévia (continua no modo, para fazer outra).
            result = payload.confirm() && payload.placed() ? null : payload;
        });
        ClientPlayConnectionEvents.DISCONNECT.register((listener, client) -> stop());
    }

    // Botão Ruas: entra ou sai do modo.
    public static void toggle(int village) {
        if (active) {
            stop();
            return;
        }
        PlacementMode.stop(); // (o grupo da barra de construção continua aberto: a rua está nele)
        active = true;
        villageId = village;
        hoverX = hoverZ = Integer.MIN_VALUE;
        dragStart = null;
        result = null;
    }

    public static void stop() {
        active = false;
        villageId = -1;
        dragStart = null;
        result = null;
    }

    public static boolean active() {
        return active;
    }

    // Clique direito ou ESC: sai do modo. Devolve true se estava nele.
    public static boolean cancel() {
        boolean was = active;
        stop();
        return was;
    }

    // Apertou o esquerdo: a rua começa no bloco embaixo do mouse.
    public static void beginDrag() {
        if (active && hoverX != Integer.MIN_VALUE) {
            dragStart = new int[]{hoverX, hoverZ};
            send(false);
        }
    }

    public static boolean dragging() {
        return dragStart != null;
    }

    // Soltou o esquerdo: pede para fazer a rua.
    public static void confirm() {
        if (dragStart != null) {
            send(true);
        }
        dragStart = null;
    }

    // A rua sendo arrastada {minX, minZ, maxX, maxZ} (max excluso) e se pode; null sem prévia.
    @Nullable
    public static RoadResultPayload preview() {
        return active && dragStart != null ? result : null;
    }

    // Última resposta (para os testes).
    @Nullable
    public static RoadResultPayload result() {
        return result;
    }

    // A cada quadro: o bloco embaixo do mouse; arrastando, pergunta ao servidor quando ele muda.
    public static void update(double mouseX, double mouseY, int width, int height, double fov) {
        if (!active) {
            return;
        }
        BlockHitResult hit = BuildingHighlight.pick(mouseX, mouseY, width, height, fov, ClipContext.Fluid.ANY);
        if (hit == null) {
            return;
        }
        BlockPos pos = hit.getBlockPos();
        overBuilding = BuildingHighlight.shapes().stream().anyMatch(shape -> !shape.road() && pos.getX() >= shape.x()
                && pos.getX() < shape.x() + shape.sizeX() && pos.getZ() >= shape.z() && pos.getZ() < shape.z() + shape.sizeZ());
        if (pos.getX() != hoverX || pos.getZ() != hoverZ) {
            hoverX = pos.getX();
            hoverZ = pos.getZ();
            if (dragStart != null) {
                send(false);
            }
        }
    }

    private static void send(boolean confirm) {
        int[] start = dragStart;
        if (start == null || hoverX == Integer.MIN_VALUE) {
            return;
        }
        ClientPlayNetworking.send(new PlaceRoadPayload(villageId, start[0], start[1], hoverX, hoverZ, confirm));
    }

    // Em cima de uma construção (sem arrastar)? Público para a tela e os testes.
    public static boolean overBuilding() {
        return active && dragStart == null && overBuilding;
    }

    // Duplo clique em cima de uma construção: pede para cercar ela (e as coladas nela) de rua.
    public static void surround() {
        if (active && hoverX != Integer.MIN_VALUE) {
            dragStart = null;
            ClientPlayNetworking.send(new SurroundRoadPayload(villageId, hoverX, hoverZ));
        }
    }

    // Perto do mouse: "Rua: 12 blocos" ou o motivo de não poder; sem arrastar, a dica de começar
    // (ou, em cima de uma construção, "duplo clique para cercar").
    public static void extract(GuiGraphicsExtractor graphics, Font font, int mouseX, int mouseY) {
        if (!active) {
            return;
        }
        RoadResultPayload current = preview();
        Component text;
        int color;
        if (current == null) {
            text = Component.translatable(overBuilding() ? "screen.oldworld.road.surround" : "screen.oldworld.road.start");
            color = OK_COLOR;
        } else if (current.ok()) {
            text = Component.translatable("screen.oldworld.road.length", current.length());
            color = OK_COLOR;
        } else {
            text = Component.translatable("screen.oldworld.road.problem." + current.problem());
            color = BAD_COLOR;
        }
        int x = mouseX + 12;
        int y = mouseY + 10;
        int textWidth = font.width(text);
        graphics.nextStratum();
        graphics.fill(x - 3, y - 3, x + textWidth + 3, y + 11, 0xC0101010);
        graphics.text(font, text, x, y, 0xFF000000 | color);
    }
}
