package com.villagemod.client.view;

import com.mojang.blaze3d.platform.InputConstants;
import com.villagemod.network.OpenVillageViewPayload;
import com.villagemod.network.RequestVillageInventoryPayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Marker;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

// Visão isométrica da vila, estilo jogo de estratégia (RTS): a câmera sai do jogador e mostra
// a vila de longe, de cima, na diagonal, com uma "lente teleobjetiva" (FOV bem fechado).
//
// Como funciona:
//  - O Minecraft desenha o mundo a partir da "entidade câmera" (normalmente, o próprio jogador).
//    Criamos uma entidade invisível (Marker), só no cliente, e colocamos a câmera nela.
//  - O FOV é trocado pelo mixin client/mixin/CameraMixin enquanto esta tela está aberta.
//    FOV fechado + câmera longe = imagem "comprimida", quase sem perspectiva, como nos RTS clássicos.
//  - Isto é uma TELA (Screen): enquanto ela está aberta, o teclado e o mouse não mexem o jogador.
//    Ao fechar (ESC), a câmera e o FOV voltam ao normal.
public class IsometricViewScreen extends Screen {

    // Ângulo: 45° de lado (yaw) e 45° para baixo (pitch).
    private static final float PITCH = 45.0f;
    // FOV desejado (em graus). Quanto menor, mais "flat" a imagem (e mais longe a câmera precisa ficar).
    private static final double TARGET_FOV = 20.0;
    private static final double MAX_FOV = 70.0;
    // A câmera não pode ficar mais longe que esta fração da distância de renderização,
    // senão a vila começa a sumir na névoa. Se passar, o FOV abre um pouco (veja chooseFov).
    private static final double MAX_DISTANCE_FRACTION = 0.6;
    // Margem em volta da vila no enquadramento inicial: 1.1 = 10% a mais que o raio.
    private static final double FRAME_MARGIN = 1.1;
    // Zoom é um MULTIPLICADOR em cima da distância calculada: 1.0 = a vila inteira na tela.
    private static final double MIN_ZOOM = 0.3;
    private static final double MAX_ZOOM = 1.5;
    private static final double ZOOM_STEP = 0.1;

    // A tela de visão aberta agora (ou null). O CameraMixin pergunta isto a cada quadro.
    @Nullable
    private static IsometricViewScreen active;

    private final OpenVillageViewPayload village;
    private float yaw = 45.0f;       // de que lado a câmera olha (gira de 90 em 90 com as setas)
    private double zoom = 1.0;
    private double fov = TARGET_FOV;

    // Janela de inventário (abre pelo botão de baú). inventory = null enquanto espera a resposta do servidor.
    private static final int SLOT = 18;          // tamanho de um slot, em pixels (igual ao dos baús do jogo)
    private static final int COLUMNS = 9;
    private static final int MAX_ROWS = 6;
    private static final int BUTTON_SIZE = 20;
    private static final int PANEL_MARGIN = 8;   // distância da janela até a borda da tela
    private static final ItemStack CHEST_ICON = new ItemStack(Items.CHEST);
    private boolean inventoryOpen;
    @Nullable
    private Map<String, Integer> inventory;
    @Nullable
    private Button inventoryButton;

    // O que precisamos guardar para devolver tudo como estava ao sair.
    @Nullable
    private Marker camera;
    @Nullable
    private Entity previousCamera;
    private boolean hudWasHidden;

    public IsometricViewScreen(OpenVillageViewPayload village) {
        super(Component.literal(village.name()));
        this.village = village;
    }

    @Nullable
    public static IsometricViewScreen active() {
        return active;
    }

    public float fov() {
        return (float) fov;
    }

    public int villageId() {
        return village.villageId();
    }

    // Chamado quando a resposta do servidor chega (VillageModClient): mostra os itens na janela.
    public void showInventory(Map<String, Integer> items) {
        this.inventory = items;
    }

