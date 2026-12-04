package com.oldworld.core.construction;

import com.oldworld.core.economy.ResourceType;
import com.oldworld.core.need.NeedType;
import com.oldworld.core.village.BlockCoord;
import org.jspecify.annotations.Nullable;

import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;
import java.util.Optional;

// Uma PLANTA de prédio. Java puro.
//
//  id        -> nome da planta, ex.: "oldworld:e_house_1" (vem do nome do arquivo JSON)
//  structure -> qual arquivo .nbt tem os blocos, ex.: "oldworld:egypt/house/e_house_1"
//               (fica em data/oldworld/structure/egypt/house/e_house_1.nbt)
//  level     -> nível do prédio (1 = básico, 2 e 3 = melhorias)
//  yOffset   -> quantos blocos o prédio sobe (+) ou desce (-) em relação ao ponto onde o jogador
//               está (os pés). Planta que inclui o PISO na camada de baixo usa -1: o piso entra
//               no lugar do bloco de chão, em vez de ficar um bloco acima dele.
//  category  -> para que serve: casa, trabalho ou enfeite (a vila usa para escolher o que construir)
//  cost      -> quanto custa construir, em recursos abstratos da vila
//  upgrade   -> a PRÓXIMA melhoria deste prédio (null = já é o nível máximo). Veja Upgrade.
//  workplace -> o local de trabalho do prédio pronto (vagas, posto, produção). null = não é local de trabalho.
//  provides  -> qual NECESSIDADE o prédio atende (H5.5), ex.: FOOD na padaria. null = nenhuma.
//  material  -> quanto MATERIAL de construção a obra gasta (número abstrato da vila, não itens; veja
//               Village.material). Padrão DEFAULT_MATERIAL. Os blocos da planta saem de graça.
//  fields    -> a planta tem CAMPOS ligados (ex.: a fazenda): qual planta é o campo, quantos no máximo e o
//               ícone do botão no painel de informações. null = não tem.
//  partOf    -> esta planta é PARTE de outra (ex.: o campo 3x3 da fazenda): não aparece no menu nem no
//               planejador; só é colocada pelo botão da principal, ligada a ela. null = planta normal.
//  modular   -> planta MODULAR: o .nbt é o LOTE inteiro (a borda vazia já é o espaço em volta do prédio).
//               Dois prédios modulares podem ficar colados, lote com lote, sem a margem extra (SiteFinder).
//  icon      -> o item que aparece no BOTÃO da planta na barra de construção (ex.: "minecraft:wheat").
//               null = o cliente recebe um ícone padrão (o posto de trabalho, ou um pela categoria).
//  workforce -> quanto WORKFORCE o prédio pronto dá para a vila (a casa = 2). Vem do campo "workforce"
//               do JSON; sem ele, casa = DEFAULT_HOUSE_WORKFORCE e o resto = 0.
//  group     -> GRUPO de variações (ex.: "oldworld:e_house" nas 6 casas e_house_1..6). Plantas do mesmo
//               grupo são o MESMO prédio com aparências diferentes: no menu aparecem como um botão só
//               (o id do grupo) e, a cada construção, uma delas é sorteada. null = planta sozinha.
//  reach     -> ALCANCE pelas ruas, em blocos (o mercado = 40): até onde o efeito do prédio chega andando pelas
//               ruas a partir da rua em que ele está (RoadReach). 0 = não tem alcance. Por enquanto só aparece
//               (a linha verde -> amarelo -> vermelho ao clicar); o efeito em si vem depois.
//  happiness -> FELICIDADE que o prédio pronto dá para a vila: este valor POR CASA PRONTA no alcance dele
//               (o bar = 1: +1 por casa alcançada; dois bares na mesma casa contam uma vez só). 0 = nenhuma. Veja VillageBuffs.
//
// O nome que o jogador lê NÃO fica aqui: vem da tradução "blueprint.<namespace>.<nome>"
// (ex.: "blueprint.oldworld.e_fac_bread" -> "Padaria"), como todo texto do mod. Planta de um grupo usa o
// nome do grupo ("blueprint.oldworld.e_house" -> "Casa").
public record Blueprint(String id, String structure, int level, int yOffset, BuildingCategory category,
                        Map<ResourceType, Integer> cost,
                        @Nullable Upgrade upgrade,
                        @Nullable Workplace workplace,
                        @Nullable NeedType provides,
                        boolean modular,
                        int material,
                        @Nullable Fields fields,
                        @Nullable String partOf,
                        @Nullable String icon,
                        int workforce,
                        @Nullable String group,
                        int reach,
                        int happiness) {

    // Os campos de uma planta principal: {"blueprint": "oldworld:e_fac_wheat_field", "max": 20, "icon": "minecraft:wheat"}.
    public record Fields(String blueprintId, int max, String icon) {
    }

    // Planta normal (sem campos e sem ser parte de outra).
    public Blueprint(String id, String structure, int level, int yOffset, BuildingCategory category,
                     Map<ResourceType, Integer> cost, @Nullable Upgrade upgrade, @Nullable Workplace workplace,
                     @Nullable NeedType provides, boolean modular, int material) {
        this(id, structure, level, yOffset, category, cost, upgrade, workplace, provides, modular, material, null, null, null,
                defaultWorkforce(category), null, 0, 0);
    }

    // Quanto workforce toda CASA dá, se o JSON não disser outro valor (pedido do usuário; ajustável depois).
    public static final int DEFAULT_HOUSE_WORKFORCE = 2;

    // O workforce padrão de uma categoria: casa = DEFAULT_HOUSE_WORKFORCE, o resto = 0.
    public static int defaultWorkforce(BuildingCategory category) {
        return category == BuildingCategory.HOUSE ? DEFAULT_HOUSE_WORKFORCE : 0;
    }

    // É parte de outra planta (um campo)?
    public boolean isPart() {
        return partOf != null;
    }

    // Por enquanto toda construção custa 10 de material (pedido do usuário).
    public static final int DEFAULT_MATERIAL = 10;

    // A melhoria de um prédio (H4.4):
    //  blueprintId -> a planta do próximo nível, ex.: "oldworld:e_house_simple_2"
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

    // Chave de tradução do nome: "oldworld:e_fac_bread" -> "blueprint.oldworld.e_fac_bread".
    // Planta de um grupo: o nome do grupo (as 6 casas se chamam todas "Casa").
    public String nameKey() {
        return nameKey(group != null ? group : id);
    }

    // A chave de tradução de qualquer id (planta ou grupo).
    public static String nameKey(String id) {
        return "blueprint." + id.replace(':', '.');
    }

    // O id que o jogador escolhe no menu: o do grupo, ou o da própria planta se ela não tem grupo.
    public String choiceId() {
        return group != null ? group : id;
    }

    // A categoria que o NOME da planta indica (H6.1): "oldworld:e_fac_bread" -> WORK.
    // Vazio se o nome não segue o padrão (cultura)_(função)_(nome) ou a função não existe.
    public Optional<BuildingCategory> nameCategory() {
        String[] parts = path().split("_", 3);
        if (parts.length < 3 || parts[0].isEmpty() || parts[1].isEmpty() || parts[2].isEmpty()) {
            return Optional.empty();
        }
        return BuildingCategory.fromNamePrefix(parts[1]);
    }

    // O nome combina com a categoria do JSON? Se não, devolve o problema (para o /village blueprints
    // e o log avisarem); se sim, null.
    //  "bad_name"  -> o nome não segue o padrão ou a função é desconhecida
    //  "mismatch"  -> a função do nome é de outra categoria (ex.: "e_house_..." com "category": "work")
    public @Nullable String namingProblem() {
        Optional<BuildingCategory> fromName = nameCategory();
        if (fromName.isEmpty()) {
            return "bad_name";
        }
        return fromName.get() == category ? null : "mismatch";
    }

    // A parte do id depois do namespace: "oldworld:e_fac_bread" -> "e_fac_bread".
    private String path() {
        int colon = id.indexOf(':');
        return colon < 0 ? id : id.substring(colon + 1);
    }
}
