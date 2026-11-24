package com.villagemod.world;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.villagemod.core.construction.Building;
import com.villagemod.core.construction.ConstructionSite;
import com.villagemod.core.work.WorkTask;
import com.villagemod.core.work.WorkplaceState;
import com.villagemod.core.village.BlockCoord;
import com.villagemod.core.village.Village;
import com.villagemod.core.village.VillageChest;
import com.villagemod.core.village.VillageManager;
import com.villagemod.registry.ModRegistry;
import net.minecraft.core.UUIDUtil;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

// Salva as vilas no arquivo do mundo (fica em <mundo>/data/villagemod/villages.dat).
// É a "ponte" entre o core (Java puro) e o sistema de salvamento do Minecraft.
//
// Regra importante: TODA mudança nas vilas passa por aqui e chama setDirty().
// setDirty() avisa o jogo "estes dados mudaram, salve no próximo salvamento".
// Sem isso, a mudança se perde ao fechar o mundo.
public class VillageSavedData extends SavedData {

    // CODEC: a "receita" de como transformar os dados em arquivo salvo e vice-versa.
    // Cada fieldOf("nome") vira um campo no arquivo; forGetter diz de onde ler o valor ao salvar;
    // apply(..., ::new) diz como montar o objeto de volta ao carregar.

