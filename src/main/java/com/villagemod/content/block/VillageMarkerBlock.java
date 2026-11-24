package com.villagemod.content.block;

import com.villagemod.content.entity.SettlerEntity;
import com.villagemod.core.village.BlockCoord;
import com.villagemod.core.village.Village;
import com.villagemod.registry.ModEntities;
import com.villagemod.core.village.VillageNames;
import com.villagemod.debug.VillageDebug;
import com.villagemod.network.OpenVillageViewPayload;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import com.villagemod.world.VillageSavedData;
import com.villagemod.core.construction.BlueprintLibrary;
import com.villagemod.core.construction.BuildingPlanner;
import com.villagemod.world.ConstructionPlans;
import com.villagemod.world.VillageChests;
import com.villagemod.world.VillagePlanner;
import com.villagemod.core.village.SettlerKind;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.Container;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.BlockHitResult;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ThreadLocalRandom;

// O Marco da Vila: colocar este bloco funda uma vila.
// É uma classe de bloco própria: ela "estende" Block, ou seja, herda tudo de um bloco
// normal e só muda o que queremos: o que acontece ao colocar, clicar e quebrar.
// As vilas ficam salvas no mundo pelo VillageSavedData (H3.1).
public class VillageMarkerBlock extends Block {

    // A distância máxima do marco em que os primeiros moradores nascem.
    private static final int SPAWN_SPREAD = 4;

    public VillageMarkerBlock(Properties properties) {
        super(properties);
    }

