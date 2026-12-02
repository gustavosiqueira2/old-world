package com.oldworld.core.construction;

import org.jspecify.annotations.Nullable;

import com.oldworld.core.village.BlockCoord;

// Um PRÉDIO PRONTO da vila (H4.4). Java puro.
//
//  blueprintId -> a planta que ele segue agora ("oldworld:e_house_simple_1")
//  origin      -> o canto do prédio (menor x, y, z), igual ao da obra que o construiu
//  rotation    -> GIRO da planta, em quartos de volta no sentido horário visto de cima (0 a 3).
//                 Ruas: o prédio gira para a frente (Marcador de Frente) ficar virada para a rua.
//
// A vila precisa lembrar dos prédios prontos para saber o que dá para MELHORAR:
// a melhoria é uma obra nova (a planta do próximo nível) no mesmo lugar.
//  linkedTo    -> PARTE de outro prédio (ex.: um campo da fazenda): o canto do prédio principal; null = não é
public record Building(String blueprintId, BlockCoord origin, int rotation, @Nullable BlockCoord linkedTo) {

    public Building {
        rotation = Math.floorMod(rotation, 4);
    }

    public Building(String blueprintId, BlockCoord origin, int rotation) {
        this(blueprintId, origin, rotation, null);
    }

    // Prédio sem giro (a planta como foi desenhada).
    public Building(String blueprintId, BlockCoord origin) {
        this(blueprintId, origin, 0, null);
    }

    // A chave da TAREFA de trabalho deste prédio (H5.2), se ele for um local de trabalho:
    // "work:oldworld:e_fac_bread@10,64,-3". Também guarda o estado do local (Village.workplaces).
    public String workKey() {
        return "work:" + blueprintId + "@" + origin.x() + "," + origin.y() + "," + origin.z();
    }

    // Este prédio é o que a obra "site" está melhorando? Só para obras SEM giro de saves antigos (as novas
    // guardam o canto do prédio que melhoram, ConstructionSite.upgradeOf).
    // (A planta dele aponta para a planta da obra, e o canto bate com o deslocamento.)
    public boolean isUpgradedBy(String siteBlueprintId, BlockCoord siteOrigin) {
        return BlueprintLibrary.get(blueprintId)
                .map(Blueprint::upgrade)
                .filter(upgrade -> upgrade.blueprintId().equals(siteBlueprintId)
                        && upgrade.originFrom(origin).equals(siteOrigin))
                .isPresent();
    }
}
