package com.villagemod.core.construction;

import com.villagemod.core.economy.ResourceType;
import com.villagemod.core.need.NeedType;
import com.villagemod.core.village.BlockCoord;
import org.jspecify.annotations.Nullable;

import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;

// Uma PLANTA de prédio. Java puro.
//
//  id        -> nome da planta, ex.: "villagemod:small_house" (vem do nome do arquivo JSON)
//  structure -> qual arquivo .nbt tem os blocos, ex.: "villagemod:small_house"
//               (fica em data/villagemod/structure/small_house.nbt)
//  level     -> nível do prédio (1 = básico, 2 e 3 = melhorias)
//  yOffset   -> quantos blocos o prédio sobe (+) ou desce (-) em relação ao ponto onde o jogador
//               está (os pés). Planta que inclui o PISO na camada de baixo usa -1: o piso entra
//               no lugar do bloco de chão, em vez de ficar um bloco acima dele.
//  category  -> para que serve: casa, trabalho ou enfeite (a vila usa para escolher o que construir)
//  cost      -> quanto custa construir, em recursos abstratos da vila
//  upgrade   -> a PRÓXIMA melhoria deste prédio (null = já é o nível máximo). Veja Upgrade.
//  workplace -> o local de trabalho do prédio pronto (vagas, posto, produção). null = não é local de trabalho.
//  provides  -> qual NECESSIDADE o prédio atende (H5.5), ex.: FOOD na padaria. null = nenhuma.
//
// O nome que o jogador lê NÃO fica aqui: vem da tradução "blueprint.<namespace>.<nome>"
// (ex.: "blueprint.villagemod.small_house" -> "Casa Pequena"), como todo texto do mod.
public record Blueprint(String id, String structure, int level, int yOffset, BuildingCategory category,
                        Map<ResourceType, Integer> cost,
                        @Nullable Upgrade upgrade,
                        @Nullable Workplace workplace,
                        @Nullable NeedType provides) {

    // A melhoria de um prédio (H4.4):
    //  blueprintId -> a planta do próximo nível, ex.: "villagemod:test_house_2"
    //  offset      -> onde fica o canto do próximo nível, em relação ao canto deste.
    //                 Ex.: (-5, 0, 0) = o nível 2 cresceu 5 blocos para o lado do x negativo.
    //                 Assim o construtor sabe alinhar as duas plantas e só troca o que mudou.
    public record Upgrade(String blueprintId, BlockCoord offset) {
        // Onde a obra da melhoria começa, para um prédio com canto em "origin".
        public BlockCoord originFrom(BlockCoord origin) {
            return new BlockCoord(origin.x() + offset.x(), origin.y() + offset.y(), origin.z() + offset.z());
        }
    }

    public Blueprint {
        // Construtor "compacto" do record: roda antes de guardar os campos.
        // Faz uma cópia que ninguém consegue alterar depois.
        EnumMap<ResourceType, Integer> copy = new EnumMap<>(ResourceType.class);
        copy.putAll(cost);
        cost = Collections.unmodifiableMap(copy);
    }

    // Chave de tradução do nome: "villagemod:small_house" -> "blueprint.villagemod.small_house".
    public String nameKey() {
        return "blueprint." + id.replace(':', '.');
    }
}
