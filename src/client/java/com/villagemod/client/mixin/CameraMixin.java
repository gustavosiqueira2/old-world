package com.villagemod.client.mixin;

import com.villagemod.client.view.IsometricViewScreen;
import net.minecraft.client.Camera;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

// MIXIN: um jeito de "enxertar" código nosso DENTRO de uma classe do Minecraft.
// Use só quando não existe evento da Fabric API para o que você quer (é o caso do FOV).
//
// @Mixin(Camera.class): este código é enxertado na classe Camera do Minecraft.
// @Inject(method = "calculateFov", at = @At("RETURN")): roda no FIM do método calculateFov,
// logo antes de ele devolver o FOV calculado. Lá podemos trocar o valor devolvido.
@Mixin(Camera.class)
public class CameraMixin {

    // Nomes de métodos em mixin começam com o id do mod ("villagemod$"), para nunca colidir
    // com métodos de outros mods que também mexem na Camera.
    @Inject(method = "calculateFov", at = @At("RETURN"), cancellable = true)
    private void villagemod$isometricFov(float partialTick, CallbackInfoReturnable<Float> cir) {
        // Só age com a visão isométrica aberta. No resto do tempo, o FOV fica como o jogo calculou.
        IsometricViewScreen active = IsometricViewScreen.active();
        if (active != null) {
            cir.setReturnValue(active.fov());
        }
    }
}
