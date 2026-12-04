package com.oldworld.world;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.mojang.logging.LogUtils;
import com.oldworld.core.construction.Blueprint;
import com.oldworld.core.construction.BlueprintLibrary;
import com.oldworld.core.construction.BlueprintRenames;
import com.oldworld.core.construction.Building;
import com.oldworld.core.construction.ConstructionSite;
import com.oldworld.core.work.WorkTask;
import com.oldworld.core.work.WorkplaceState;
import com.oldworld.core.village.BlockCoord;
import com.oldworld.core.village.Road;
import com.oldworld.core.village.Village;
import com.oldworld.core.village.VillageChest;
import com.oldworld.core.village.VillageManager;
import com.oldworld.registry.ModRegistry;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

// Salva as vilas no arquivo do mundo (fica em <mundo>/data/oldworld/villages.dat).
// É a "ponte" entre o core (Java puro) e o sistema de salvamento do Minecraft.
//
// Regra importante: TODA mudança nas vilas passa por aqui e chama setDirty().
// setDirty() avisa o jogo "estes dados mudaram, salve no próximo salvamento".
// Sem isso, a mudança se perde ao fechar o mundo.
public class VillageSavedData extends SavedData {

    private static final Logger LOGGER = LogUtils.getLogger();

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

    // Uma obra: {blueprint: "oldworld:e_house_simple_1", x: .., y: .., z: .., progress: 42, priority: 5}.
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
            Codec.STRING.optionalFieldOf("reason", "").forGetter(ConstructionSite::reason),
            // Ruas: giro da planta (0 = como foi desenhada) e, na melhoria, o canto do prédio que ela substitui.
            Codec.INT.optionalFieldOf("rotation", 0).forGetter(ConstructionSite::rotation),
            Codec.INT.listOf().optionalFieldOf("upgrade_of").forGetter(site -> java.util.Optional.ofNullable(site.upgradeOf())
                    .map(c -> List.of(c.x(), c.y(), c.z()))),
            // Campo de uma fazenda: o canto da fazenda (casa principal) a que ele pertence.
            Codec.INT.listOf().optionalFieldOf("linked_to").forGetter(site -> coordList(site.linkedTo())),
            // O número do prédio que a obra vai virar (saves antigos: 0, a vila dá um ao carregar).
            Codec.INT.optionalFieldOf("building_id", 0).forGetter(ConstructionSite::buildingId)
    ).apply(instance, (blueprint, x, y, z, progress, priority, started, reason, rotation, upgradeOf, linkedTo,
                       buildingId) -> {
        // BlueprintRenames.current: save antigo com nome velho de planta já carrega com o nome novo (H6.1).
        ConstructionSite site = new ConstructionSite(BlueprintRenames.current(blueprint), new BlockCoord(x, y, z), progress,
                priority, started, reason, rotation, coord(upgradeOf));
        site.setLinkedTo(coord(linkedTo));
        site.setBuildingId(buildingId);
        return site;
    }));

    // Uma posição salva como lista [x, y, z] (ou nada).
    private static java.util.Optional<List<Integer>> coordList(@Nullable BlockCoord c) {
        return java.util.Optional.ofNullable(c).map(v -> List.of(v.x(), v.y(), v.z()));
    }

    @Nullable
    private static BlockCoord coord(java.util.Optional<List<Integer>> list) {
        return list.filter(c -> c.size() == 3).map(c -> new BlockCoord(c.get(0), c.get(1), c.get(2))).orElse(null);
    }

    // Um prédio pronto (H4.4): {blueprint: "oldworld:e_house_simple_1", x: .., y: .., z: ..}.
    private static final Codec<Building> BUILDING_CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.STRING.fieldOf("blueprint").forGetter(Building::blueprintId),
            Codec.INT.fieldOf("x").forGetter(building -> building.origin().x()),
            Codec.INT.fieldOf("y").forGetter(building -> building.origin().y()),
            Codec.INT.fieldOf("z").forGetter(building -> building.origin().z()),
            Codec.INT.optionalFieldOf("rotation", 0).forGetter(Building::rotation),
            Codec.INT.listOf().optionalFieldOf("linked_to").forGetter(building -> coordList(building.linkedTo())),
            // O número de identidade (saves antigos: 0, a vila dá um ao carregar).
            Codec.INT.optionalFieldOf("id", 0).forGetter(Building::id)
    ).apply(instance, (blueprint, x, y, z, rotation, linkedTo, id) ->
            new Building(BlueprintRenames.current(blueprint), new BlockCoord(x, y, z), rotation, coord(linkedTo), id)));

    // Uma rua reta: {type, x1, z1, x2, z2, width}.
    private static final Codec<Road> ROAD_CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.STRING.fieldOf("type").forGetter(Road::type),
            Codec.INT.fieldOf("x1").forGetter(Road::x1),
            Codec.INT.fieldOf("z1").forGetter(Road::z1),
            Codec.INT.fieldOf("x2").forGetter(Road::x2),
            Codec.INT.fieldOf("z2").forGetter(Road::z2),
            Codec.INT.fieldOf("width").forGetter(Road::width)
    ).apply(instance, Road::new));

    // Estado de um local de trabalho (H5.2): {priority: 5, progress: 1200}.
    private static final Codec<WorkplaceState> WORKPLACE_CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.INT.optionalFieldOf("priority", WorkTask.DEFAULT_PRIORITY).forGetter(WorkplaceState::priority),
            Codec.INT.optionalFieldOf("progress", 0).forGetter(WorkplaceState::progress)
    ).apply(instance, WorkplaceState::new));

    // Os campos da vila. Um RecordCodecBuilder aceita no máximo 16 campos, por isso o VILLAGE_CODEC
    // junta este mapa com os campos novos (material...), tudo no mesmo nível do arquivo.
    // Saves antigos ainda têm "residents", "resident_kinds" e "hungry_days" (da época das entidades de
    // morador): campos desconhecidos são ignorados ao carregar, então eles somem no próximo salvamento.
    private static final MapCodec<Village> VILLAGE_FIELDS = RecordCodecBuilder.mapCodec(instance -> instance.group(
            Codec.INT.fieldOf("id").forGetter(Village::id),
            Codec.STRING.fieldOf("name").forGetter(Village::name),
            Codec.STRING.fieldOf("dimension").forGetter(Village::dimension),
            Codec.INT.fieldOf("x").forGetter(Village::x),
            Codec.INT.fieldOf("y").forGetter(Village::y),
            Codec.INT.fieldOf("z").forGetter(Village::z),
            Codec.INT.fieldOf("radius").forGetter(Village::radius),
            // optionalFieldOf: se o campo não existir no arquivo (mundos antigos), usa a lista vazia em vez
            // de dar erro. Baús da H3.3, opcionais para os mundos salvos antes dela.
            CHEST_CODEC.listOf().optionalFieldOf("chests", List.of()).forGetter(Village::chests),
            // Obras da H4.2 (opcionais para mundos salvos antes dela). O antigo campo "builder"
            // (construtor fixo) não existe mais: quem trabalha é decidido pelo quadro de tarefas.
            // Saves antigos com "builder" continuam abrindo: campos desconhecidos são ignorados.
            SITE_CODEC.listOf().optionalFieldOf("sites", List.of()).forGetter(Village::sites),
            // Prédios prontos da H4.4 (opcional para mundos salvos antes dela).
            BUILDING_CODEC.listOf().optionalFieldOf("buildings", List.of()).forGetter(Village::buildings),
            // H4.5: a vila constrói sozinha? (ligado por padrão, também nos mundos antigos)
            Codec.BOOL.optionalFieldOf("auto_build", false).forGetter(Village::autoBuild),
            // H5.1: o dia da última refeição.
            Codec.LONG.optionalFieldOf("last_meal_day", -1L).forGetter(Village::lastMealDay),
            // H5.2: locais de trabalho {"work:oldworld:e_fac_bread@1,64,2": {priority: 5, progress: 1200}}.
            Codec.unboundedMap(Codec.STRING, WORKPLACE_CODEC).optionalFieldOf("workplaces", Map.of())
                    .forGetter(Village::workplaces)
    ).apply(instance, (id, name, dimension, x, y, z, radius, chests, sites, buildings, autoBuild,
                       lastMealDay, workplaces) ->
            // Raio: vilas antigas (32) crescem para o raio padrão atual (ainda não existe vila com raio próprio).
            new Village(id, name, dimension, x, y, z, Math.max(radius, Village.DEFAULT_RADIUS), chests,
                    withoutRemovedSites(name, sites), withoutRemovedBuildings(name, buildings), autoBuild,
                    lastMealDay, migrateWorkplaces(workplaces))));

    public static final Codec<Village> VILLAGE_CODEC = RecordCodecBuilder.create(instance -> instance.group(
            VILLAGE_FIELDS.forGetter(village -> village),
            // Material de construção (número abstrato). Vilas antigas começam com 0.
            Codec.INT.optionalFieldOf("material", 0).forGetter(Village::material),
            // Ruas retas (vilas antigas: nenhuma).
            ROAD_CODEC.listOf().optionalFieldOf("roads", List.of()).forGetter(Village::roads),
            // WORKFORCE da vila (salvo; ao carregar é recalculado pelos prédios, veja recalculateWorkforce).
            Codec.INT.optionalFieldOf("workforce", Village.FOUNDING_WORKFORCE).forGetter(Village::workforce),
            // A vila ficou sem comida na última refeição? (vilas antigas: não)
            Codec.BOOL.optionalFieldOf("hungry", false).forGetter(Village::hungry),
            // A parte do workforce que vem do marco (vilas antigas: o padrão, 10).
            Codec.INT.optionalFieldOf("base_workforce", Village.FOUNDING_WORKFORCE).forGetter(Village::baseWorkforce),
            // O próximo número de identidade de prédio (vilas antigas: 1; ensureBuildingIds corrige).
            Codec.INT.optionalFieldOf("next_building_id", 1).forGetter(Village::nextBuildingId),
            // O estoque em memória {"minecraft:bread": 3} (vilas antigas: vazio).
            Codec.unboundedMap(Codec.STRING, Codec.INT).optionalFieldOf("storage", Map.of()).forGetter(Village::storage)
    ).apply(instance, (village, material, roads, workforce, hungry, baseWorkforce, nextBuildingId, storage) -> {
        village.setStorage(storage);
        village.setNextBuildingId(nextBuildingId);
        village.ensureBuildingIds(); // saves antigos: dá número a quem não tem
        village.setBaseWorkforce(baseWorkforce);
        village.setMaterial(material);
        village.setRoads(roads);
        village.setWorkforce(workforce);
        village.setHungry(hungry);
        return village;
    }));

    // O WORKFORCE certo da vila pelos prédios prontos: o do marco (baseWorkforce, padrão 10) mais o
    // "workforce" de cada prédio (a casa = 2).
    public static int expectedWorkforce(Village village) {
        int fromBuildings = village.buildings().stream()
                .mapToInt(building -> BlueprintLibrary.get(building.blueprintId()).map(Blueprint::workforce).orElse(0))
                .sum();
        return village.baseWorkforce() + fromBuildings;
    }

    // H6.1: obras e prédios de plantas APAGADAS saem da vila ao carregar (a planta não existe mais,
    // então ninguém conseguiria construir nem saber o tamanho). Avisa no log.
    private static List<ConstructionSite> withoutRemovedSites(String village, List<ConstructionSite> sites) {
        return sites.stream().filter(site -> {
            if (BlueprintRenames.removed(site.blueprintId())) {
                LOGGER.warn("Village {}: removed construction of deleted blueprint {}", village, site.blueprintId());
                return false;
            }
            return true;
        }).toList();
    }

    private static List<Building> withoutRemovedBuildings(String village, List<Building> buildings) {
        return buildings.stream().filter(building -> {
            if (BlueprintRenames.removed(building.blueprintId())) {
                LOGGER.warn("Village {}: removed building of deleted blueprint {}", village, building.blueprintId());
                return false;
            }
            return true;
        }).toList();
    }

    // As chaves dos locais de trabalho têm o id da planta dentro ("work:<planta>@x,y,z"): troca o nome velho.
    private static Map<String, WorkplaceState> migrateWorkplaces(Map<String, WorkplaceState> workplaces) {
        Map<String, WorkplaceState> migrated = new LinkedHashMap<>();
        workplaces.forEach((key, state) -> {
            if (!BlueprintRenames.removedKey(key)) {
                migrated.put(BlueprintRenames.currentKey(key), state);
            }
        });
        return migrated;
    }

    // O arquivo inteiro: a lista de vilas, o próximo id e as opções do mundo (construção instantânea).
    private static final Codec<VillageSavedData> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            VILLAGE_CODEC.listOf().fieldOf("villages").forGetter(data -> data.manager.all()),
            Codec.INT.fieldOf("next_id").forGetter(data -> data.manager.nextId()),
            Codec.BOOL.optionalFieldOf("instant_build", false).forGetter(data -> data.instantBuild)
    ).apply(instance, (villages, nextId, instantBuild) -> {
        VillageSavedData data = new VillageSavedData(new VillageManager(villages, nextId));
        data.instantBuild = instantBuild;
        return data;
    }));

    // Identificação do arquivo para o jogo. O último parâmetro (DataFixTypes) serve para o
    // Minecraft converter arquivos antigos entre versões; mods normalmente passam null.
    private static final SavedDataType<VillageSavedData> TYPE = new SavedDataType<>(
            ModRegistry.id("villages"), VillageSavedData::new, CODEC, null);

    private final VillageManager manager;
    // CONSTRUÇÃO INSTANTÂNEA (para testar): ligada, toda obra fica pronta na hora em que começa (depois de
    // pagar o material), sem o construtor. Vale para todas as vilas do mundo. Comando /village instantbuild.
    private boolean instantBuild;

    public boolean instantBuild() {
        return instantBuild;
    }

    public void setInstantBuild(boolean instantBuild) {
        this.instantBuild = instantBuild;
        setDirty();
    }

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

    // Recalcula o WORKFORCE da vila pelos prédios prontos e salva se mudou. Chamado sempre que um
    // prédio fica pronto (ou é trocado por uma melhoria), e ao abrir o mundo / dar /reload (o JSON de
    // uma planta pode ter mudado o "workforce"). Devolve quanto mudou (+2 = casa nova).
    // Muda a parte do workforce que vem do marco (usado pelos testes) e recalcula o total.
    public void setBaseWorkforce(Village village, int baseWorkforce) {
        village.setBaseWorkforce(baseWorkforce);
        recalculateWorkforce(village);
        setDirty();
    }

    public int recalculateWorkforce(Village village) {
        int before = village.workforce();
        int after = expectedWorkforce(village);
        if (before != after) {
            village.setWorkforce(after);
            setDirty();
        }
        return after - before;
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
        return startConstruction(village, blueprintId, origin, reason, 0, null);
    }

    // Com GIRO (ruas) e, na melhoria, o canto do prédio que a obra substitui.
    public ConstructionSite startConstruction(Village village, String blueprintId, BlockCoord origin, String reason,
                                              int rotation, @Nullable BlockCoord upgradeOf) {
        // Toda obra nova entra na fila SEM começar: o VillageWork começa quando houver 100% do material.
        ConstructionSite site = new ConstructionSite(blueprintId, origin, 0, WorkTask.DEFAULT_PRIORITY, false, reason,
                rotation, upgradeOf);
        // MELHORIA: a obra é do MESMO prédio, então usa o número dele (obra nova ganha um número ao entrar na vila).
        if (upgradeOf != null) {
            village.buildings().stream().filter(b -> b.origin().equals(upgradeOf)).findFirst()
                    .ifPresent(old -> site.setBuildingId(old.id()));
        }
        if (site.isPlayerRequested()) {
            village.addSiteAhead(site); // H6.4: o pedido do jogador passa na frente das obras da vila
        } else {
            village.addSite(site);
        }
        setDirty();
        return site;
    }

    // H6.4: o jogador desiste de uma obra que ELE pediu e que ainda não começou (nada foi gasto).
    // Devolve false se não pode (obra da vila, ou já começou).
    public boolean cancelConstruction(Village village, ConstructionSite site) {
        if (!site.isPlayerRequested() || site.started()) {
            return false;
        }
        village.removeSite(site);
        setDirty();
        return true;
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
        village.addBuilding(new Building(site.blueprintId(), site.origin(), site.rotation(), site.linkedTo(),
                        site.buildingId()),
                site.upgradeOf());
        recalculateWorkforce(village); // casa nova = mais workforce
        setDirty();
    }

    // O PINCEL: a casa pronta passa a seguir outra planta (os blocos já foram trocados por VillageWork.restyle).
    public void restyleBuilding(Village village, Building building, String newBlueprintId) {
        if (village.restyleBuilding(building, newBlueprintId)) {
            setDirty();
        }
    }

    // Registra um prédio pronto sem obra (usado pelo /village build, que coloca tudo de uma vez).
    public void addBuilding(Village village, Building building) {
        village.addBuilding(building);
        recalculateWorkforce(village);
        setDirty();
    }

    // Liga/desliga a construção automática da vila (H4.5).
    @Override
    public void setDirty() {
        super.setDirty();
    }

    public void addRoad(Village village, Road road) {
        village.addRoad(road);
        setDirty();
    }

    public boolean removeRoad(Village village, Road road) {
        boolean removed = village.removeRoad(road);
        if (removed) {
            setDirty();
        }
        return removed;
    }

    // Muda o material de construção da vila (soma "amount", que pode ser negativo; nunca fica abaixo de 0).
    // Soma (ou tira, com negativo) unidades de um item do estoque em memória da vila.
    public void changeStorage(Village village, String item, int amount) {
        if (amount != 0) {
            village.changeStorage(item, amount);
            setDirty();
        }
    }

        public void addMaterial(Village village, int amount) {
        village.setMaterial(village.material() + amount);
        setDirty();
    }

    public void setAutoBuild(Village village, boolean autoBuild) {
        village.setAutoBuild(autoBuild);
        setDirty();
    }

    // ---- Refeição do dia (H5.1) ----

    public void recordMeal(Village village, boolean hungry, long day) {
        village.recordMeal(hungry, day);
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
