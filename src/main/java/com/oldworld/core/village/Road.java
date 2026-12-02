package com.oldworld.core.village;

// Uma RUA RETA da vila. Java puro.
//
//  type   -> o tipo de rua ("oldworld:dirt_road"), veja RoadType (largura e bloco vêm do JSON)
//  x1, z1 -> uma ponta da LINHA DO MEIO da rua; x2, z2 -> a outra ponta. A rua é sempre reta: no eixo X
//            (z1 == z2) ou no eixo Z (x1 == x2).
//  width  -> largura em blocos (guardada na rua: mudar o JSON depois não muda as ruas já feitas)
//
// Os prédios se ALINHAM com as ruas: a frente (Marcador de Frente) fica virada para a rua, encostada nela.
public record Road(String type, int x1, int z1, int x2, int z2, int width) {

    // A rua corre ao longo do eixo X (leste-oeste)?
    public boolean alongX() {
        return z1 == z2;
    }

    // Quantos blocos para cada lado da linha do meio (largura 3 -> 1; largura 4 -> 1 de um lado, 2 do outro).
    private int half() {
        return (width - 1) / 2;
    }

    // O retângulo da rua no chão. min incluso, max excluso.
    public int minX() {
        return alongX() ? Math.min(x1, x2) : x1 - half();
    }

    public int maxX() {
        return alongX() ? Math.max(x1, x2) + 1 : x1 - half() + width;
    }

    public int minZ() {
        return alongX() ? z1 - half() : Math.min(z1, z2);
    }

    public int maxZ() {
        return alongX() ? z1 - half() + width : Math.max(z1, z2) + 1;
    }

    // Comprimento em blocos.
    public int length() {
        return alongX() ? Math.abs(x2 - x1) + 1 : Math.abs(z2 - z1) + 1;
    }
}
