package com.villagemod.registry;

import com.villagemod.content.entity.SettlerEntity;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;

// Todos os tipos de entidade do mod.
public final class ModEntities {
    private ModEntities() {
    }

    // O Morador. CREATURE = categoria dos mobs pacíficos (como vacas e aldeões).
    // sized(largura, altura) é a "caixa de colisão", do mesmo tamanho do jogador.
    // eyeHeight: altura dos olhos, usada para saber para onde ele olha.
    public static final EntityType<SettlerEntity> SETTLER = ModRegistry.registerEntity("settler",
            EntityType.Builder.of(SettlerEntity::new, MobCategory.CREATURE)
                    .sized(0.6f, 1.8f)
                    .eyeHeight(1.62f));

    public static void initialize() {
        // Toda entidade "viva" precisa ter os atributos registrados (vida, velocidade...),
        // senão o jogo trava ao fazê-la nascer.
        FabricDefaultAttributeRegistry.register(SETTLER, SettlerEntity.createAttributes());
    }
}
