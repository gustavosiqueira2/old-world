package com.villagemod.test.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.world.TickRateManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

// SÓ NOS TESTES (mod villagemod-test). Faz o /tick rate acelerar os testes de verdade.
//
// O problema: nos testes do Fabric, o servidor dá 1 tick para cada tick do CLIENTE. E o cliente do
// Minecraft calcula o tempo de cada tick como Math.max(50 ms, tempo do servidor): ele NUNCA passa de
// 20 ticks por segundo. Resultado: "/tick rate 500" ficava a 20 (medido no SpeedProbeClientGameTest).
// A solução: no jogo de teste, o cliente usa o tempo do servidor, sem o limite de 50 ms.
@Mixin(Minecraft.class)
public class GameSpeedMixin {

    @Inject(method = "getTickTargetMillis", at = @At("HEAD"), cancellable = true)
    private void villagemodTest$followServerTickRate(float defaultMillis, CallbackInfoReturnable<Float> cir) {
        Minecraft client = (Minecraft) (Object) this;
        if (client.level != null) {
            TickRateManager rate = client.level.tickRateManager();
            if (rate.runsNormally()) {
                cir.setReturnValue(rate.millisecondsPerTick());
            }
        }
    }
}