    // Um baú da vila: {x: 1, y: 64, z: -3, items: {"minecraft:oak_log": 12}}.
    // "items" é opcional: baús salvos na primeira versão da H3.3 só tinham x, y, z.
    private static final Codec<VillageChest> CHEST_CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.INT.fieldOf("x").forGetter(chest -> chest.pos().x()),
            Codec.INT.fieldOf("y").forGetter(chest -> chest.pos().y()),
            Codec.INT.fieldOf("z").forGetter(chest -> chest.pos().z()),
            Codec.unboundedMap(Codec.STRING, Codec.INT).optionalFieldOf("items", Map.of()).forGetter(VillageChest::items)
    ).apply(instance, (x, y, z, items) -> new VillageChest(new BlockCoord(x, y, z), items)));

    // Uma obra: {blueprint: "villagemod:small_house", x: .., y: .., z: .., progress: 42, priority: 5}.
    private static final Codec<ConstructionSite> SITE_CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.STRING.fieldOf("blueprint").forGetter(ConstructionSite::blueprintId),
            Codec.INT.fieldOf("x").forGetter(site -> site.origin().x()),
            Codec.INT.fieldOf("y").forGetter(site -> site.origin().y()),
            Codec.INT.fieldOf("z").forGetter(site -> site.origin().z()),
            Codec.INT.optionalFieldOf("progress", 0).forGetter(ConstructionSite::progress),
            Codec.INT.optionalFieldOf("priority", WorkTask.DEFAULT_PRIORITY).forGetter(ConstructionSite::priority),
            // Saves antigos não tinham "started": essas obras já estavam andando, então contam como começadas.
            Codec.BOOL.optionalFieldOf("started", true).forGetter(ConstructionSite::started),
            // H5.5: por que a vila escolheu a obra ("" = pedida pelo jogador, ou save antigo).
            Codec.STRING.optionalFieldOf("reason", "").forGetter(ConstructionSite::reason)
    ).apply(instance, (blueprint, x, y, z, progress, priority, started, reason) ->
            new ConstructionSite(blueprint, new BlockCoord(x, y, z), progress, priority, started, reason)));

    // Um prédio pronto (H4.4): {blueprint: "villagemod:test_house_1", x: .., y: .., z: ..}.
    private static final Codec<Building> BUILDING_CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.STRING.fieldOf("blueprint").forGetter(Building::blueprintId),
            Codec.INT.fieldOf("x").forGetter(building -> building.origin().x()),
            Codec.INT.fieldOf("y").forGetter(building -> building.origin().y()),
            Codec.INT.fieldOf("z").forGetter(building -> building.origin().z())
    ).apply(instance, (blueprint, x, y, z) -> new Building(blueprint, new BlockCoord(x, y, z))));

    // Estado de um local de trabalho (H5.2): {priority: 5, progress: 1200}.
    private static final Codec<WorkplaceState> WORKPLACE_CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.INT.optionalFieldOf("priority", WorkTask.DEFAULT_PRIORITY).forGetter(WorkplaceState::priority),
            Codec.INT.optionalFieldOf("progress", 0).forGetter(WorkplaceState::progress)
    ).apply(instance, WorkplaceState::new));

    private static final Codec<Village> VILLAGE_CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.INT.fieldOf("id").forGetter(Village::id),
            Codec.STRING.fieldOf("name").forGetter(Village::name),
            Codec.STRING.fieldOf("dimension").forGetter(Village::dimension),
            Codec.INT.fieldOf("x").forGetter(Village::x),
            Codec.INT.fieldOf("y").forGetter(Village::y),
            Codec.INT.fieldOf("z").forGetter(Village::z),
            Codec.INT.fieldOf("radius").forGetter(Village::radius),
            // optionalFieldOf: se o campo não existir no arquivo (vilas salvas antes da H3.2),
            // usa a lista vazia em vez de dar erro. Assim mundos antigos continuam abrindo.
            UUIDUtil.CODEC.listOf().optionalFieldOf("residents", List.of()).forGetter(Village::residents),
            // Baús da H3.3, também opcionais para os mundos salvos antes dela.
            CHEST_CODEC.listOf().optionalFieldOf("chests", List.of()).forGetter(Village::chests),
            // Obras da H4.2 (opcionais para mundos salvos antes dela). O antigo campo "builder"
            // (construtor fixo) não existe mais: quem trabalha é decidido pelo quadro de tarefas.
            // Saves antigos com "builder" continuam abrindo: campos desconhecidos são ignorados.
            SITE_CODEC.listOf().optionalFieldOf("sites", List.of()).forGetter(Village::sites),
            // Tipo de cada morador: {"<uuid>": "man"}. As chaves de um mapa salvo precisam ser texto,
            // por isso o UUID vai no formato de texto (STRING_CODEC).
            Codec.unboundedMap(UUIDUtil.STRING_CODEC, Codec.STRING).optionalFieldOf("resident_kinds", Map.of())
                    .forGetter(Village::residentKinds),
            // Prédios prontos da H4.4 (opcional para mundos salvos antes dela).
            BUILDING_CODEC.listOf().optionalFieldOf("buildings", List.of()).forGetter(Village::buildings),
            // H4.5: a vila constrói sozinha? (ligado por padrão, também nos mundos antigos)
            Codec.BOOL.optionalFieldOf("auto_build", true).forGetter(Village::autoBuild),
            // H5.1: dias sem comer de cada morador ({"<uuid>": 2}) e o dia da última refeição.
            Codec.unboundedMap(UUIDUtil.STRING_CODEC, Codec.INT).optionalFieldOf("hungry_days", Map.of())
                    .forGetter(Village::hungryDays),
            Codec.LONG.optionalFieldOf("last_meal_day", -1L).forGetter(Village::lastMealDay),
            // H5.2: locais de trabalho {"work:villagemod:e_fac_bread@1,64,2": {priority: 5, progress: 1200}}.
            // (16 campos: é o máximo de um RecordCodecBuilder. O próximo campo vai precisar agrupar alguns.)
            Codec.unboundedMap(Codec.STRING, WORKPLACE_CODEC).optionalFieldOf("workplaces", Map.of())
                    .forGetter(Village::workplaces)
    ).apply(instance, (id, name, dimension, x, y, z, radius, residents, chests, sites, kinds, buildings, autoBuild,
                       hungryDays, lastMealDay, workplaces) ->
            new Village(id, name, dimension, x, y, z, radius, residents, chests, sites, kinds, buildings, autoBuild,
                    hungryDays, lastMealDay, workplaces)));

    // O arquivo inteiro: a lista de vilas e o próximo id.
    private static final Codec<VillageSavedData> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            VILLAGE_CODEC.listOf().fieldOf("villages").forGetter(data -> data.manager.all()),
            Codec.INT.fieldOf("next_id").forGetter(data -> data.manager.nextId())
    ).apply(instance, (villages, nextId) -> new VillageSavedData(new VillageManager(villages, nextId))));

    // Identificação do arquivo para o jogo. O último parâmetro (DataFixTypes) serve para o
    // Minecraft converter arquivos antigos entre versões; mods normalmente passam null.
    private static final SavedDataType<VillageSavedData> TYPE = new SavedDataType<>(
            ModRegistry.id("villages"), VillageSavedData::new, CODEC, null);

    private final VillageManager manager;

    // Mundo sem vilas ainda (primeira vez que o mod roda neste mundo).
    public VillageSavedData() {
        this(new VillageManager());
    }

    private VillageSavedData(VillageManager manager) {
        this.manager = manager;
    }

    // Pega os dados de vilas do servidor: carrega do arquivo, ou cria vazio se não existir.
    // Fica no armazenamento do SERVIDOR (e não de uma dimensão), assim vilas de todas as
    // dimensões ficam num lugar só.
    public static VillageSavedData get(MinecraftServer server) {
        return server.getDataStorage().computeIfAbsent(TYPE);
    }

    public Village found(String name, String dimension, int x, int y, int z) {
        Village village = manager.found(name, dimension, x, y, z);
        setDirty();
        return village;
    }

    public Optional<Village> abandonByMarker(String dimension, int x, int y, int z) {
        Optional<Village> village = manager.abandonByMarker(dimension, x, y, z);
        if (village.isPresent()) {
            setDirty();
        }
        return village;
    }

    public void addResident(Village village, UUID resident) {
        village.addResident(resident);
        setDirty();
    }

    // Morador novo já com o tipo ("man", "woman", "child"), para o painel contar adultos e crianças.
    public void addResident(Village village, UUID resident, String kind) {
        village.addResident(resident, kind);
        setDirty();
    }

    public void setResidentKind(Village village, UUID resident, String kind) {
        if (!kind.equals(village.residentKinds().get(resident))) {
            village.setResidentKind(resident, kind);
            setDirty();
        }
    }

    public Optional<Village> removeResident(UUID resident) {
        Optional<Village> village = manager.removeResident(resident);
        if (village.isPresent()) {
            setDirty();
        }
        return village;
    }

    public Optional<Village> findById(int id) {
        return manager.findById(id);
    }

    public Optional<Village> findContaining(String dimension, int x, int z) {
        return manager.findContaining(dimension, x, z);
    }

    // Liga/desliga um baú da vila. Devolve true se agora ele é baú da vila.
    public boolean toggleChest(Village village, BlockCoord chest) {
        boolean marked;
        if (village.hasChest(chest)) {
            village.removeChest(chest);
            marked = false;
        } else {
            village.addChest(chest);
            marked = true;
        }
        setDirty();
        return marked;
    }

    public void addChest(Village village, BlockCoord chest) {
        village.addChest(chest);
        setDirty();
    }

    public void removeChest(Village village, BlockCoord chest) {
        village.removeChest(chest);
        setDirty();
    }

    // ---- Obras (H4.2) ----

    public ConstructionSite startConstruction(Village village, String blueprintId, BlockCoord origin) {
        return startConstruction(village, blueprintId, origin, "");
    }

    // "reason": por que a vila escolheu esta obra (veja BuildingPlanner); "" = pedida pelo jogador.
    public ConstructionSite startConstruction(Village village, String blueprintId, BlockCoord origin, String reason) {
        // Toda obra nova entra na fila SEM começar: o VillageWork começa quando houver 100% do material.
        ConstructionSite site = new ConstructionSite(blueprintId, origin, 0, WorkTask.DEFAULT_PRIORITY, false, reason);
        village.addSite(site);
        setDirty();
        return site;
    }

    public void markStarted(ConstructionSite site) {
        if (!site.started()) {
            site.markStarted();
            setDirty();
        }
    }

    public void setProgress(ConstructionSite site, int progress) {
        if (site.progress() != progress) {
            site.setProgress(progress);
            setDirty();
        }
    }

    // A obra acabou: sai da fila e vira um prédio pronto (se era melhoria, substitui o prédio antigo).
    public void finishConstruction(Village village, ConstructionSite site) {
        village.removeSite(site);
        village.addBuilding(new Building(site.blueprintId(), site.origin()));
        setDirty();
    }

    // Registra um prédio pronto sem obra (usado pelo /village build, que coloca tudo de uma vez).
    public void addBuilding(Village village, Building building) {
        village.addBuilding(building);
        setDirty();
    }

    // Liga/desliga a construção automática da vila (H4.5).
    public void setAutoBuild(Village village, boolean autoBuild) {
        village.setAutoBuild(autoBuild);
        setDirty();
    }

    // ---- Refeição do dia (H5.1) ----

    public void recordMeal(Village village, List<UUID> fed, List<UUID> hungry, long day) {
        village.recordMeal(fed, hungry, day);
        setDirty();
    }

    public void setLastMealDay(Village village, long day) {
        village.setLastMealDay(day);
        setDirty();
    }

    // O jogador mudou a prioridade de uma obra no painel.
    // Muda a prioridade da tarefa de trabalho de um local (H5.2).
    public void setWorkPriority(Village village, Building building, int priority) {
        WorkplaceState state = village.workplace(building);
        if (state.priority() != WorkTask.clampPriority(priority)) {
            state.setPriority(priority);
            setDirty();
        }
    }

    // Guarda o progresso da produção de um local (H5.2).
    public void setWorkProgress(Village village, Building building, int progress) {
        WorkplaceState state = village.workplace(building);
        if (state.progress() != progress) {
            state.setProgress(progress);
            setDirty();
        }
    }

    public void setPriority(ConstructionSite site, int priority) {
        if (site.priority() != WorkTask.clampPriority(priority)) {
            site.setPriority(priority);
            setDirty();
        }
    }

    // Atualiza a cópia do conteúdo de um baú. Só marca para salvar se algo mudou.
    public void updateChestItems(VillageChest chest, Map<String, Integer> items) {
        if (chest.updateItems(items)) {
            setDirty();
        }
    }

    public Optional<Village> findByMarker(String dimension, int x, int y, int z) {
        return manager.findByMarker(dimension, x, y, z);
    }

    public List<Village> all() {
        return manager.all();
    }
}
