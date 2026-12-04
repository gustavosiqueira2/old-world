package com.oldworld.core.village;

import com.oldworld.core.construction.Building;
import com.oldworld.core.construction.ConstructionSite;
import com.oldworld.core.work.WorkplaceState;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

// Uma vila. Java puro: nada de Fabric nem de Minecraft aqui.
// Por isso a posição é guardada como números (x, y, z) e a dimensão como texto
// ("minecraft:overworld"), em vez de usar as classes BlockPos e ResourceKey do jogo.
// Quem converte entre os dois mundos é o código fora do core (VillageSavedData, VillageMarkerBlock).
public class Village {
    // Raio padrão de uma vila nova, em blocos, a partir do marco.
    // (Era 32, depois 64; o usuário pediu o triplo. Vilas salvas com raio menor crescem ao carregar,
    // veja VillageSavedData.)
    public static final int DEFAULT_RADIUS = 192;

    private final int id;
    private final String name;
    private final String dimension;
    private final int x;
    private final int y;
    private final int z;
    private final int radius;
    // Workforce dado pelo MARCO na fundação (os "iniciantes"). Depois o marco vai virar um prédio próprio.
    public static final int FOUNDING_WORKFORCE = 10;

    // A parte do workforce que vem do MARCO (padrão FOUNDING_WORKFORCE). Salvo. Os testes mudam este
    // número para ter uma vila pequena; no futuro ele deve vir do prédio do centro da vila.
    private int baseWorkforce = FOUNDING_WORKFORCE;
    // WORKFORCE: a mão de obra da vila, um NÚMERO só (não há mais entidades de morador).
    // = baseWorkforce + o "workforce" de cada prédio pronto (casa = 2). Calculado e salvo no
    // servidor (VillageSavedData.recalculateWorkforce), assim o cliente só recebe o número pronto.
    private int workforce;
    // A vila ficou SEM COMIDA para todo o workforce na última refeição? Com fome, a produção e as
    // obras andam na metade da velocidade. Salvo.
    private boolean hungry;
    // Os baús da vila (na mesma dimensão do marco), cada um com a cópia do seu conteúdo.
    private final List<VillageChest> chests;
    // Obras em andamento (H4.2). Cada uma vira uma tarefa de construir no quadro de tarefas.
    private final List<ConstructionSite> sites;
    // Quanto workforce está em cada tarefa agora: {chave da tarefa: quantidade}. Quem decide é o
    // distribuidor (WorkScheduler), de novo a cada segundo; por isso NÃO é salvo.
    private Map<String, Integer> assignments = Map.of();
    // Os prédios PRONTOS (H4.4): cada obra terminada vira um prédio; uma melhoria substitui o antigo.
    private final List<Building> buildings;
    // A vila escolhe e começa obras sozinha (H4.5)? O jogador pode desligar com /village autobuild false.
    private boolean autoBuild;
    // O dia (número do dia do mundo) da última refeição da vila. -1 = nunca (vila nova ou de antes da H5.1).
    private long lastMealDay;
    // H5.2: o estado de cada LOCAL DE TRABALHO pronto (prioridade e progresso da produção),
    // pela chave da tarefa do prédio (Building.workKey). Salvo.
    private final Map<String, WorkplaceState> workplaces;
    // O próximo NÚMERO DE IDENTIDADE de prédio (Building.id). Só cresce: um número nunca é reaproveitado,
    // nem depois que o prédio sai da vila. Salvo.
    private int nextBuildingId = 1;

    public Village(int id, String name, String dimension, int x, int y, int z, int radius,
                   List<VillageChest> chests, List<ConstructionSite> sites,
                   List<Building> buildings, boolean autoBuild, long lastMealDay,
                   Map<String, WorkplaceState> workplaces) {
        this.workplaces = new LinkedHashMap<>(workplaces);
        this.lastMealDay = lastMealDay;
        this.autoBuild = autoBuild;
        this.buildings = new ArrayList<>(buildings);
        this.id = id;
        this.name = name;
        this.dimension = dimension;
        this.x = x;
        this.y = y;
        this.z = z;
        this.radius = radius;
        this.chests = new ArrayList<>(chests);
        this.sites = new ArrayList<>(sites);
    }

    public List<ConstructionSite> sites() {
        return Collections.unmodifiableList(sites);
    }