    // Abre ou fecha a janela de inventário. Ao abrir, pede os itens ao servidor
    // (cliente -> servidor), que lê os baús e responde.
    private void toggleInventory() {
        inventoryOpen = !inventoryOpen;
        if (inventoryOpen) {
            inventory = null; // "carregando..." até a resposta chegar
            ClientPlayNetworking.send(new RequestVillageInventoryPayload(village.villageId()));
        }
    }

    // Chamado ao abrir a tela (e de novo se a janela mudar de tamanho).
    @Override
    protected void init() {
        Minecraft client = Minecraft.getInstance();
        if (client.level == null) {
            return;
        }
        if (camera == null) {
            // A "câmera": um Marker, entidade invisível do próprio jogo, que NÃO é adicionada ao mundo.
            camera = new Marker(EntityTypes.MARKER, client.level);
            previousCamera = client.getCameraEntity();
            client.setCameraEntity(camera);

            // Esconde o HUD (barra de itens, corações...), igual a apertar F1.
            hudWasHidden = client.gui.hud.isHidden();
            if (!hudWasHidden) {
                client.gui.hud.toggle();
            }
            active = this;
        }
        // Na abertura e a cada mudança de tamanho da janela: escolhe o FOV e reposiciona.
        fov = chooseFov();
        updateCamera();

        // Botão do inventário, no canto inferior esquerdo. O texto fica vazio porque desenhamos
        // o ícone do baú por cima dele (em extractRenderState). O tooltip aparece ao passar o mouse.
        // (init roda de novo quando a janela muda de tamanho, e o jogo apaga os botões antes:
        //  por isso o botão é criado aqui, toda vez.)
        inventoryButton = addRenderableWidget(Button.builder(Component.empty(), button -> toggleInventory())
                .bounds(8, height - BUTTON_SIZE - 8, BUTTON_SIZE, BUTTON_SIZE)
                .tooltip(Tooltip.create(Component.translatable("screen.villagemod.village_view.inventory")))
                .build());
    }

    // Coloca a câmera no ângulo isométrico, olhando para o marco.
    private void updateCamera() {
        if (camera == null) {
            return;
        }
        double distance = frameDistance(fov) * zoom;
        double yawRad = Math.toRadians(yaw);
        double pitchRad = Math.toRadians(PITCH);

        // Direção em que a câmera olha (matemática do próprio Minecraft para yaw/pitch).
        double dirX = -Math.sin(yawRad) * Math.cos(pitchRad);
        double dirY = -Math.sin(pitchRad);
        double dirZ = Math.cos(yawRad) * Math.cos(pitchRad);

        // A câmera fica "distance" blocos ATRÁS do marco, nessa direção (por isso o menos).
        double targetX = village.x() + 0.5;
        double targetY = village.y() + 0.5;
        double targetZ = village.z() + 0.5;
        camera.snapTo(targetX - dirX * distance, targetY - dirY * distance, targetZ - dirZ * distance, yaw, PITCH);
        // Sem isto, o jogo "desliza" a câmera da posição antiga até a nova (interpolação).
        camera.setOldPosAndRot();
    }

    // Escolhe o FOV: o mais fechado possível (TARGET_FOV), desde que a câmera não precise ficar
    // além do limite da distância de renderização. Se precisar, abre o FOV de grau em grau.
    private double chooseFov() {
        Minecraft client = Minecraft.getInstance();
        double maxDistance = client.options.getEffectiveRenderDistance() * 16 * MAX_DISTANCE_FRACTION;
        for (double candidate = TARGET_FOV; candidate < MAX_FOV; candidate += 1.0) {
            if (frameDistance(candidate) <= maxDistance) {
                return candidate;
            }
        }
        return MAX_FOV;
    }

