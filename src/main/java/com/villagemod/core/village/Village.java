package com.villagemod.core.village;

import com.villagemod.core.construction.Building;
import com.villagemod.core.construction.ConstructionSite;
import com.villagemod.core.work.WorkplaceState;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// Uma vila. Java puro: nada de Fabric nem de Minecraft aqui.
// Por isso a posição é guardada como números (x, y, z) e a dimensão como texto
// ("minecraft:overworld"), em vez de usar as classes BlockPos e ResourceKey do jogo.
// Quem converte entre os dois mundos é o código fora do core (VillageSavedData, VillageMarkerBlock).
public class Village {
    // Raio padrão de uma vila nova, em blocos, a partir do marco.
    public static final int DEFAULT_RADIUS = 32;

    private final int id;
    private final String name;
    private final String dimension;
    private final int x;
    private final int y;
    private final int z;
    private final int radius;
    // Os moradores, pelo UUID (o identificador único que toda entidade do Minecraft tem).
    // UUID é uma classe do próprio Java (java.util), então pode ficar no core.
    private final List<UUID> residents;
    // Os baús da vila (na mesma dimensão do marco), cada um com a cópia do seu conteúdo.
    private final List<VillageChest> chests;
    // Obras em andamento (H4.2). Cada uma vira uma tarefa de construir no quadro de tarefas.
    private final List<ConstructionSite> sites;
    // Quem está em qual tarefa agora: {morador: chave da tarefa}. Quem decide é o distribuidor
    // (WorkScheduler), de novo a cada segundo; por isso NÃO é salvo.
    private Map<UUID, String> assignments = Map.of();
    // O TIPO de cada morador ("man", "woman", "child"), para contar adultos e crianças mesmo
    // quando os moradores estão longe e não estão carregados. Moradores sem tipo aqui (de vilas
    // salvas antes disto) são descobertos quando o morador estiver carregado.
    private final Map<UUID, String> residentKinds;
    // Os prédios PRONTOS (H4.4): cada obra terminada vira um prédio; uma melhoria substitui o antigo.
    private final List<Building> buildings;
    // A vila escolhe e começa obras sozinha (H4.5)? O jogador pode desligar com /village autobuild false.
    private boolean autoBuild;
    // H5.1: há quantos dias cada morador está SEM COMER. Quem comeu na última refeição não aparece aqui.
    private final Map<UUID, Integer> hungryDays;
    // O dia (número do dia do mundo) da última refeição da vila. -1 = nunca (vila nova ou de antes da H5.1).
    private long lastMealDay;
    // H5.2: o estado de cada LOCAL DE TRABALHO pronto (prioridade e progresso da produção),
    // pela chave da tarefa do prédio (Building.workKey). Salvo.
    private final Map<String, WorkplaceState> workplaces;

    public Village(int id, String name, String dimension, int x, int y, int z, int radius,
                   List<UUID> residents, List<VillageChest> chests,
                   List<ConstructionSite> sites, Map<UUID, String> residentKinds,
                   List<Building> buildings, boolean autoBuild,
                   Map<UUID, Integer> hungryDays, long lastMealDay,
                   Map<String, WorkplaceState> workplaces) {
        this.workplaces = new LinkedHashMap<>(workplaces);
        this.hungryDays = new HashMap<>(hungryDays);
        this.lastMealDay = lastMealDay;
        this.autoBuild = autoBuild;
        this.buildings = new ArrayList<>(buildings);
        this.residentKinds = new HashMap<>(residentKinds);
        this.id = id;
        this.name = name;
        this.dimension = dimension;
        this.x = x;
        this.y = y;
        this.z = z;
        this.radius = radius;
        this.residents = new ArrayList<>(residents); // cópia: a vila controla a própria lista
        this.chests = new ArrayList<>(chests);
        this.sites = new ArrayList<>(sites);
    }

    public List<ConstructionSite> sites() {
        return Collections.unmodifiableList(sites);
    }

    public void addSite(ConstructionSite site) {
        sites.add(site);
    }

    public void removeSite(ConstructionSite site) {
        sites.remove(site);
    }

    public boolean autoBuild() {
        return autoBuild;
    }

