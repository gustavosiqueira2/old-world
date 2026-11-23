package com.villagemod.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.villagemod.client.view.IsometricViewScreen;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

// "Block entities" são blocos com algo especial desenhado: baús, placas, estandartes...
// O jogo só desenha um se ele estiver a até 64 blocos da CÂMERA. Na visão isométrica a câmera
// fica longe, então os baús sumiam. Aqui, com a visão aberta, a resposta é sempre "pode desenhar".
@Mixin(BlockEntityRenderDispatcher.class)
public class BlockEntityRenderDistanceMixin {

    // @WrapOperation (da biblioteca MixinExtras, que já vem com o Fabric) "embrulha" UMA chamada
    // dentro do método tryExtractRenderState: a chamada renderer.shouldRender(blockEntity, camera).
    // Com a visão aberta devolvemos true; sem ela, chamamos o original (original.call) normalmente.
    // Embrulhar é melhor que substituir: outros mods que mexam no mesmo ponto continuam funcionando.
    @WrapOperation(method = "tryExtractRenderState", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/blockentity/BlockEntityRenderer;shouldRender(Lnet/minecraft/world/level/block/entity/BlockEntity;Lnet/minecraft/world/phys/Vec3;)Z"))
    private boolean villagemod$renderAllInIsometricView(BlockEntityRenderer<?, ?> renderer, BlockEntity blockEntity,
                                                        Vec3 cameraPos, Operation<Boolean> original) {
        if (IsometricViewScreen.active() != null) {
            return true;
        }
        return original.call(renderer, blockEntity, cameraPos);
    }
}