    // A que distância a câmera precisa ficar para a vila inteira (+ margem) caber na tela,
    // com um FOV (vertical, em graus) igual a "fovDegrees"?
    //
    // Vista de cima a 45°, o círculo da vila vira uma ELIPSE na tela:
    //   - na horizontal ela continua com o raio inteiro (R);
    //   - na vertical ela fica "achatada": R x sen(45°), cerca de 70% de R.
    // Cada metade da tela enxerga até tan(meia-abertura) x distância. Então:
    //   cabe na largura quando distância >= R / tan(meia-abertura horizontal)
    //   cabe na altura  quando distância >= R x sen(pitch) / tan(meia-abertura vertical)
    // e usamos a maior das duas (tem que caber nas duas direções).
    private double frameDistance(double fovDegrees) {
        Minecraft client = Minecraft.getInstance();
        double radius = Math.max(village.radius(), 8) * FRAME_MARGIN;

        double halfVertical = Math.toRadians(fovDegrees / 2.0);
        double aspect = (double) client.getWindow().getWidth() / Math.max(1, client.getWindow().getHeight());
        double halfHorizontal = Math.atan(Math.tan(halfVertical) * aspect);

        double fitWidth = radius / Math.tan(halfHorizontal);
        double fitHeight = radius * Math.sin(Math.toRadians(PITCH)) / Math.tan(halfVertical);
        return Math.max(fitWidth, fitHeight);
    }

    // Setas esquerda/direita: gira a vista 90°.
    @Override
    public boolean keyPressed(KeyEvent event) {
        // ESC com o inventário aberto: fecha só o inventário (a visão continua).
        if (event.key() == InputConstants.KEY_ESCAPE && inventoryOpen) {
            inventoryOpen = false;
            return true;
        }
        if (event.key() == InputConstants.KEY_LEFT) {
            yaw -= 90.0f;
            updateCamera();
            return true;
        }
        if (event.key() == InputConstants.KEY_RIGHT) {
            yaw += 90.0f;
            updateCamera();
            return true;
        }
        return super.keyPressed(event); // ESC e o resto: comportamento normal de tela
    }

