package com.villagemod.core.construction;

import com.villagemod.core.village.BlockCoord;

// Um PRÉDIO PRONTO da vila (H4.4). Java puro.
//
//  blueprintId -> a planta que ele segue agora ("villagemod:test_house_1")
//  origin      -> o canto do prédio (menor x, y, z), igual ao da obra que o construiu
//
// A vila precisa lembrar dos prédios prontos para saber o que dá para MELHORAR:
// a melhoria é uma obra nova (a planta do próximo nível) no mesmo lugar.
public record Building(String blueprintId, BlockCoord origin) {

    // A chave da TAREFA de trabalho deste prédio (H5.2), se ele for um local de trabalho:
    // "work:villagemod:e_fac_bread@10,64,-3". Também guarda o estado do local (Village.workplaces).
    public String workKey() {
        return "work:" + blueprintId + "@" + origin.x() + "," + origin.y() + "," + origin.z();
    }

    // Este prédio é o que a obra "site" está melhorando?
    // (A planta dele aponta para a planta da obra, e o canto bate com o deslocamento.)
    public boolean isUpgradedBy(String siteBlueprintId, BlockCoord siteOrigin) {
        return BlueprintLibrary.get(blueprintId)
                .map(Blueprint::upgrade)
                .filter(upgrade -> upgrade.blueprintId().equals(siteBlueprintId)
                        && upgrade.originFrom(origin).equals(siteOrigin))
                .isPresent();
    }
}
