package com.villagemod.world;

import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.villagemod.core.construction.Blueprint;
import com.villagemod.core.construction.BlueprintLibrary;
import com.villagemod.core.construction.BuildingCategory;
import com.villagemod.core.construction.Workplace;
import com.villagemod.core.economy.ResourceType;
import com.villagemod.core.village.BlockCoord;
import net.minecraft.core.Vec3i;
import com.villagemod.registry.ModRegistry;
import net.fabricmc.fabric.api.resource.v1.ResourceLoader;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

// Lê as PLANTAS (arquivos JSON em data/<namespace>/blueprint/*.json) e entrega para o BlueprintLibrary.
//
// "Reload listener": o jogo chama este código ao abrir o mundo e a cada /reload. Assim dá para
// editar um JSON de planta e testar sem fechar o jogo (rode o processResources e depois /reload).
//
// Formato do JSON:
//   { "structure": "villagemod:small_house", "level": 1, "y_offset": -1, "category": "house",
//     "cost": { "wood": 40, "stone": 49 },
//     "upgrade": { "blueprint": "villagemod:small_house_2", "offset": [0, 0, 0] },    <- opcional
//     "workplace": { "workers": 1, "workstation": "villagemod:bread_oven", "profession": "baker",
//                    "tool": "minecraft:bread",
//                    "production": { "item": "minecraft:bread", "per_day": 4,
//                                    "inputs": { "minecraft:wheat": 3 } } } }       <- opcional (H5.2/H5.4)
public class BlueprintLoader extends SimpleJsonResourceReloadListener<BlueprintLoader.BlueprintJson> {

    private static final Logger LOGGER = LogUtils.getLogger();

    // O que vem do JSON, antes de virar um Blueprint do core.
    public record BlueprintJson(Identifier structure, int level, int yOffset, String category, Map<String, Integer> cost,
                                Optional<UpgradeJson> upgrade, Optional<WorkplaceJson> workplace) {
    }

    // "production": { "item": "minecraft:bread", "per_day": 4 }
    public record ProductionJson(Identifier item, int perDay, Map<Identifier, Integer> inputs) {
    }

    // "workplace": { "workers": 1, "workstation": "...", "profession": "baker", "tool": "...", "production": {...} }
    public record WorkplaceJson(int workers, Optional<Identifier> workstation, String profession,
                                Optional<Identifier> tool, Optional<ProductionJson> production) {
    }