    // Roda do mouse: aproxima ou afasta.
    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        // Rodar para frente (scrollY positivo) aproxima: diminui o multiplicador de distância.
        zoom = Math.clamp(zoom - scrollY * ZOOM_STEP, MIN_ZOOM, MAX_ZOOM);
        updateCamera();
        return true;
    }

    // Fundo: NADA. Telas normais escurecem e desfocam o mundo; aqui queremos ver o mundo limpo.
    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
    }

    // O que é desenhado por cima do mundo: o nome da vila e as dicas de controle.
    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        // A borda branca do botão é o destaque de "foco" (botão selecionado). Usamos ela como sinal
        // de "inventário aberto": antes de desenhar, o foco do botão segue o estado da janela.
        // (Sem isto, depois de um clique o botão ficava em foco para sempre, mesmo com a janela fechada.)
        if (inventoryButton != null) {
            if (inventoryOpen) {
                setFocused(inventoryButton);
            } else if (getFocused() == inventoryButton) {
                setFocused(null);
            }
        }
        super.extractRenderState(graphics, mouseX, mouseY, partialTick); // desenha os botões
        graphics.centeredText(font, title, width / 2, 12, 0xFFFFFFFF);
        graphics.centeredText(font, Component.translatable("screen.villagemod.village_view.hint"), width / 2, height - 20, 0xFFCCCCCC);

        // Ícone de baú por cima do botão (um item desenhado ocupa 16x16; o botão tem 20x20).
        if (inventoryButton != null) {
            graphics.item(CHEST_ICON, inventoryButton.getX() + 2, inventoryButton.getY() + 2);
        }
        if (inventoryOpen) {
            extractInventoryPanel(graphics, mouseX, mouseY);
        }
    }

    // A janela de inventário: uma grade de slots no canto superior esquerdo, como a de um baú.
    private void extractInventoryPanel(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        // Transforma o mapa {id: quantidade} numa lista de ItemStacks para desenhar.
        List<ItemStack> stacks = new ArrayList<>();
        List<Integer> counts = new ArrayList<>();
        if (inventory != null) {
            inventory.forEach((id, count) -> {
                Identifier identifier = Identifier.tryParse(id);
                if (identifier != null && BuiltInRegistries.ITEM.containsKey(identifier)) {
                    stacks.add(new ItemStack(BuiltInRegistries.ITEM.getValue(identifier)));
                    counts.add(count);
                }
            });
        }
        int shown = Math.min(stacks.size(), COLUMNS * MAX_ROWS);
        int rows = Math.max(1, (shown + COLUMNS - 1) / COLUMNS); // arredonda para cima

        // Tamanho e posição da janela: presa no canto superior esquerdo, com 8 pixels de margem.
        int panelWidth = COLUMNS * SLOT + 14;
        int panelHeight = rows * SLOT + 34;
        int left = PANEL_MARGIN;
        int top = PANEL_MARGIN;

        // nextStratum: desenha a janela numa "camada" acima de tudo que já foi desenhado.
        graphics.nextStratum();
        graphics.fill(left, top, left + panelWidth, top + panelHeight, 0xE0202020); // fundo escuro, levemente transparente
        graphics.outline(left, top, panelWidth, panelHeight, 0xFF8B8B8B);         // borda cinza
        graphics.text(font, Component.translatable("screen.villagemod.village_view.inventory"), left + 7, top + 6, 0xFFFFFFFF);

        int gridLeft = left + 7;
        int gridTop = top + 18;
        if (inventory == null) {
            graphics.text(font, Component.translatable("screen.villagemod.village_view.loading"), gridLeft, gridTop + 5, 0xFFAAAAAA);
            return;
        }
        if (stacks.isEmpty()) {
            graphics.text(font, Component.translatable("screen.villagemod.village_view.inventory_empty"), gridLeft, gridTop + 5, 0xFFAAAAAA);
            return;
        }

        for (int i = 0; i < shown; i++) {
            int x = gridLeft + (i % COLUMNS) * SLOT;
            int y = gridTop + (i / COLUMNS) * SLOT;
            graphics.fill(x, y, x + SLOT - 1, y + SLOT - 1, 0xFF373737); // fundo do slot
            graphics.item(stacks.get(i), x + 1, y + 1);
            // Quantidade no canto do slot. Pode passar de 64 (é a soma de todos os baús):
            // acima de 9999 vira "12k" para caber.
            int count = counts.get(i);
            String countText = count >= 10000 ? (count / 1000) + "k" : String.valueOf(count);
            graphics.itemDecorations(font, stacks.get(i), x + 1, y + 1, countText);

            // Mouse em cima do slot: mostra o nome do item e a quantidade exata.
            if (mouseX >= x && mouseX < x + SLOT && mouseY >= y && mouseY < y + SLOT) {
                graphics.setTooltipForNextFrame(Component.translatable("screen.villagemod.village_view.item_tooltip",
                        stacks.get(i).getHoverName(), count), mouseX, mouseY);
            }
        }
        // Se tiver mais tipos de item do que cabe na grade, avisa quantos ficaram de fora.
        if (stacks.size() > shown) {
            graphics.text(font, Component.translatable("screen.villagemod.village_view.inventory_more", stacks.size() - shown),
                    gridLeft, gridTop + rows * SLOT + 2, 0xFFAAAAAA);
        }
    }

    // false = o jogo NÃO pausa com esta tela aberta (os moradores continuam andando).
    @Override
    public boolean isPauseScreen() {
        return false;
    }

    // Chamado quando a tela fecha (ESC, ou outra tela abrindo por cima): devolve tudo como estava.
    @Override
    public void removed() {
        Minecraft client = Minecraft.getInstance();
        if (active == this) {
            active = null; // o mixin para de trocar o FOV
        }
        if (camera != null) {
            client.setCameraEntity(previousCamera != null ? previousCamera : client.player);
            camera = null;
        }
        if (!hudWasHidden && client.gui.hud.isHidden()) {
            client.gui.hud.toggle();
        }
        super.removed();
    }
}
