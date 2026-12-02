package com.oldworld.world;

import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import com.oldworld.core.construction.ConstructionSite;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.oldworld.core.economy.ProductionLibrary;
import com.oldworld.core.economy.ProductionRecipe;
import com.oldworld.registry.ModRegistry;
import net.fabricmc.fabric.api.resource.v1.ResourceLoader;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

// Lê as RECEITAS DE PRODUÇÃO (H5.3): arquivos JSON em data/<namespace>/production/*.json.
// A pasta é "production" e não "recipe" porque "recipe" é a das receitas da mesa de trabalho.
// Recarrega com /reload, igual às plantas.
//
// Formato:
//   { "inputs": { "minecraft:wheat": 3 },      <- opcional (sem = produz do nada)
//     "outputs": { "minecraft:bread": 1 },
//     "hours": 2.25 }                           <- horas de trabalho no posto por ciclo (1 hora = 1000 ticks)
public class ProductionLoader extends SimpleJsonResourceReloadListener<ProductionLoader.ProductionJson> {

    private static final Logger LOGGER = LogUtils.getLogger();

    public record ProductionJson(Map<Identifier, Integer> inputs, Map<Identifier, Integer> outputs, double hours) {
    }

    private static final Codec<ProductionJson> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.unboundedMap(Identifier.CODEC, Codec.INT).optionalFieldOf("inputs", Map.of()).forGetter(ProductionJson::inputs),
            Codec.unboundedMap(Identifier.CODEC, Codec.INT).fieldOf("outputs").forGetter(ProductionJson::outputs),
            Codec.DOUBLE.fieldOf("hours").forGetter(ProductionJson::hours)
    ).apply(instance, ProductionJson::new));

    public ProductionLoader() {
        super(CODEC, FileToIdConverter.json("production"));
    }

    public static void initialize() {
        ResourceLoader.get(PackType.SERVER_DATA).registerReloadListener(ModRegistry.id("production"), new ProductionLoader());
    }

    @Override
    protected void apply(Map<Identifier, ProductionJson> loaded, ResourceManager resourceManager, ProfilerFiller profiler) {
        List<ProductionRecipe> recipes = new ArrayList<>();
        loaded.forEach((id, json) -> {
            Map<String, Integer> inputs = items(id, json.inputs());
            Map<String, Integer> outputs = items(id, json.outputs());
            if (outputs.isEmpty() || json.hours() <= 0) {
                LOGGER.warn("Production recipe {}: needs at least one output and hours > 0, ignored", id);
                return;
            }
            recipes.add(new ProductionRecipe(id.toString(), inputs, outputs, json.hours()));
        });
        ProductionLibrary.replaceAll(recipes);
        LOGGER.info("Loaded {} village production recipes", recipes.size());
    }

    // Os itens em texto (o core não conhece Identifier). Quantidade menor que 1 ou item que não
    // existe (erro de digitação) ficam de fora, com aviso no log.
    private static Map<String, Integer> items(Identifier recipe, Map<Identifier, Integer> items) {
        Map<String, Integer> result = new LinkedHashMap<>();
        items.forEach((item, amount) -> {
            if (amount <= 0) {
                return;
            }
            // "oldworld:material" = o MATERIAL DE CONSTRUÇÃO da vila (um número, não um item).
            if (BuiltInRegistries.ITEM.getOptional(item).isEmpty()
                    && !item.toString().equals(ConstructionSite.MISSING_MATERIAL)) {
                LOGGER.warn("Production recipe {}: unknown item '{}', ignored", recipe, item);
                return;
            }
            result.put(item.toString(), amount);
        });
        return result;
    }
}