    private static final Codec<ProductionJson> PRODUCTION_CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Identifier.CODEC.fieldOf("item").forGetter(ProductionJson::item),
            Codec.INT.fieldOf("per_day").forGetter(ProductionJson::perDay),
            // H5.4: o que cada item gasta, ex.: "inputs": {"minecraft:wheat": 3}
            Codec.unboundedMap(Identifier.CODEC, Codec.INT).optionalFieldOf("inputs", Map.of())
                    .forGetter(ProductionJson::inputs)
    ).apply(instance, ProductionJson::new));

    private static final Codec<WorkplaceJson> WORKPLACE_CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.INT.optionalFieldOf("workers", 1).forGetter(WorkplaceJson::workers),
            Identifier.CODEC.optionalFieldOf("workstation").forGetter(WorkplaceJson::workstation),
            Codec.STRING.optionalFieldOf("profession", "worker").forGetter(WorkplaceJson::profession),
            Identifier.CODEC.optionalFieldOf("tool").forGetter(WorkplaceJson::tool),
            PRODUCTION_CODEC.optionalFieldOf("production").forGetter(WorkplaceJson::production)
    ).apply(instance, WorkplaceJson::new));

    // "upgrade": { "blueprint": "villagemod:test_house_2", "offset": [-5, 0, 0] }
    // Vec3i.CODEC lê a lista de 3 números [x, y, z]. Sem "offset", o canto é o mesmo (0, 0, 0).
    public record UpgradeJson(Identifier blueprint, Vec3i offset) {
    }

    // Os insumos com ids em texto (o core não conhece Identifier); quantidades menores que 1 são ignoradas.
    private static Map<String, Integer> inputsOf(ProductionJson production) {
        Map<String, Integer> inputs = new java.util.LinkedHashMap<>();
        production.inputs().forEach((item, amount) -> {
            if (amount > 0) {
                inputs.put(item.toString(), amount);
            }
        });
        return inputs;
    }

    private static final Codec<UpgradeJson> UPGRADE_CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Identifier.CODEC.fieldOf("blueprint").forGetter(UpgradeJson::blueprint),
            Vec3i.CODEC.optionalFieldOf("offset", Vec3i.ZERO).forGetter(UpgradeJson::offset)
    ).apply(instance, UpgradeJson::new));

    private static final Codec<BlueprintJson> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Identifier.CODEC.fieldOf("structure").forGetter(BlueprintJson::structure),
            Codec.INT.optionalFieldOf("level", 1).forGetter(BlueprintJson::level),
            // "y_offset": -1 para plantas que incluem o piso (o piso fica no nível do chão). Padrão 0.
            Codec.INT.optionalFieldOf("y_offset", 0).forGetter(BlueprintJson::yOffset),
            // "category": "house", "work" ou "decoration" (padrão: enfeite).
            Codec.STRING.optionalFieldOf("category", BuildingCategory.DECORATION.id()).forGetter(BlueprintJson::category),
            Codec.unboundedMap(Codec.STRING, Codec.INT).optionalFieldOf("cost", Map.of()).forGetter(BlueprintJson::cost),
            UPGRADE_CODEC.optionalFieldOf("upgrade").forGetter(BlueprintJson::upgrade),
            WORKPLACE_CODEC.optionalFieldOf("workplace").forGetter(BlueprintJson::workplace)
    ).apply(instance, BlueprintJson::new));

    public BlueprintLoader() {
        // json("blueprint"): procura arquivos .json dentro das pastas "blueprint" de todos os data packs.
        super(CODEC, FileToIdConverter.json("blueprint"));
    }

    public static void initialize() {
        // Registra este leitor nos dados do SERVIDOR (data packs), pela Fabric API.
        ResourceLoader.get(PackType.SERVER_DATA).registerReloadListener(ModRegistry.id("blueprints"), new BlueprintLoader());
    }

    // Chamado com todos os JSONs já lidos: {id da planta -> conteúdo}.
    @Override
    protected void apply(Map<Identifier, BlueprintJson> loaded, ResourceManager resourceManager, ProfilerFiller profiler) {
        List<Blueprint> blueprints = new ArrayList<>();
        loaded.forEach((id, json) -> {
            Map<ResourceType, Integer> cost = new EnumMap<>(ResourceType.class);
            json.cost().forEach((resource, amount) -> ResourceType.fromId(resource).ifPresentOrElse(
                    type -> cost.put(type, amount),
                    // Um recurso que não existe (erro de digitação no JSON, por exemplo): avisa no log.
                    () -> LOGGER.warn("Blueprint {}: unknown resource '{}' in cost, ignored", id, resource)));
            // Converte a melhoria para o formato do core (sem classes do Minecraft).
            Blueprint.Upgrade upgrade = json.upgrade().map(u -> new Blueprint.Upgrade(u.blueprint().toString(),
                    new BlockCoord(u.offset().getX(), u.offset().getY(), u.offset().getZ()))).orElse(null);
            BuildingCategory category = BuildingCategory.fromId(json.category()).orElseGet(() -> {
                LOGGER.warn("Blueprint {}: unknown category '{}', using decoration", id, json.category());
                return BuildingCategory.DECORATION;
            });
            // Local de trabalho (H5.2), também convertido para o core (ids viram texto; "" = não tem).
            Workplace workplace = json.workplace().map(w -> new Workplace(
                    Math.max(1, w.workers()),
                    w.workstation().map(Identifier::toString).orElse(""),
                    w.profession(),
                    w.tool().map(Identifier::toString).orElse(""),
                    w.production().map(p -> p.item().toString()).orElse(""),
                    w.production().map(ProductionJson::perDay).orElse(0),
                    w.production().map(BlueprintLoader::inputsOf).orElse(Map.of()))).orElse(null);
            blueprints.add(new Blueprint(id.toString(), json.structure().toString(), json.level(), json.yOffset(),
                    category, cost, upgrade, workplace));
        });
        // Avisa no log se uma melhoria aponta para uma planta que não existe (erro de digitação).
        blueprints.stream().filter(b -> b.upgrade() != null && !loaded.containsKey(Identifier.parse(b.upgrade().blueprintId())))
                .forEach(b -> LOGGER.warn("Blueprint {}: upgrade blueprint '{}' not found", b.id(), b.upgrade().blueprintId()));
        BlueprintLibrary.replaceAll(blueprints);
        LOGGER.info("Loaded {} village blueprints", blueprints.size());
    }
}
