package com.villagemod.content.entity;

import com.villagemod.content.item.BedAssignerItem;
import com.villagemod.core.village.SettlerDialogue;
import com.villagemod.core.village.SettlerKind;
import com.villagemod.core.village.SettlerNames;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.MoveTowardsRestrictionGoal;
import net.minecraft.world.entity.ai.goal.PanicGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;

import java.util.concurrent.ThreadLocalRandom;

// O Morador: o NPC do mod.
// Ele estende PathfinderMob, que é um "mob que sabe calcular caminhos" (pathfinding):
// anda até um ponto desviando de buracos e paredes. Vacas, aldeões e zumbis também são PathfinderMob.
public class SettlerEntity extends PathfinderMob {

    // DADOS SINCRONIZADOS: valores que o servidor envia sozinho para o cliente sempre que mudam.
    // O cliente precisa do tipo e da variante para escolher a textura certa.
    // (Guardamos o tipo como número: a posição dele no enum SettlerKind.)
    private static final EntityDataAccessor<Integer> KIND =
            SynchedEntityData.defineId(SettlerEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> VARIANT =
            SynchedEntityData.defineId(SettlerEntity.class, EntityDataSerializers.INT);

    // Raio (em blocos) em volta da cama em que o morador passeia de dia.
    private static final int HOME_RADIUS = 16;

    // A cama deste morador (a cabeceira), ou null se ele ainda não tem cama.
    // Só o servidor usa isto (a IA roda no servidor), então não precisa ser sincronizado.
    @Nullable
    private BlockPos bedPos;

    public SettlerEntity(EntityType<? extends SettlerEntity> type, Level level) {
        super(type, level);
    }

    @Nullable
    public BlockPos getBedPos() {
        return bedPos;
    }

    // Dá uma cama ao morador. A cama vira o centro da "casa" dele: setHomeTo é do próprio jogo
    // e faz o passeio aleatório escolher destinos só dentro desse raio.
    public void assignBed(BlockPos bed) {
        this.bedPos = bed.immutable();
        setHomeTo(bed, HOME_RADIUS);
    }

    // Atributos: os "números" da entidade. São registrados no ModEntities.
    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 20.0)      // 10 corações, igual ao jogador
                .add(Attributes.MOVEMENT_SPEED, 0.25); // mesma velocidade de um porco ou vaca
    }

    // Declara os dados sincronizados e seus valores iniciais.
    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(KIND, SettlerKind.MAN.ordinal());
        builder.define(VARIANT, 0);
    }

    // Chamado UMA vez, quando o morador nasce (ovo de spawn, comando /summon...).
    // Não é chamado ao carregar um morador já salvo: aí quem roda é o readAdditionalSaveData.
    @Override
    public SpawnGroupData finalizeSpawn(ServerLevelAccessor level, DifficultyInstance difficulty,
                                        EntitySpawnReason reason, @Nullable SpawnGroupData groupData) {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        SettlerKind kind = SettlerKind.random(random);
        setKind(kind);
        this.entityData.set(VARIANT, random.nextInt(SettlerKind.TEXTURE_VARIANTS));

        // O nome usa o "nome personalizado" do Minecraft (o mesmo da etiqueta de nome):
        // ele já é salvo no mundo e desenhado acima da cabeça, sem código extra.
        setCustomName(Component.literal(SettlerNames.randomName(kind, random)));
        setCustomNameVisible(true); // mostra sempre, não só quando você olha para ele

        return super.finalizeSpawn(level, difficulty, reason, groupData);
    }

    public SettlerKind getKind() {
        return SettlerKind.values()[this.entityData.get(KIND)];
    }

    public int getVariant() {
        return this.entityData.get(VARIANT);
    }

    private void setKind(SettlerKind kind) {
        this.entityData.set(KIND, kind.ordinal());
        // SCALE é um atributo do jogo que aumenta ou diminui o mob inteiro (desenho e colisão).
        this.getAttribute(Attributes.SCALE).setBaseValue(kind.scale());
    }

    // Chamado quando um jogador clica com o botão direito no morador.
    @Override
    protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        // Com o Marcador de Cama na mão, o morador não conversa: PASS deixa o item agir
        // (o jogo chama o item.interactLivingEntity quando a entidade "passa a vez").
        if (player.getItemInHand(hand).getItem() instanceof BedAssignerItem) {
            return InteractionResult.PASS;
        }
        // Só no servidor (senão a frase seria sorteada duas vezes, uma em cada lado),
        // e só com a mão principal (o jogo chama este método uma vez para cada mão).
        if (!level().isClientSide() && hand == InteractionHand.MAIN_HAND) {
            String lineKey = SettlerDialogue.randomLineKey(level().isRaining(), ThreadLocalRandom.current());
            // Monta "Nome: "frase"". O formato vem da tradução "message.villagemod.settler_says".
            player.sendSystemMessage(Component.translatable("message.villagemod.settler_says",
                    getName(), Component.translatable(lineKey)));
        }
        return InteractionResult.SUCCESS;
    }

    // SALVAR: escreve os dados do morador no arquivo do mundo.
    @Override
    protected void addAdditionalSaveData(ValueOutput output) {
        super.addAdditionalSaveData(output);
        output.putString("kind", getKind().id());
        output.putInt("variant", getVariant());
        // storeNullable: se não tiver cama (null), simplesmente não salva nada.
        output.storeNullable("bed", BlockPos.CODEC, bedPos);
    }

    // CARREGAR: lê de volta o que foi salvo acima, quando o mundo abre.
    @Override
    protected void readAdditionalSaveData(ValueInput input) {
        super.readAdditionalSaveData(input);
        setKind(SettlerKind.fromId(input.getStringOr("kind", SettlerKind.MAN.id())));
        int variant = input.getIntOr("variant", 0);
        // Garante que o número está dentro do limite (caso o número de texturas diminua um dia).
        this.entityData.set(VARIANT, Math.floorMod(variant, SettlerKind.TEXTURE_VARIANTS));
        // read devolve um Optional: "talvez tenha valor". ifPresent só roda se a cama foi salva.
        input.read("bed", BlockPos.CODEC).ifPresent(this::assignBed);
    }

    // Goals (objetivos) são a IA do mob. A cada momento ele escolhe o objetivo
    // de MENOR número que puder rodar. Por isso a ordem importa: não se afogar vem antes de passear.
    @Override
    protected void registerGoals() {
        this.goalSelector.addGoal(0, new FloatGoal(this));                       // nada para não se afogar
        this.goalSelector.addGoal(1, new PanicGoal(this, 1.4));                  // corre quando apanha (acorda se estiver dormindo)
        this.goalSelector.addGoal(2, new SleepInBedGoal(this));                  // à noite: vai para a cama e dorme
        this.goalSelector.addGoal(3, new MoveTowardsRestrictionGoal(this, 1.0)); // se estiver longe de casa, volta
        this.goalSelector.addGoal(4, new WaterAvoidingRandomStrollGoal(this, 1.0)); // passeia (perto de casa, se tiver)
        this.goalSelector.addGoal(5, new LookAtPlayerGoal(this, Player.class, 8.0f)); // olha para jogadores a até 8 blocos
        this.goalSelector.addGoal(6, new RandomLookAroundGoal(this));            // olha em volta quando está parado
    }

    // Mobs comuns "somem" (despawn) quando o jogador vai para longe, para o mundo não lotar.
    // O morador é uma pessoa da vila: ele nunca deve sumir sozinho.
    @Override
    public boolean removeWhenFarAway(double distanceToClosestPlayer) {
        return false;
    }
}
