package com.oldworld.content.entity;

import com.oldworld.core.dialogue.NpcDialogue;
import com.oldworld.network.OpenDialoguePayload;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

// Um NPC simples: fica parado, olha para os jogadores e CONVERSA quando recebe um clique com o
// botão direito. Não trabalha (o trabalho da vila é o workforce, um número).
//
// É a classe base dos NPCs do mod: um NPC novo no futuro pode estender esta classe e ganha a conversa
// de graça (e troca as falas sobrescrevendo dialogueLines()).
public class NpcEntity extends PathfinderMob {

    // Distância máxima para conversar, em blocos (do meio do jogador ao meio do NPC). O alcance normal
    // do jogo é maior (3 blocos até a BORDA do NPC no sobrevivência, ainda mais no criativo): para
    // conversar, o jogador precisa chegar perto, como faria com uma pessoa.
    public static final double TALK_DISTANCE = 2.5;

    public NpcEntity(EntityType<? extends NpcEntity> type, Level level) {
        super(type, level);
    }

    // Atributos (vida, velocidade...). Toda entidade "viva" precisa deles registrados (ModEntities).
    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 20.0)      // 10 corações, igual ao jogador
                .add(Attributes.MOVEMENT_SPEED, 0.25);
    }

    // "Metas" (goals): o que o NPC faz sozinho. Número menor = mais importante.
    // Não tem meta de andar: ele fica onde nasceu, como um NPC de loja.
    @Override
    protected void registerGoals() {
        this.goalSelector.addGoal(0, new FloatGoal(this));                                // nada para não se afogar
        this.goalSelector.addGoal(1, new LookAtPlayerGoal(this, Player.class, 8.0f));     // olha para jogadores a até 8 blocos
        this.goalSelector.addGoal(2, new RandomLookAroundGoal(this));                     // olha em volta quando ninguém está perto
    }

    // Nunca some sozinho quando o jogador vai para longe (mobs comuns somem).
    @Override
    public boolean removeWhenFarAway(double distanceSquared) {
        return false;
    }

    // Clique com o botão direito: abre a tela de conversa NO CLIENTE de quem clicou.
    // A entidade roda no servidor, que não tem tela, então mandamos um pacote de rede (OpenDialoguePayload)
    // com o número da entidade e as falas. O cliente recebe e abre a DialogueScreen.
    @Override
    protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        // Longe demais: ignora o clique (PASS), nos DOIS lados (cliente e servidor), então nem o braço balança.
        if (player.distanceToSqr(this) > TALK_DISTANCE * TALK_DISTANCE) {
            return InteractionResult.PASS;
        }
        // O jogo chama este método uma vez para cada mão: só respondemos à principal.
        // E só no servidor (o cliente também chama, mas quem decide as falas é o servidor).
        if (hand == InteractionHand.MAIN_HAND && player instanceof ServerPlayer serverPlayer) {
            getNavigation().stop();
            getLookControl().setLookAt(player); // vira para quem falou com ele
            ServerPlayNetworking.send(serverPlayer, new OpenDialoguePayload(getId(), dialogueLines()));
        }
        // SUCCESS nos dois lados: o braço do jogador balança e o item da mão NÃO é usado.
        return InteractionResult.SUCCESS;
    }

    // As falas deste NPC (chaves de tradução). Por enquanto, as de teste.
    protected java.util.List<String> dialogueLines() {
        return NpcDialogue.TEST_LINES;
    }
}