    public void addSite(ConstructionSite site) {
        giveId(site);
        sites.add(site);
    }

    // ---- Números de identidade dos prédios ----

    public int nextBuildingId() {
        return nextBuildingId;
    }

    public void setNextBuildingId(int next) {
        this.nextBuildingId = Math.max(1, next);
    }

    private void giveId(ConstructionSite site) {
        if (site.buildingId() == 0) {
            site.setBuildingId(nextBuildingId++);
        }
    }

    // O prédio pronto com este número (ou null).
    @Nullable
    public Building findBuilding(int buildingId) {
        for (Building building : buildings) {
            if (building.id() == buildingId) {
                return building;
            }
        }
        return null;
    }

    // A obra do prédio com este número (ou null). Na melhoria, a obra e o prédio antigo têm o MESMO número.
    @Nullable
    public ConstructionSite findSiteOf(int buildingId) {
        for (ConstructionSite site : sites) {
            if (site.buildingId() == buildingId) {
                return site;
            }
        }
        return null;
    }

    // Depois de CARREGAR o save: prédios e obras de saves antigos (sem número) ganham um, o contador fica
    // acima de todos, e o estado dos locais de trabalho passa da chave antiga ("work:<planta>@x,y,z") para a
    // nova ("work:#12"). A obra de melhoria antiga recebe o número do prédio que ela melhora.
    public void ensureBuildingIds() {
        int max = 0;
        for (Building building : buildings) {
            max = Math.max(max, building.id());
        }
        for (ConstructionSite site : sites) {
            max = Math.max(max, site.buildingId());
        }
        nextBuildingId = Math.max(nextBuildingId, max + 1);
        for (int i = 0; i < buildings.size(); i++) {
            Building building = buildings.get(i);
            if (building.id() == 0) {
                building = building.withId(nextBuildingId++);
                buildings.set(i, building);
            }
            WorkplaceState legacy = workplaces.remove(building.legacyWorkKey());
            if (legacy != null) {
                workplaces.putIfAbsent(building.workKey(), legacy);
            }
        }
        for (ConstructionSite site : sites) {
            if (site.buildingId() == 0 && site.upgradeOf() != null) {
                buildings.stream().filter(b -> b.origin().equals(site.upgradeOf())).findFirst()
                        .ifPresent(old -> site.setBuildingId(old.id()));
            }
            giveId(site);
        }
    }

    // H6.4: obra pedida pelo jogador PASSA NA FRENTE das que a vila escolheu sozinha: entra logo depois
    // das outras obras do jogador (que continuam na ordem em que foram pedidas). A ordem da fila decide
    // quem reserva o material primeiro e quem o distribuidor atende antes (com a mesma prioridade).
    public void addSiteAhead(ConstructionSite site) {
        giveId(site);
        int index = 0;
        while (index < sites.size() && sites.get(index).isPlayerRequested()) {
            index++;
        }
        sites.add(index, site);
    }

    public void removeSite(ConstructionSite site) {
        sites.remove(site);
    }

    // Quantos prédios (e obras) da planta "partId" estão ligados ao prédio principal com canto "main"
    // (os campos de uma fazenda). Mais tarde a produção usa este número como multiplicador.
    public int linkedCount(BlockCoord main, String partId) {
        long built = buildings.stream().filter(b -> b.blueprintId().equals(partId) && main.equals(b.linkedTo())).count();
        long queued = sites.stream().filter(s -> s.blueprintId().equals(partId) && main.equals(s.linkedTo())).count();
        return (int) (built + queued);
    }

    // RUAS retas da vila (os prédios se alinham com elas). Salvas como "roads".
    // Guardadas sempre em TRECHOS (RoadNetwork.normalize): cada trecho vai de um encontro com outra rua até o
    // próximo, e é a peça que o jogador seleciona e apaga.
    private final List<Road> roads = new ArrayList<>();

    public List<Road> roads() {
        return Collections.unmodifiableList(roads);
    }

    public void addRoad(Road road) {
        roads.add(road);
        renormalizeRoads();
    }

    // Apaga um trecho (igual a um dos guardados). Devolve false se ele não existe.
    public boolean removeRoad(Road road) {
        if (!roads.remove(road)) {
            return false;
        }
        renormalizeRoads();
        return true;
    }

