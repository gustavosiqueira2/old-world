package com.villagemod.content.entity;

import java.util.Optional;
import com.mojang.serialization.Codec;
import com.villagemod.content.item.BedAssignerItem;
import com.villagemod.core.village.SettlerDialogue;
import com.villagemod.core.village.SettlerKind;
import com.villagemod.core.village.Village;
import com.villagemod.world.VillageSavedData;
import com.villagemod.core.village.SettlerNames;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.MoveTowardsRestrictionGoal;
import net.minecraft.world.entity.ai.goal.OpenDoorGoal;
import net.minecraft.world.entity.ai.goal.PanicGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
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

    // Raio (em blocos) em volta da cama em que o morador SEM VILA passeia de dia.
    private static final int BED_HOME_RADIUS = 16;

    // Valor de villageId que significa "não pertence a nenhuma vila".
    public static final int NO_VILLAGE = -1;

    // De quantos em quantos ticks ele confere se a vila dele ainda existe (100 ticks = 5 segundos).
    private static final int VILLAGE_CHECK_INTERVAL = 100;

    // A cama deste morador (a cabeceira), ou null se ele ainda não tem cama.
    // Só o servidor usa isto (a IA roda no servidor), então não precisa ser sincronizado.
    @Nullable
    private BlockPos bedPos;

    // A vila deste morador: o id, o centro (posição do marco) e o raio.
    // O centro e o raio ficam copiados aqui para a IA não precisar procurar a vila a cada passo.
    private int villageId = NO_VILLAGE;
    @Nullable
    private BlockPos villageCenter;
    private int villageRadius;

    // O que o morador está CARREGANDO (o construtor leva os blocos do baú até a obra).
    // LinkedHashMap mantém a ordem em que ele pegou as coisas.
    public static final int CARRY_CAPACITY = 64;
    private final Map<Item, Integer> carried = new LinkedHashMap<>();
    // Para salvar: {"minecraft:oak_planks": 20}.
    private static final Codec<Map<String, Integer>> CARRIED_CODEC = Codec.unboundedMap(Codec.STRING, Codec.INT);

    public SettlerEntity(EntityType<? extends SettlerEntity> type, Level level) {
        super(type, level);
        // O item na mão é só para mostrar o que ele vai colocar; quem cai ao morrer são os itens
        // carregados (veja die). Sem isto, o item da mão cairia duplicado às vezes.
        setDropChance(EquipmentSlot.MAINHAND, 0.0f);
        // Moradores sabem usar portas: o pathfinding pode planejar caminhos ATRAVÉS de portas
        // (o OpenDoorGoal, em registerGoals, abre a porta quando ele chega nela).
        // Sem isto, o construtor podia ficar preso dentro da casa que acabou de construir.
        getNavigation().setCanOpenDoors(true);
    }

    // ---- Trabalho (H5.2) ----

    // Está NO POSTO de um local de trabalho agora? Quem liga/desliga é o WorkGoal; quem lê é a
    // produção (Workplaces.tick). Não é salvo: ao abrir o mundo ele anda até o posto de novo.
    private boolean atWorkstation;

    public boolean isAtWorkstation() {
        return atWorkstation;
    }

    public void setAtWorkstation(boolean atWorkstation) {
        this.atWorkstation = atWorkstation;
    }

    // H5.4: a plantação que este fazendeiro escolheu cuidar agora (null = nenhuma). Os outros
    // fazendeiros do mesmo campo leem isto para não escolherem a mesma. Não é salvo.
    @Nullable
    private BlockPos workTarget;

    @Nullable
    public BlockPos getWorkTarget() {
        return workTarget;
    }

    public void setWorkTarget(@Nullable BlockPos workTarget) {
        this.workTarget = workTarget;
    }

    // Moradores NÃO pisoteiam a terra arada. No vanilla, cair (ou pular) em cima da terra arada
    // pode virar terra, e a plantação de cima "pula" com itens; o fazendeiro andando pelo campo
    // estragava o campo e soltava trigo e sementes no chão. Pousar na terra arada só zera a queda.
    @Override
    protected void checkFallDamage(double ya, boolean onGround, net.minecraft.world.level.block.state.BlockState onState,
                                   BlockPos pos) {
        if (onGround && onState.is(net.minecraft.world.level.block.Blocks.FARMLAND)) {
            resetFallDistance();
            return;
        }
        super.checkFallDamage(ya, onGround, onState, pos);
    }

    // ---- Itens carregados ----

    public int carriedCount() {
        return carried.values().stream().mapToInt(Integer::intValue).sum();
    }

    public int carriedAmount(Item item) {
        return carried.getOrDefault(item, 0);
    }

    public Map<Item, Integer> carriedItems() {
        return Collections.unmodifiableMap(carried);
    }

    // Guarda até "amount" itens, respeitando a capacidade. Devolve quantos guardou de verdade.
    public int addCarried(Item item, int amount) {
        int added = Math.min(amount, CARRY_CAPACITY - carriedCount());
        if (added > 0) {
            carried.merge(item, added, Integer::sum);
        }
        return added;
    }

    // Tira "amount" itens do que carrega (ao colocar um bloco, ou ao guardar num baú).
    public void removeCarried(Item item, int amount) {
        int left = carriedAmount(item) - amount;
        if (left > 0) {
            carried.put(item, left);
        } else {
            carried.remove(item);
        }
    }

    @Nullable
    public BlockPos getBedPos() {
        return bedPos;
    }

    public int getVillageId() {
        return villageId;
    }

    // Centro da vila (o marco), ou null se ele não tem vila.
    @Nullable
    public BlockPos getVillageCenter() {
        return villageCenter;
    }

    public int getVillageRadius() {
        return villageRadius;
    }

    // Dá uma cama ao morador.
    public void assignBed(BlockPos bed) {
        this.bedPos = bed.immutable();
        updateHome();
    }

    // Faz o morador pertencer a uma vila.
    public void joinVillage(Village village) {
        this.villageId = village.id();
        this.villageCenter = new BlockPos(village.x(), village.y(), village.z());
        this.villageRadius = village.radius();
        updateHome();
    }

    // Está com fome (não comeu na última refeição da vila)? Com fome ele trabalha na metade da
    // velocidade (H5.6). Só no servidor; sem vila, nunca.
    public boolean isHungry() {
        return villageId != NO_VILLAGE && level() instanceof ServerLevel serverLevel
                && VillageSavedData.get(serverLevel.getServer()).findById(villageId)
                        .map(village -> village.isHungry(getUUID())).orElse(false);
    }

    // Vai EMBORA da vila para sempre (H5.6: passou dias demais sem comer). Larga o que carregava
    // no chão, solta uma nuvem de fumaça e some do mundo. Quem chama já tirou ele da lista da vila.
    public void leaveForever() {
        if (level() instanceof ServerLevel serverLevel) {
            carried.forEach((item, count) -> spawnAtLocation(serverLevel, new ItemStack(item, count)));
            carried.clear();
            serverLevel.sendParticles(net.minecraft.core.particles.ParticleTypes.POOF,
                    getX(), getY() + 1, getZ(), 12, 0.3, 0.5, 0.3, 0.02);
        }
        leaveVillage();
        discard();
    }

    // O morador fica sem vila (por exemplo, a vila foi abandonada).
    public void leaveVillage() {
        this.villageId = NO_VILLAGE;
        this.villageCenter = null;
        updateHome();
    }

    // Decide onde é a "casa" do morador. setHomeTo é do próprio jogo: o passeio aleatório só
    // escolhe destinos dentro desse raio, e o MoveTowardsRestrictionGoal traz ele de volta se sair.
    //   com vila -> o centro da vila, com o raio da vila (ele não sai da vila)
    //   sem vila, com cama -> em volta da cama
    //   sem nada -> livre
    private void updateHome() {
        if (villageCenter != null) {
            setHomeTo(villageCenter, villageRadius);
        } else if (bedPos != null) {
            setHomeTo(bedPos, BED_HOME_RADIUS);
        } else {
            clearHome();
        }
    }

    // Atributos: os "números" da entidade. São registrados no ModEntities.
    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 20.0)      // 10 corações, igual ao jogador
                .add(Attributes.MOVEMENT_SPEED, 0.25) // mesma velocidade de um porco ou vaca
                // Até onde o pathfinding procura caminho (o padrão é 16 blocos). A vila tem raio 32:
                // com 16, o caminho do baú até uma obra do outro lado da vila falhava e ele "travava".
                .add(Attributes.FOLLOW_RANGE, 64.0);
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

    // Público para os testes automáticos escolherem o tipo (o sorteio pode dar criança, que não trabalha).
    public void setKind(SettlerKind kind) {
        this.entityData.set(KIND, kind.ordinal());
        // SCALE é um atributo do jogo que aumenta ou diminui o mob inteiro (desenho e colisão).
        this.getAttribute(Attributes.SCALE).setBaseValue(kind.scale());
    }

    // Troca o tipo E sorteia um nome que combine com ele (o nome do finalizeSpawn era do tipo sorteado).
    // Usado na fundação da vila, que sempre começa com 2 adultos e 1 criança.
    public void assignKind(SettlerKind kind) {
        setKind(kind);
        setCustomName(Component.literal(SettlerNames.randomName(kind, ThreadLocalRandom.current())));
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
        output.putInt("village_id", villageId);
        output.storeNullable("village_center", BlockPos.CODEC, villageCenter);
        output.putInt("village_radius", villageRadius);
        Map<String, Integer> carriedIds = new LinkedHashMap<>();
        carried.forEach((item, count) -> carriedIds.put(BuiltInRegistries.ITEM.getKey(item).toString(), count));
        output.store("carried", CARRIED_CODEC, carriedIds);
    }

    // CARREGAR: lê de volta o que foi salvo acima, quando o mundo abre.
    @Override
    protected void readAdditionalSaveData(ValueInput input) {
        super.readAdditionalSaveData(input);
        setKind(SettlerKind.fromId(input.getStringOr("kind", SettlerKind.MAN.id())));
        int variant = input.getIntOr("variant", 0);
        // Garante que o número está dentro do limite (caso o número de texturas diminua um dia).
        this.entityData.set(VARIANT, Math.floorMod(variant, SettlerKind.TEXTURE_VARIANTS));
        // read devolve um Optional: "talvez tenha valor". orElse(null): se não tiver, fica null.
        this.bedPos = input.read("bed", BlockPos.CODEC).orElse(null);
        this.villageId = input.getIntOr("village_id", NO_VILLAGE);
        this.villageCenter = input.read("village_center", BlockPos.CODEC).orElse(null);
        this.villageRadius = input.getIntOr("village_radius", 0);
        if (villageId == NO_VILLAGE) {
            villageCenter = null;
        }
        updateHome();
        carried.clear();
        input.read("carried", CARRIED_CODEC).orElse(Map.of()).forEach((id, count) -> {
            Identifier identifier = Identifier.tryParse(id);
            if (identifier != null && BuiltInRegistries.ITEM.containsKey(identifier)) {
                carried.put(BuiltInRegistries.ITEM.getValue(identifier), count);
            }
        });
    }

    // Roda a cada tick (20 vezes por segundo), nos dois lados.
    @Override
    public void tick() {
        super.tick();
        // Rede de segurança: deitado, mas já é dia (ex.: o mundo foi salvo de noite e reaberto de dia)?
        // Levanta. Sem isto, ele ficaria deitado para sempre, porque o SleepInBedGoal (que é quem
        // acorda ele de manhã) só volta a rodar à noite.
        if (isSleeping() && level() instanceof ServerLevel && level().isBrightOutside()) {
            stopSleeping();
        }
        // De tempos em tempos, no servidor: a minha vila ainda existe? Se o marco foi quebrado
        // enquanto eu estava longe (num chunk não carregado), é aqui que eu descubro.
        if (villageId != NO_VILLAGE && tickCount % VILLAGE_CHECK_INTERVAL == 0
                && level() instanceof ServerLevel serverLevel) {
            Optional<Village> village = VillageSavedData.get(serverLevel.getServer()).findById(villageId);
            if (village.isEmpty()) {
                leaveVillage();
            } else if (!village.get().residents().contains(getUUID())) {
                // A vila me tirou da lista enquanto eu estava longe (H5.6: fui embora de fome).
                leaveForever();
            }
        }
    }

    // Chamado quando o morador morre.
    @Override
    public void die(DamageSource damageSource) {
        super.die(damageSource);
        // Os itens que ele carregava caem no chão (não somem do jogo).
        if (level() instanceof ServerLevel serverLevel) {
            carried.forEach((item, count) -> spawnAtLocation(serverLevel, new ItemStack(item, count)));
            carried.clear();
        }
        if (villageId != NO_VILLAGE && level() instanceof ServerLevel serverLevel) {
            // Tira ele da lista da vila e avisa os jogadores da dimensão.
            VillageSavedData.get(serverLevel.getServer()).removeResident(getUUID()).ifPresent(village -> {
                Component message = Component.translatable("message.villagemod.settler_died", getName(), village.name());
                serverLevel.players().forEach(player -> player.sendSystemMessage(message));
            });
        }
    }

    // Goals (objetivos) são a IA do mob. A cada momento ele escolhe o objetivo
    // de MENOR número que puder rodar. Por isso a ordem importa: não se afogar vem antes de passear.
    @Override
    protected void registerGoals() {
        this.goalSelector.addGoal(0, new FloatGoal(this));                       // nada para não se afogar
        this.goalSelector.addGoal(1, new PanicGoal(this, 1.4));                  // corre quando apanha (acorda se estiver dormindo)
        this.goalSelector.addGoal(1, new OpenDoorGoal(this, true));              // abre portas no caminho (true = fecha depois)
        this.goalSelector.addGoal(2, new SleepInBedGoal(this));                  // à noite: vai para a cama e dorme
        this.goalSelector.addGoal(3, new GatherAtCenterGoal(this));              // fim da tarde: reunião no centro da vila
        this.goalSelector.addGoal(3, new BuildGoal(this));                       // de dia: o construtor trabalha nas obras
        this.goalSelector.addGoal(3, new WorkGoal(this));                        // de dia: quem tem vaga fica no posto (padaria...)
        // (Reunião e obra têm a mesma prioridade porque nunca acontecem na mesma hora.)
        // Se estiver longe de casa, volta (nunca deitado).
        this.goalSelector.addGoal(4, new MoveTowardsRestrictionGoal(this, 1.0) {
            @Override
            public boolean canUse() {
                return !isSleeping() && super.canUse();
            }
        });
        this.goalSelector.addGoal(5, new VillageStrollGoal(this));               // com vila: passeia DENTRO do raio
        // Sem vila: o passeio normal do Minecraft. A classe "anônima" (o { ... } depois do new)
        // muda só o canUse, para este passeio nunca rodar em quem tem vila.
        this.goalSelector.addGoal(6, new WaterAvoidingRandomStrollGoal(this, 1.0) {
            @Override
            public boolean canUse() {
                return getVillageCenter() == null && !isSleeping() && super.canUse();
            }
        });
        this.goalSelector.addGoal(7, new LookAtPlayerGoal(this, Player.class, 8.0f)); // olha para jogadores a até 8 blocos
        this.goalSelector.addGoal(8, new RandomLookAroundGoal(this));            // olha em volta quando está parado
    }

    // Mobs comuns "somem" (despawn) quando o jogador vai para longe, para o mundo não lotar.
    // O morador é uma pessoa da vila: ele nunca deve sumir sozinho.
    @Override
    public boolean removeWhenFarAway(double distanceToClosestPlayer) {
        return false;
    }
}