    // Chamado quando alguém coloca o bloco.
    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);

        // Este método roda nos DOIS lados: no cliente (sua tela) e no servidor (que manda no mundo).
        // Os dados da vila são do servidor, então no cliente não fazemos nada.
        if (!(level instanceof ServerLevel serverLevel)) {
            return;
        }

        // Nome que nenhuma outra vila do mundo tem.
        String name = VillageNames.uniqueName(ThreadLocalRandom.current(),
                villages(serverLevel).all().stream().map(Village::name).toList());
        Village village = villages(serverLevel).found(name, dimensionId(serverLevel), pos.getX(), pos.getY(), pos.getZ());

        // O primeiro baú da vila, em cima do marco, já ligado a ela.
        BlockPos chestPos = placeVillageChest(serverLevel, village, pos, placer);

        // Os primeiros moradores chegam junto com a fundação: SEMPRE 2 adultos (homem ou mulher,
        // sorteado) e 1 criança. Assim toda vila tem 2 construtores desde o começo.
        ThreadLocalRandom random = ThreadLocalRandom.current();
        spawnResident(serverLevel, village, pos, random.nextBoolean() ? SettlerKind.MAN : SettlerKind.WOMAN);
        spawnResident(serverLevel, village, pos, random.nextBoolean() ? SettlerKind.MAN : SettlerKind.WOMAN);
        spawnResident(serverLevel, village, pos, SettlerKind.CHILD);

        // Kit inicial: o baú já vem com o material da primeira casa.
        if (chestPos != null) {
            fillStarterChest(serverLevel, village, chestPos);
        }

        VillageDebug.refresh(serverLevel.getServer()); // atualiza o desenho de quem está com o debug ligado

        // Avisa todos os jogadores desta dimensão.
        broadcast(serverLevel, Component.translatable("message.villagemod.village_founded", name));

        // A vila já escolhe as primeiras obras (sem esperar os 30 segundos do planejador).
        // Com o kit do baú, a casa e a padaria começam juntas.
        VillagePlanner.plan(serverLevel.getServer(), village);
    }

    // Coloca um baú no bloco de cima do marco e liga ele à vila.
    // Se o espaço estiver ocupado (por exemplo, o marco foi colocado embaixo de um teto), não coloca.
    // Devolve a posição do baú, ou null se não deu para colocar.
    @Nullable
    private static BlockPos placeVillageChest(ServerLevel level, Village village, BlockPos marker, @Nullable LivingEntity placer) {
        BlockPos chestPos = marker.above();
        if (!level.getBlockState(chestPos).canBeReplaced()) {
            return null;
        }
        BlockState chest = Blocks.CHEST.defaultBlockState();
        if (placer != null) {
            // A frente do baú (a fechadura) fica virada para quem colocou o marco.
            chest = chest.setValue(ChestBlock.FACING, placer.getDirection().getOpposite());
        }
        level.setBlockAndUpdate(chestPos, chest);
        villages(level).addChest(village, new BlockCoord(chestPos.getX(), chestPos.getY(), chestPos.getZ()));
        return chestPos;
    }

    // Plantas que SEMPRE entram no kit inicial, além da primeira casa (pedido do usuário).
    private static final List<String> STARTER_BLUEPRINTS = List.of("villagemod:e_fac_bread", "villagemod:e_fac_wheat"); // padaria e campo de trigo

    // Enche o baú com TODOS os itens das primeiras obras da vila:
    //  - a primeira casa: pergunta ao mesmo BuildingPlanner que o VillagePlanner usa (com os moradores
    //    que acabaram de chegar e nenhum prédio), então o kit combina com a casa que será construída,
    //    mesmo se as plantas mudarem;
    //  - as plantas da lista STARTER_BLUEPRINTS (a padaria e o campo de trigo).
    // Se não couber tudo no baú, o resto cai no chão em cima dele.
    private static void fillStarterChest(ServerLevel level, Village village, BlockPos chestPos) {
        if (!(level.getBlockEntity(chestPos) instanceof Container chest)) {
            return;
        }
        MinecraftServer server = level.getServer();
        List<String> blueprints = new ArrayList<>();
        BuildingPlanner.next(
                        village.residents().size(), List.of(), BlueprintLibrary.all(),
                        id -> ConstructionPlans.get(server, id).map(ConstructionPlans.Plan::beds).orElse(0),
                        building -> false)
                .ifPresent(decision -> blueprints.add(decision.blueprint().id()));
        blueprints.addAll(STARTER_BLUEPRINTS);

        // Soma os itens de todas as plantas (LinkedHashMap mantém a ordem: casa primeiro).
        Map<Item, Integer> kit = new LinkedHashMap<>();
        for (String id : blueprints) {
            ConstructionPlans.get(server, id).ifPresent(plan ->
                    ConstructionPlans.totalNeeds(plan).forEach((item, amount) -> kit.merge(item, amount, Integer::sum)));
        }

        kit.forEach((item, amount) -> {
            int stored = VillageChests.put(chest, item, amount);
            // O que sobrou vai para o chão, em pilhas do tamanho máximo do item.
            int left = amount - stored;
            while (left > 0) {
                ItemStack stack = new ItemStack(item);
                int n = Math.min(left, stack.getMaxStackSize());
                stack.setCount(n);
                Block.popResource(level, chestPos.above(), stack);
                left -= n;
            }
        });
    }

    // Faz nascer um morador num lugar aleatório perto do marco, já como morador da vila.
    private static void spawnResident(ServerLevel level, Village village, BlockPos marker, SettlerKind kind) {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        int x = marker.getX() + random.nextInt(-SPAWN_SPREAD, SPAWN_SPREAD + 1);
        int z = marker.getZ() + random.nextInt(-SPAWN_SPREAD, SPAWN_SPREAD + 1);
        // Heightmap: "qual é o primeiro bloco livre de cima para baixo nesta coluna?"
        // MOTION_BLOCKING_NO_LEAVES ignora folhas, para ele não nascer em cima de uma árvore.
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);

        // spawn(...) cria a entidade, chama o finalizeSpawn (onde ele sorteia nome e tipo),
        // roda a nossa função (settler -> joinVillage) e só então coloca ele no mundo.
        SettlerEntity settler = ModEntities.SETTLER.spawn(level, s -> {
                    s.assignKind(kind); // o tipo da fundação (2 adultos + 1 criança), não o sorteado
                    s.joinVillage(village);
                },
                new BlockPos(x, y, z), EntitySpawnReason.MOB_SUMMONED, false, false);
        if (settler != null) {
            villages(level).addResident(village, settler.getUUID(), settler.getKind().id());
        }
    }

    // Chamado quando alguém clica com o botão direito no bloco (sem item especial na mão).
    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (level instanceof ServerLevel serverLevel) {
            Optional<Village> village = villages(serverLevel)
                    .findByMarker(dimensionId(serverLevel), pos.getX(), pos.getY(), pos.getZ());
            if (village.isEmpty()) {
                // Pode acontecer com marcos colocados antes da H3.1 (quando as vilas não eram salvas),
                // ou colocados com comando (/setblock não chama o setPlacedBy).
                player.sendSystemMessage(Component.translatable("message.villagemod.village_unknown"));
            } else if (player instanceof ServerPlayer serverPlayer) {
                // Pede ao cliente do jogador para abrir a visão isométrica desta vila.
                // (O servidor não pode mexer na câmera: ela só existe no cliente. Por isso o pacote.)
                ServerPlayNetworking.send(serverPlayer, OpenVillageViewPayload.of(village.get()));
            }
        }
        // SUCCESS: o clique foi "usado" (o braço balança e o jogo não tenta colocar um bloco ali).
        return InteractionResult.SUCCESS;
    }

    // Chamado (só no servidor) quando o bloco some do mundo por qualquer motivo:
    // quebrado por um jogador, explosão, comando /setblock...
    @Override
    protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean movedByPiston) {
        super.affectNeighborsAfterRemoval(state, level, pos, movedByPiston);

        villages(level).abandonByMarker(dimensionId(level), pos.getX(), pos.getY(), pos.getZ())
                .ifPresent(village -> {
                    broadcast(level, Component.translatable("message.villagemod.village_abandoned", village.name()));
                    VillageDebug.refresh(level.getServer());
                });
    }

    private static VillageSavedData villages(ServerLevel level) {
        return VillageSavedData.get(level.getServer());
    }

    // A dimensão como texto ("minecraft:overworld"), que é como o core guarda.
    private static String dimensionId(ServerLevel level) {
        return level.dimension().identifier().toString();
    }

    // Manda uma mensagem no chat para todos os jogadores de uma dimensão.
    private static void broadcast(ServerLevel level, Component message) {
        level.players().forEach(player -> player.sendSystemMessage(message));
    }
}
