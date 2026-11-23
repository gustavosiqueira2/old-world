package com.villagemod.core.village;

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

    public Village(int id, String name, String dimension, int x, int y, int z, int radius) {
        this.id = id;
        this.name = name;
        this.dimension = dimension;
        this.x = x;
        this.y = y;
        this.z = z;
        this.radius = radius;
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
