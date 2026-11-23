package com.villagemod.content.entity;

import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.PanicGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

// O Morador: o NPC do mod.
// Ele estende PathfinderMob, que é um "mob que sabe calcular caminhos" (pathfinding):
// anda até um ponto desviando de buracos e paredes. Vacas, aldeões e zumbis também são PathfinderMob.
public class SettlerEntity extends PathfinderMob {

    public SettlerEntity(EntityType<? extends SettlerEntity> type, Level level) {
        super(type, level);
    }

    // Atributos: os "números" da entidade. São registrados no ModEntities.
    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 20.0)      // 10 corações, igual ao jogador
                .add(Attributes.MOVEMENT_SPEED, 0.25); // mesma velocidade de um porco ou vaca
    }

    // Goals (objetivos) são a IA do mob. A cada momento ele escolhe o objetivo
    // de MENOR número que puder rodar. Por isso a ordem importa: não se afogar vem antes de passear.
    @Override
    protected void registerGoals() {
        this.goalSelector.addGoal(0, new FloatGoal(this));                       // nada para não se afogar
        this.goalSelector.addGoal(1, new PanicGoal(this, 1.4));                  // corre quando apanha
        this.goalSelector.addGoal(2, new WaterAvoidingRandomStrollGoal(this, 1.0)); // passeia, evitando a água
        this.goalSelector.addGoal(3, new LookAtPlayerGoal(this, Player.class, 8.0f)); // olha para jogadores a até 8 blocos
        this.goalSelector.addGoal(4, new RandomLookAroundGoal(this));            // olha em volta quando está parado
    }

    // Mobs comuns "somem" (despawn) quando o jogador vai para longe, para o mundo não lotar.
    // O morador é uma pessoa da vila: ele nunca deve sumir sozinho.
    @Override
    public boolean removeWhenFarAway(double distanceToClosestPlayer) {
        return false;
    }
}