    // Saves antigos (ruas inteiras, uma por arraste) viram trechos aqui, ao carregar.
    public void setRoads(List<Road> loaded) {
        roads.clear();
        roads.addAll(loaded);
        renormalizeRoads();
    }

    private void renormalizeRoads() {
        List<Road> pieces = RoadNetwork.normalize(roads);
        roads.clear();
        roads.addAll(pieces);
    }

    // MATERIAL DE CONSTRUÇÃO: um número abstrato da vila (não são itens nos baús). Toda obra gasta
    // Blueprint.material dele quando começa. Ícone no jogo: tábuas de carvalho.
    private int material;

    public int material() {
        return material;
    }

    public void setMaterial(int material) {
        this.material = Math.max(0, material);
    }

    // O ESTOQUE EM MEMÓRIA da vila: os itens que ela tem sem baú nenhum no mundo (pedido do usuário: o baú do
    // marco saiu, "o baú não precisa existir fisicamente"). A produção (trigo, pão...) guarda aqui e a vila come
    // daqui. Itens pelo id em texto ("minecraft:bread"), como nos baús. Os baús marcados pelo jogador continuam
    // contando como um extra (veja VillageChests).
    private final Map<String, Integer> storage = new LinkedHashMap<>();

    public Map<String, Integer> storage() {
        return Collections.unmodifiableMap(storage);
    }

    public void setStorage(Map<String, Integer> items) {
        storage.clear();
        items.forEach(this::changeStorage);
    }

    // Soma (ou tira, com "amount" negativo) unidades de um item do estoque. Nunca fica negativo; zerou, some.
    public void changeStorage(String item, int amount) {
        int next = storage.getOrDefault(item, 0) + amount;
        if (next > 0) {
            storage.put(item, next);
        } else {
            storage.remove(item);
        }
    }

    public boolean autoBuild() {
        return autoBuild;
    }

    public void setAutoBuild(boolean autoBuild) {
        this.autoBuild = autoBuild;
    }

    // ---- Workforce ----

    public int workforce() {
        return workforce;
    }

    public void setWorkforce(int workforce) {
        this.workforce = Math.max(0, workforce);
    }

    public int baseWorkforce() {
        return baseWorkforce;
    }

    public void setBaseWorkforce(int baseWorkforce) {
        this.baseWorkforce = Math.max(0, baseWorkforce);
    }

    // ---- Refeição do dia (H5.1) ----

    public boolean hungry() {
        return hungry;
    }

    public void setHungry(boolean hungry) {
        this.hungry = hungry;
    }

    public long lastMealDay() {
        return lastMealDay;
    }

    public void setLastMealDay(long day) {
        this.lastMealDay = day;
    }

    // Guarda o resultado da refeição: faltou comida para alguém? (a vila inteira fica com fome)
    public void recordMeal(boolean hungry, long day) {
        this.hungry = hungry;
        lastMealDay = day;
    }

    public List<Building> buildings() {
        return Collections.unmodifiableList(buildings);
    }

    // Registra um prédio pronto. Se ele é a MELHORIA de um prédio que já existia,
    // o antigo sai da lista (é o mesmo prédio, agora no nível seguinte).
    public void addBuilding(Building building) {
        addBuilding(building, null);
    }

    // "replaces" = o canto do prédio que esta melhoria substitui (null = acha pela planta, sem giro).
    // Prédio sem número (id 0) ganha um aqui.
    public void addBuilding(Building building, @Nullable BlockCoord replaces) {
        Building added = building.id() == 0 ? building.withId(nextBuildingId++) : building;
        buildings.removeIf(old -> {
            boolean replaced = old.equals(added) || (replaces != null
                    ? old.origin().equals(replaces)
                    : old.isUpgradedBy(added.blueprintId(), added.origin()));
            if (replaced && old.id() != added.id()) {
                workplaces.remove(old.workKey()); // o local antigo virou OUTRO prédio (número diferente)
            }
            return replaced;
        });
        buildings.add(added);
    }

    // O PINCEL: a MESMA casa passa a seguir outra planta. Troca no mesmo lugar da lista (não tira e põe no fim)
    // e com o MESMO número de identidade: quem aponta para a casa (pelo número) continua achando ela.
    // Devolve false se a casa não está na vila.
    public boolean restyleBuilding(Building building, String newBlueprintId) {
        int index = buildings.indexOf(building);
        if (index < 0) {
            return false;
        }
        buildings.set(index, building.withBlueprint(newBlueprintId));
        return true;
    }

