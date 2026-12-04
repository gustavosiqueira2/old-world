package com.oldworld.registry;

import com.oldworld.content.entity.NpcEntity;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;

// Todos os tipos de entidade do mod.
public final class ModEntities {
    private ModEntities() {
    }

    // O NPC que conversa. CREATURE = categoria dos mobs pacíficos (como vacas e aldeões).
    // sized(largura, altura) é a "caixa de colisão", do mesmo tamanho do jogador.
    // eyeHeight: altura dos olhos, usada para saber para onde ele olha.
    public static final EntityType<NpcEntity> NPC = ModRegistry.registerEntity("npc",
            EntityType.Builder.<NpcEntity>of(NpcEntity::new, MobCategory.CREATURE)
                    .sized(0.6f, 1.8f)
                    .eyeHeight(1.62f));

    public static void initialize() {
        // Toda entidade "viva" precisa ter os atributos registrados (vida, velocidade...),
        // senão o jogo trava ao fazê-la nascer.
        FabricDefaultAttributeRegistry.register(NPC, NpcEntity.createAttributes());
    }
}
