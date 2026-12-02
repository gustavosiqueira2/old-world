package com.oldworld.world;

import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.oldworld.core.village.RoadType;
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
import java.util.List;
import java.util.Map;

// Lê os TIPOS DE RUA: data/<ns>/road/<nome>.json  ->  {"width": 3, "block": "minecraft:dirt_path"}
// Recarrega com /reload, igual às plantas (BlueprintLoader).
public class RoadLoader extends SimpleJsonResourceReloadListener<RoadLoader.RoadJson> {
    private static final Logger LOGGER = LogUtils.getLogger();

    public record RoadJson(int width, Identifier block) {
    }

    private static final Codec<RoadJson> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.INT.optionalFieldOf("width", 3).forGetter(RoadJson::width),
            Identifier.CODEC.fieldOf("block").forGetter(RoadJson::block)
    ).apply(instance, RoadJson::new));

    public RoadLoader() {
        super(CODEC, FileToIdConverter.json("road"));
    }

    public static void initialize() {
        ResourceLoader.get(PackType.SERVER_DATA).registerReloadListener(ModRegistry.id("roads"), new RoadLoader());
    }

    @Override
    protected void apply(Map<Identifier, RoadJson> loaded, ResourceManager resourceManager, ProfilerFiller profiler) {
        List<RoadType> types = new ArrayList<>();
        loaded.forEach((id, json) -> {
            if (!BuiltInRegistries.BLOCK.containsKey(json.block())) {
                LOGGER.warn("Road {}: unknown block '{}', ignored", id, json.block());
                return;
            }
            types.add(new RoadType(id.toString(), Math.clamp(json.width(), 1, 9), json.block().toString()));
        });
        RoadType.setAll(types);
        LOGGER.info("Loaded {} road types", types.size());
    }
}
