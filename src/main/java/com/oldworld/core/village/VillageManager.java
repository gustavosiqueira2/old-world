package com.oldworld.core.village;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;

// Guarda e organiza todas as vilas de um mundo. Java puro.
// Ele não sabe SALVAR nada: quem salva é o VillageSavedData (fora do core), que guarda
// este gerenciador dentro do arquivo do mundo.
public class VillageManager {
    private final List<Village> villages;
    // Próximo número de id. Nunca diminui, então uma vila apagada não "empresta" o id para outra.
    private int nextId;

    // Um gerenciador vazio (mundo sem vilas).
    public VillageManager() {
        this(new ArrayList<>(), 1);
    }

    // Um gerenciador com dados já existentes (usado ao carregar o mundo).
    public VillageManager(List<Village> villages, int nextId) {
        this.villages = new ArrayList<>(villages);
        this.nextId = nextId;
    }

    // Cria (funda) uma vila nova com o próximo id livre. "Construir sozinha" nasce DESLIGADO (pedido do usuário:
    // é uma opção de teste; liga pela tela de configurações (K) ou /village autobuild true).
    public Village found(String name, String dimension, int x, int y, int z) {
        Village village = new Village(nextId++, name, dimension, x, y, z, Village.DEFAULT_RADIUS,
                List.of(), List.of(), List.of(), false, -1, Map.of());
        // O marco já traz os "iniciantes": a vila nasce com este workforce.
        village.setWorkforce(Village.FOUNDING_WORKFORCE);
        villages.add(village);
        return village;
    }

    // A vila que contém esta posição. Se duas vilas se sobrepõem, fica a de centro mais próximo.
    public Optional<Village> findContaining(String dimension, int x, int z) {
        return villages.stream()
                .filter(v -> v.contains(dimension, x, z))
                .min(Comparator.comparingLong(v -> {
                    long dx = x - v.x();
                    long dz = z - v.z();
                    return dx * dx + dz * dz;
                }));
    }

    public Optional<Village> findById(int id) {
        return villages.stream().filter(v -> v.id() == id).findFirst();
    }

    // Procura a vila cujo marco está nesta posição. Optional = "pode não ter".
    public Optional<Village> findByMarker(String dimension, int x, int y, int z) {
        return villages.stream().filter(v -> v.hasMarkerAt(dimension, x, y, z)).findFirst();
    }

    // Remove a vila do marco nesta posição, se existir, e devolve a vila removida.
    public Optional<Village> abandonByMarker(String dimension, int x, int y, int z) {
        Optional<Village> village = findByMarker(dimension, x, y, z);
        village.ifPresent(villages::remove);
        return village;
    }

    // Todas as vilas. "unmodifiable": quem chama pode ler, mas não mexer na lista por fora.
    public List<Village> all() {
        return Collections.unmodifiableList(villages);
    }

    public int nextId() {
        return nextId;
    }
}
