package com.oldworld.client.dialogue;

import com.mojang.blaze3d.platform.InputConstants;
import com.oldworld.network.OpenDialoguePayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.util.Util;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

// TELA DE CONVERSA com um NPC (aberta pelo pacote OpenDialoguePayload, ao clicar com o direito no NPC).
//  - o modelo do NPC aparece grande, no meio da tela, olhando para o jogador;
//  - o mundo atrás fica DESFOCADO (blur) e um pouco mais escuro;
//  - embaixo, ancorado e de lado a lado, fica o "prompt": o nome do NPC e a fala;
//  - Enter ou clique esquerdo no prompt: próxima fala (se houver);
//  - ESC ou o X no canto superior direito do prompt: sai da conversa.
//
// TRANSIÇÃO (só ao abrir): "progress" vai de 0 a 1 em FADE_MS; o raio do blur e o escurecido acompanham.
// O modelo e o prompt ficam parados no lugar. Ao fechar, a tela sai na hora.
// Usa o relógio de verdade (milissegundos), não os ticks do jogo, para ser suave em qualquer FPS.
public class DialogueScreen extends Screen {

    // Duração da transição de abrir.
    private static final long FADE_MS = 350;
    // Escurecido máximo atrás do NPC (0 a 255).
    private static final int MAX_DIM = 0x60;
    // Cores do prompt.
    private static final int PROMPT_COLOR = 0xE0101418;
    private static final int BORDER_COLOR = 0xFFC8A060;
    private static final int NAME_COLOR = 0xFFE8C070;
    private static final int TEXT_COLOR = 0xFFFFFFFF;
    private static final int HINT_COLOR = 0xFF9A9A9A;
    private static final int PADDING = 10;
    private static final int CLOSE_SIZE = 12;
    // ENQUADRAMENTO "DE FILME" (regra dos terços):
    //  - o NPC fica na linha do TERÇO DIREITO da tela (NPC_X = 2/3 da largura);
    //  - os OLHOS ficam na linha do TERÇO DE CIMA (o topo da cabeça em HEAD_TOP, um pouco acima de 1/3);
    //  - o corpo vira em "3/4" para o centro da tela (BODY_TURN): dá volume e direção, e ele olha para o
    //    espaço vazio da tela ("espaço do olhar"), não para a borda;
    //  - a cabeça vira MENOS que o corpo (HEAD_TURN): ele olha quase para a câmera, um pouco ao lado,
    //    como nos diálogos de cinema (olhar direto na lente parece apresentador de TV);
    //  - câmera na altura dos olhos (sem inclinar): neutra, nem imponente (de baixo) nem pequeno (de cima).
    // Ângulos em graus; positivo = virado para a ESQUERDA da tela (o centro, já que ele está à direita).
    private static final float NPC_X = 2.4f / 3f;
    private static final float BODY_TURN = 25f;
    private static final float HEAD_TURN = 12f;
    // Quanto o mouse ainda puxa o olhar (em graus, para cada lado): de leve, só para parecer vivo.
    private static final float LOOK_FOLLOW = 8f;
    // ENQUADRAMENTO DO NPC, sempre em FRAÇÕES DA ALTURA DA TELA (nunca em pixels fixos): assim ele fica
    // do mesmo tamanho e no mesmo lugar em qualquer janela e escala de GUI.
    // Tamanho: quanto da altura da tela vale 1 bloco do corpo. 0.40 = 1 bloco ocupa 40% da altura
    // (a cabeça, que tem meio bloco, ocupa uns 20%). Maior = mais zoom.
    private static final float MODEL_SIZE = 0.40f;
    // Onde fica o topo da cabeça: 0.22 = a 22% da altura, a partir do topo da tela. Maior = NPC mais baixo.
    // Com 0.22 os olhos caem na linha do terço de cima (1/3 da altura).
    private static final float HEAD_TOP = 0.22f;
    // Distância (em blocos) do topo da cabeça até o MEIO do corpo, que é o ponto que o jogo põe no meio
    // da caixa (medido nos prints do teste).
    private static final float HEAD_ABOVE_CENTER = 1.12f;
    // Força do blur numa janela de 480 pixels de altura. O raio do blur é medido em pixels de VERDADE da
    // janela: o mesmo raio numa tela 1080p fica bem mais fraco. Por isso o raio cresce com a janela.
    private static final float BLUR_STRENGTH = 10f;

