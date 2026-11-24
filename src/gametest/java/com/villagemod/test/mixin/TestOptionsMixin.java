package com.villagemod.test.mixin;

import net.minecraft.client.InactivityFpsLimit;
import net.minecraft.client.Options;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// SÓ NOS TESTES. O Fabric deixa no máximo 1 tick por quadro desenhado, então a velocidade dos testes
// é limitada pelo FPS. Aqui tiramos os limites de FPS do jogo de teste:
//  - vsync desligado (senão fica preso aos 60 Hz do monitor);
//  - limite de FPS = "ilimitado";
//  - o limite de FPS de janela SEM FOCO só vale minimizada (os testes rodam com a janela atrás de outras).
@Mixin(Options.class)
public class TestOptionsMixin {

    @Inject(method = "<init>", at = @At("RETURN"))
    private void villagemodTest$unlimitedFps(CallbackInfo ci) {
        Options options = (Options) (Object) this;
        options.enableVsync().set(false);
        options.framerateLimit().set(Options.UNLIMITED_FRAMERATE_CUTOFF);
        options.inactivityFpsLimit().set(InactivityFpsLimit.MINIMIZED);
    }
}
