package com.villagemod.world;

import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.villagemod.core.construction.Blueprint;
import com.villagemod.core.construction.BlueprintLibrary;
import com.villagemod.core.economy.ResourceType;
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

// Lê as PLANTAS (arquivos JSON em data/<namespace>/blueprint/*.json) e entrega para o BlueprintLibrary.
//
// "Reload listener": o jogo chama este código ao abrir o mundo e a cada /reload. Assim dá para
// editar um JSON de planta e testar sem fechar o jogo (rode o processResources e depois /reload).
//
// Formato do JSON:
//   { "structure": "villagemod:small_house", "level": 1, "cost": { "wood": 40, "stone": 49 } }
public class BlueprintLoader extends SimpleJsonResourceReloadListener<BlueprintLoader.BlueprintJson> {

    private static final Logger LOGGER = LogUtils.getLogger();

    // O que vem do JSON, antes de virar um Blueprint do core.
    public record BlueprintJson(Identifier structure, int level, Map<String, Integer> cost) {
    }

    private static final Codec<BlueprintJson> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Identifier.CODEC.fieldOf("structure").forGetter(BlueprintJson::structure),
            Codec.INT.optionalFieldOf("level", 1).forGetter(BlueprintJson::level),
            Codec.unboundedMap(Codec.STRING, Codec.INT).optionalFieldOf("cost", Map.of()).forGetter(BlueprintJson::cost)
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
            blueprints.add(new Blueprint(id.toString(), json.structure().toString(), json.level(), cost));
        });
        BlueprintLibrary.replaceAll(blueprints);
        LOGGER.info("Loaded {} village blueprints", blueprints.size());
    }
}