    private final int entityId;
    private final List<Component> lines = new ArrayList<>();
    private int index;

    // Relógio da transição de ABRIR (fechar é na hora, sem animação).
    private final long openedAt = Util.getMillis();

    public DialogueScreen(OpenDialoguePayload payload) {
        super(Component.translatable("screen.oldworld.dialogue"));
        this.entityId = payload.entityId();
        for (String key : payload.lines()) {
            lines.add(Component.translatable(key));
        }
    }

    // A tela de conversa aberta agora (ou null). Usado pelos testes.
    public static DialogueScreen active() {
        return Minecraft.getInstance().gui.screen() instanceof DialogueScreen screen ? screen : null;
    }

    // ---------- transição ----------

    // 0 = invisível, 1 = tudo no lugar.
    public float progress() {
        return Math.min(1f, (Util.getMillis() - openedAt) / (float) FADE_MS);
    }

    // "Suavizado": começa e termina devagar (smoothstep), em vez de andar sempre na mesma velocidade.
    private float eased() {
        float p = progress();
        return p * p * (3f - 2f * p);
    }

    // Raio do blur agora: vai de 0 até blurTarget() junto com a transição.
    public int blurRadius() {
        return Math.round(blurTarget() * eased());
    }

    // Raio final do blur: BLUR_STRENGTH proporcional à altura da janela (10 em 480 px, ~22 em 1080p).
    // É mais forte que o dos menus do jogo (máximo 10 nas opções), para o NPC se destacar do fundo.
    // Se o jogador DESLIGOU o desfoque nas opções (0), respeitamos: fica só o escurecido.
    public int blurTarget() {
        // Lemos o valor CRU da opção. O getMenuBackgroundBlurriness() NÃO serve: mods como o "Blur" mudam o
        // que ele devolve (multiplicam por uma animação que só liga nas telas que usam o fundo do vanilla),
        // e para a nossa tela ele devolvia 0, como se o desfoque estivesse desligado.
        if (minecraft.options.menuBackgroundBlurriness().get() <= 0) {
            return 0;
        }
        return Math.round(BLUR_STRENGTH * minecraft.getWindow().getHeight() / 480f);
    }

    // ESC (o Screen chama onClose), o X e o clique na última fala: fecha na hora (o padrão do Screen).

    @Override
    public void tick() {
        // O NPC sumiu (morreu, foi descarregado): a conversa acaba.
        if (npc() == null) {
            onClose();
        }
    }

    // A conversa não pausa o jogo (no mundo de um jogador só, pausar congelaria o NPC também).
    @Override
    public boolean isPauseScreen() {
        return false;
    }

    // ---------- falas ----------

    public int index() {
        return index;
    }

    public int lineCount() {
        return lines.size();
    }

    public boolean hasNext() {
        return index + 1 < lines.size();
    }

    // Próxima fala, se tiver. Na última, não faz nada (o Enter para aí; o clique no prompt fecha, veja mouseClicked).
    public void next() {
        if (hasNext()) {
            index++;
        }
    }

    // O NPC desta conversa, achado pelo número que veio do servidor (ou null se não está mais no mundo).
    private LivingEntity npc() {
        if (minecraft.level == null) {
            return null;
        }
        Entity entity = minecraft.level.getEntity(entityId);
        return entity instanceof LivingEntity living && entity.isAlive() ? living : null;
    }

    // ---------- posições (em pixels da GUI) ----------

    // Altura do prompt: um quarto da tela, no mínimo 64.
    private int promptHeight() {
        return Math.max(64, height / 4);
    }

    // Topo do prompt (fixo, ancorado embaixo).
    private int promptTop() {
        return height - promptHeight();
    }

    // Canto do botão X: {x, y}. Público para os testes.
    public int[] closeButton() {
        return new int[]{width - PADDING - CLOSE_SIZE, promptTop() + 6};
    }

    private boolean overClose(double x, double y) {
        int[] corner = closeButton();
        return x >= corner[0] && x < corner[0] + CLOSE_SIZE && y >= corner[1] && y < corner[1] + CLOSE_SIZE;
    }