    // ---- Locais de trabalho (H5.2) ----

    public Map<String, WorkplaceState> workplaces() {
        return Collections.unmodifiableMap(workplaces);
    }

    // O estado do local de trabalho deste prédio (cria um novo, com prioridade 5, se ainda não existe).
    public WorkplaceState workplace(Building building) {
        return workplaces.computeIfAbsent(building.workKey(), key -> WorkplaceState.createDefault());
    }

    // O prédio com esta chave de tarefa de trabalho (ou null se ele não existe mais).
    @Nullable
    public Building findBuildingByWorkKey(String taskKey) {
        for (Building building : buildings) {
            if (building.workKey().equals(taskKey)) {
                return building;
            }
        }
        return null;
    }

    // Quanto workforce está nesta tarefa agora (um local de trabalho pode ter várias vagas).
    public int workforceOf(String taskKey) {
        return assignments.getOrDefault(taskKey, 0);
    }

    // Quanto workforce está ocupado agora (em obras e locais de trabalho).
    public int usedWorkforce() {
        return assignments.values().stream().mapToInt(Integer::intValue).sum();
    }

    // A obra com esta chave de tarefa (ou null se ela não existe mais).
    @Nullable
    public ConstructionSite findSite(String taskKey) {
        for (ConstructionSite site : sites) {
            if (site.taskKey().equals(taskKey)) {
                return site;
            }
        }
        return null;
    }

    public Map<String, Integer> assignments() {
        return assignments;
    }

    // Guarda a nova divisão do workforce (tarefas com 0 ficam de fora).
    public void setAssignments(Map<String, Integer> assignments) {
        Map<String, Integer> copy = new LinkedHashMap<>();
        assignments.forEach((key, amount) -> {
            if (amount > 0) {
                copy.put(key, amount);
            }
        });
        this.assignments = Collections.unmodifiableMap(copy);
    }

    public List<VillageChest> chests() {
        return Collections.unmodifiableList(chests);
    }

    public boolean hasChest(BlockCoord pos) {
        return chests.stream().anyMatch(chest -> chest.pos().equals(pos));
    }

    // Liga um baú à vila (se ainda não estiver ligado).
    public void addChest(BlockCoord pos) {
        if (!hasChest(pos)) {
            chests.add(new VillageChest(pos, Map.of()));
        }
    }

    public void removeChest(BlockCoord pos) {
        chests.removeIf(chest -> chest.pos().equals(pos));
    }

    // Tudo o que a vila tem (estoque em memória e todos os baús), somado: {"minecraft:oak_log": 40, ...}.
    // Ordenado do item com mais unidades para o com menos.
    public Map<String, Integer> totalItems() {
        Map<String, Integer> total = new HashMap<>(storage); // o estoque em memória + os baús
        for (VillageChest chest : chests) {
            chest.items().forEach((item, count) -> total.merge(item, count, Integer::sum));
        }
        Map<String, Integer> sorted = new LinkedHashMap<>();
        total.entrySet().stream()
                .sorted(Map.Entry.<String, Integer>comparingByValue().reversed())
                .forEach(entry -> sorted.put(entry.getKey(), entry.getValue()));
        return sorted;
    }

    // A posição está dentro do raio da vila? Conta só a distância na horizontal (x e z),
    // como o círculo do modo debug: a altura não importa.
    public boolean contains(String dimension, int x, int z) {
        long dx = x - this.x;
        long dz = z - this.z;
        return this.dimension.equals(dimension) && dx * dx + dz * dz <= (long) radius * radius;
    }

    public int id() {
        return id;
    }

    public String name() {
        return name;
    }

    public String dimension() {
        return dimension;
    }

    public int x() {
        return x;
    }

    public int y() {
        return y;
    }

    public int z() {
        return z;
    }

    public int radius() {
        return radius;
    }

    // O marco desta vila está exatamente nesta posição?
    public boolean hasMarkerAt(String dimension, int x, int y, int z) {
        return this.dimension.equals(dimension) && this.x == x && this.y == y && this.z == z;
    }
}
