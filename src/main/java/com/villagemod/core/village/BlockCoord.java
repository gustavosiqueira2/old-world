package com.villagemod.core.village;

// Uma posição de bloco (x, y, z) em Java puro, para o core não depender do BlockPos do Minecraft.
// "record": classe só de dados; o Java cria construtor, getters, equals e hashCode sozinho.
public record BlockCoord(int x, int y, int z) {
}