    // Um ponto no meio do texto do prompt (para os testes clicarem): {x, y}.
    public int[] promptCenter() {
        return new int[]{width / 2, promptTop() + promptHeight() / 2};
    }

    // ---------- entrada ----------

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (event.key() == InputConstants.KEY_RETURN || event.key() == InputConstants.KEY_NUMPADENTER) {
            next();
            return true;
        }
        // ESC: o Screen chama onClose(), que fecha a tela.
        return super.keyPressed(event);
    }

    // event.button(): no 26.3 a numeração é a do SDL (InputConstants.MOUSE_BUTTON_LEFT = 1).
    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (event.button() != InputConstants.MOUSE_BUTTON_LEFT) {
            return false;
        }
        if (overClose(event.x(), event.y())) {
            onClose();
            return true;
        }
        // Clique em QUALQUER lugar da tela: próxima fala; na ÚLTIMA, o clique encerra a conversa.
        if (hasNext()) {
            next();
        } else {
            onClose();
        }
        return true;
    }

    // ---------- desenho ----------

    // Fundo: o mundo desfocado e um pouco escurecido, os dois aumentando junto com a transição.
    // Truque do raio: o blur do jogo lê o raio de optionsRenderState, que é copiado das opções no
    // começo de CADA quadro, antes das telas. Trocando o valor aqui, só este quadro usa o nosso raio,
    // sem mexer nas opções salvas do jogador (e sem precisar de mixin).
    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        int radius = blurRadius();
        if (radius >= 1) {
            minecraft.gameRenderer.gameRenderState().optionsRenderState.menuBackgroundBlurriness = radius;
            graphics.blurBeforeThisStratum();
        }
        int dim = Math.round(MAX_DIM * eased());
        graphics.fill(0, 0, width, height, dim << 24);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        if (eased() <= 0.01f) {
            return;
        }
        extractNpc(graphics, mouseX, mouseY);
        // Camada de cima: o prompt fica POR CIMA do modelo (as pernas do NPC ficam atrás dele).
        graphics.nextStratum();
        extractPrompt(graphics, mouseX, mouseY);
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);
    }

    // O modelo do NPC em visão de BUSTO, no terço direito da tela (veja ENQUADRAMENTO lá em cima).
    // O jogo desenha o MEIO do corpo no meio da caixa e corta o que sai dela. Então:
    //  1) 1 bloco do corpo = MODEL_SIZE da altura da tela;
    //  2) o topo da cabeça fica em HEAD_TOP da altura, e o meio do corpo HEAD_ABOVE_CENTER blocos abaixo dele;
    //  3) a caixa é grande (passa da tela embaixo): a barriga e as pernas ficam atrás do prompt.
    //
    // Não usamos o InventoryScreen.extractEntityInInventoryFollowsMouse do vanilla: ele amarra a cabeça ao
    // corpo (a cabeça gira sempre o dobro do corpo, na direção do mouse). Aqui fazemos o mesmo que ele faz
    // por dentro (copiar a entidade para um "render state" e escrever nele os giros), mas com o corpo e a
    // cabeça separados.
    private void extractNpc(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        LivingEntity npc = npc();
        if (npc == null) {
            return;
        }
        // Tamanho e posição, tudo proporcional à tela. Numa janela muito estreita, também limitamos pela
        // largura (os ombros e braços, 0.8 bloco para cada lado, precisam caber).
        float scale = Math.max(10f, Math.min(height * MODEL_SIZE, width / 1.8f));
        int headTop = Math.round(height * HEAD_TOP);
        int centerX = Math.round(width * NPC_X);
        int bodyCenterY = Math.round(headTop + HEAD_ABOVE_CENTER * scale);
        int halfWidth = Math.round(0.8f * scale);  // ombros e braços (o corpo tem 0.5 bloco para cada lado)
        int halfHeight = Math.round(1.3f * scale); // o corpo inteiro cabe (o que passa da tela some)
        int eyeY = headTop + Math.round(0.25f * scale);

        // O olhar segue o mouse de leve: -1 a 1 conforme o mouse está à esquerda/direita (e acima/abaixo) dos olhos.
        float mouseSide = Mth.clamp((mouseX - centerX) / (width / 2f), -1f, 1f);
        float mouseHeight = Mth.clamp((mouseY - eyeY) / (height / 2f), -1f, 1f);
        float headYaw = HEAD_TURN - mouseSide * LOOK_FOLLOW; // mouse à esquerda = vira mais para a esquerda
        float headPitch = mouseHeight * LOOK_FOLLOW;          // mouse abaixo = olha para baixo

        // "Render state": a cópia dos dados da entidade que o desenho usa. Escrevemos os giros nela
        // (a entidade de verdade, no mundo, não muda).
        EntityRenderState state = minecraft.getEntityRenderDispatcher().getRenderer(npc).createRenderState(npc, 1f);
        state.shadowPieces.clear(); // sem sombra no chão
        state.outlineColor = 0;     // sem contorno (de brilho, por exemplo)
        if (state instanceof LivingEntityRenderState living) {
            living.bodyRot = 180f + BODY_TURN;        // 180 = de frente para a tela
            living.yRot = headYaw - BODY_TURN;        // a cabeça é medida a partir do corpo
            living.xRot = headPitch;
            // Como o vanilla: tamanho "1" (o nosso scale já decide o tamanho na tela).
            living.boundingBoxWidth /= living.scale;
            living.boundingBoxHeight /= living.scale;
            living.scale = 1f;
        }
        // Câmera: o modelo de cabeça para baixo (rotateZ PI) é o jeito do jogo desenhar entidade na GUI;
        // a câmera fica na altura dos olhos (sem inclinar em X).
        Quaternionf camera = new Quaternionf();
        Quaternionf rotation = new Quaternionf().rotateZ((float) Math.PI).mul(camera);
        Vector3f center = new Vector3f(0f, state.boundingBoxHeight / 2f, 0f); // o meio do corpo
        graphics.entity(state, scale, center, rotation, camera,
                centerX - halfWidth, bodyCenterY - halfHeight, centerX + halfWidth, bodyCenterY + halfHeight);
    }

    // O prompt: faixa ancorada embaixo, de lado a lado, com o nome, a fala, a dica e o X.
    private void extractPrompt(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        int top = promptTop();
        graphics.fill(0, top, width, height + promptHeight(), PROMPT_COLOR);
        graphics.fill(0, top, width, top + 1, BORDER_COLOR); // linha dourada no topo

        // Nome do NPC.
        LivingEntity npc = npc();
        Component name = npc != null ? npc.getDisplayName() : Component.empty();
        graphics.text(font, name, PADDING, top + 8, NAME_COLOR);

        // A fala, quebrada em linhas que cabem na largura (deixando espaço do X).
        if (!lines.isEmpty()) {
            int textWidth = width - PADDING * 2 - CLOSE_SIZE;
            int y = top + 8 + font.lineHeight + 6;
            int last = top + promptHeight() - font.lineHeight - 8; // não passa por cima da dica
            for (FormattedCharSequence line : font.split(lines.get(index), textWidth)) {
                if (y + font.lineHeight > last) {
                    break;
                }
                graphics.text(font, line, PADDING, y, TEXT_COLOR);
                y += font.lineHeight + 2;
            }
        }

        // Dica no canto de baixo: "1/3 - Enter ou clique: continuar" ou "3/3 - ESC ou X: sair".
        Component hint = Component.translatable("screen.oldworld.dialogue.page", index + 1, Math.max(1, lines.size()))
                .append(" - ")
                .append(Component.translatable(hasNext() ? "screen.oldworld.dialogue.next" : "screen.oldworld.dialogue.end"));
        int hintY = top + promptHeight() - font.lineHeight - 6;
        graphics.text(font, hint, width - PADDING - font.width(hint), hintY, HINT_COLOR);

        // O botão X (fica claro com o mouse em cima).
        int[] corner = closeButton();
        boolean hover = overClose(mouseX, mouseY);
        graphics.fill(corner[0], corner[1], corner[0] + CLOSE_SIZE, corner[1] + CLOSE_SIZE, hover ? 0xFF8A3A3A : 0xFF2A2A2A);
        graphics.outline(corner[0], corner[1], CLOSE_SIZE, CLOSE_SIZE, BORDER_COLOR);
        graphics.centeredText(font, "x", corner[0] + CLOSE_SIZE / 2 + 1, corner[1] + 1, hover ? 0xFFFFFFFF : 0xFFE0E0E0);
    }
}
