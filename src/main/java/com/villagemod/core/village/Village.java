package com.villagemod.core.village;

import com.villagemod.core.economy.ResourceStock;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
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
    // Os baús da vila (na mesma dimensão do marco) e o estoque de recursos.
    private final List<BlockCoord> chests;
    private final ResourceStock stock;

    public Village(int id, String name, String dimension, int x, int y, int z, int radius,
                   List<UUID> residents, List<BlockCoord> chests, ResourceStock stock) {
        this.id = id;
        this.name = name;
        this.dimension = dimension;
        this.x = x;
        this.y = y;
        this.z = z;
        this.radius = radius;
        this.residents = new ArrayList<>(residents); // cópia: a vila controla a própria lista
        this.chests = new ArrayList<>(chests);
        this.stock = stock;
    }

    public List<BlockCoord> chests() {
        return Collections.unmodifiableList(chests);
    }

    // Liga ou desliga um baú. Devolve true se agora ele É um baú da vila.
    public boolean toggleChest(BlockCoord chest) {
        if (chests.remove(chest)) {
            return false;
        }
        chests.add(chest);
        return true;
    }

    public void removeChest(BlockCoord chest) {
        chests.remove(chest);
    }

    public ResourceStock stock() {
        return stock;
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

    // Devolve true se ele era morador (e foi removido).
    public boolean removeResident(UUID resident) {
        return residents.remove(resident);
    }

    // O marco desta vila está exatamente nesta posição?
    public boolean hasMarkerAt(String dimension, int x, int y, int z) {
        return this.dimension.equals(dimension) && this.x == x && this.y == y && this.z == z;
    }
}
