package com.oldworld.world;

import com.oldworld.core.need.NeedType;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

// O TEXTO do motivo de uma obra (H5.5), a partir do código guardado nela (veja BuildingPlanner):
//   "need:food:missing" -> "Comida faltando"
//   "need:food:low"     -> "Comida baixa"
//   "work", "upgrade", "decoration" -> "Novo local de trabalho", "Melhoria", "Enfeite"
// Usado no chat (servidor) e no painel de tarefas (cliente).
public final class BuildReasons {
    private BuildReasons() {
    }

    // null = sem motivo (obra pedida pelo jogador).
    @Nullable
    public static Component text(String reason) {
        // "beds" (faltam camas) era de antes do workforce: obras antigas com ele ficam sem motivo na tela.
        if (reason.isEmpty() || reason.equals("beds")) {
            return null;
        }
        String[] parts = reason.split(":");
        if (parts.length == 3 && parts[0].equals("need")) {
            NeedType need = NeedType.fromId(parts[1]);
            Component needName = need != null ? Component.translatable(need.nameKey()) : Component.literal(parts[1]);
            return Component.translatable("reason.oldworld.need_" + parts[2], needName);
        }
        return Component.translatable("reason.oldworld." + reason);
    }
}
