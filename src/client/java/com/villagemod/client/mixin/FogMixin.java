package com.villagemod.client.mixin;

import com.villagemod.client.view.IsometricViewScreen;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.fog.FogData;
import net.minecraft.client.renderer.fog.FogRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

// Tira a NEBLINA da visão isométrica.
// A névoa do Minecraft começa a uma certa distância da CÂMERA. Na visão isométrica a câmera fica
// longe da vila, então a vila inteira ficava "lavada" pela névoa.
// setupFog calcula onde a névoa começa e termina e devolve isso num FogData. No fim do método
// (RETURN), com a visão aberta, empurramos tudo para muito longe: na prática, sem névoa.
@Mixin(FogRenderer.class)
public class FogMixin {

    private static final float NO_FOG = 100_000.0f;

    @Inject(method = "setupFog", at = @At("RETURN"))
    private void villagemod$noFogInIsometricView(Camera camera, int renderDistance, DeltaTracker deltaTracker,
                                                 float darkness, ClientLevel level, CallbackInfoReturnable<FogData> cir) {
        if (IsometricViewScreen.active() == null) {
            return;
        }
        FogData fog = cir.getReturnValue();
        // "environmental" = névoa do ambiente (chuva, bioma...); "renderDistance" = a névoa no limite
        // da distância de renderização. Início e fim bem longe = névoa nenhuma na área visível.
        fog.environmentalStart = NO_FOG;
        fog.environmentalEnd = NO_FOG;
        fog.renderDistanceStart = NO_FOG;
        fog.renderDistanceEnd = NO_FOG;
    }
}
