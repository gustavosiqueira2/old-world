package com.villagemod.client.mixin;

import com.villagemod.client.view.IsometricViewScreen;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

// O Minecraft só desenha uma entidade se ela estiver perto o bastante da CÂMERA
// (a opção "Distância de entidades"). Na visão isométrica a câmera fica longe da vila,
// então os moradores sumiam. Aqui, com a visão aberta, a resposta é sempre "pode desenhar".
// (As entidades fora da tela continuam sendo puladas pelo teste de "frustum", que é outro.)
@Mixin(Entity.class)
public class EntityRenderDistanceMixin {

    // "shouldRender(DDD)Z" = o método shouldRender que recebe 3 doubles (x, y, z da câmera)
    // e devolve boolean. O nome completo evita confusão com outros métodos de mesmo nome.
    @Inject(method = "shouldRender(DDD)Z", at = @At("HEAD"), cancellable = true)
    private void villagemod$renderAllInIsometricView(double cameraX, double cameraY, double cameraZ,
                                                     CallbackInfoReturnable<Boolean> cir) {
        if (IsometricViewScreen.active() != null) {
            cir.setReturnValue(true); // HEAD + setReturnValue: responde antes do cálculo de distância
        }
    }
}