    public void setAutoBuild(boolean autoBuild) {
        this.autoBuild = autoBuild;
    }

    // ---- Refeição do dia (H5.1) ----

    public Map<UUID, Integer> hungryDays() {
        return Collections.unmodifiableMap(hungryDays);
    }

    public boolean isHungry(UUID resident) {
        return hungryDays.getOrDefault(resident, 0) > 0;
    }

    public long lastMealDay() {
        return lastMealDay;
    }

    public void setLastMealDay(long day) {
        this.lastMealDay = day;
    }

    // Guarda o resultado da refeição: quem comeu volta a 0 dias com fome; quem não comeu, +1.
    public void recordMeal(List<UUID> fed, List<UUID> hungry, long day) {
        fed.forEach(hungryDays::remove);
        hungry.forEach(resident -> hungryDays.merge(resident, 1, Integer::sum));
        lastMealDay = day;
    }

    public List<Building> buildings() {
        return Collections.unmodifiableList(buildings);
    }

    // Registra um prédio pronto. Se ele é a MELHORIA de um prédio que já existia,
    // o antigo sai da lista (é o mesmo prédio, agora no nível seguinte).
    public void addBuilding(Building building) {
        buildings.removeIf(old -> {
            boolean replaced = old.equals(building) || old.isUpgradedBy(building.blueprintId(), building.origin());
            if (replaced && !old.equals(building)) {
                workplaces.remove(old.workKey()); // o local antigo virou outro prédio
            }
            return replaced;
        });
        buildings.add(building);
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

    // Todos que estão nesta tarefa agora (um local de trabalho pode ter várias vagas).
    public List<UUID> workersOf(String taskKey) {
        List<UUID> workers = new ArrayList<>();
        assignments.forEach((resident, key) -> {
            if (key.equals(taskKey)) {
                workers.add(resident);
            }
        });
        return workers;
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

    public Map<UUID, String> assignments() {
        return assignments;
    }

    public void setAssignments(Map<UUID, String> assignments) {
        this.assignments = Map.copyOf(assignments);
    }

    // A tarefa do morador agora (ou null = livre).
    @Nullable
    public String taskOf(UUID resident) {
        return assignments.get(resident);
    }

    // Quem está trabalhando nesta tarefa (ou null = ninguém).
    @Nullable
    public UUID workerOf(String taskKey) {
        for (Map.Entry<UUID, String> entry : assignments.entrySet()) {
            if (entry.getValue().equals(taskKey)) {
                return entry.getKey();
            }
        }
        return null;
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

    // Tudo o que existe em todos os baús da vila, somado: {"minecraft:oak_log": 40, ...}.
    // Ordenado do item com mais unidades para o com menos.
    public Map<String, Integer> totalItems() {
        Map<String, Integer> total = new HashMap<>();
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

    public List<UUID> residents() {
        return Collections.unmodifiableList(residents);
    }

    public void addResident(UUID resident) {
        if (!residents.contains(resident)) {
            residents.add(resident);
        }
    }

    // Morador novo com o tipo dele (SettlerKind.id(): "man", "woman", "child").
    public void addResident(UUID resident, String kind) {
        addResident(resident);
        residentKinds.put(resident, kind);
    }

    public Map<UUID, String> residentKinds() {
        return Collections.unmodifiableMap(residentKinds);
    }

    public void setResidentKind(UUID resident, String kind) {
        if (residents.contains(resident)) {
            residentKinds.put(resident, kind);
        }
    }

    // Devolve true se ele era morador (e foi removido).
    public boolean removeResident(UUID resident) {
        if (assignments.containsKey(resident)) {
            // Saiu da vila: a tarefa dele fica livre para outro (o distribuidor reparte de novo).
            Map<UUID, String> copy = new HashMap<>(assignments);
            copy.remove(resident);
            assignments = Map.copyOf(copy);
        }
        residentKinds.remove(resident);
        hungryDays.remove(resident);
        return residents.remove(resident);
    }

    // O marco desta vila está exatamente nesta posição?
    public boolean hasMarkerAt(String dimension, int x, int y, int z) {
        return this.dimension.equals(dimension) && this.x == x && this.y == y && this.z == z;
    }
}
