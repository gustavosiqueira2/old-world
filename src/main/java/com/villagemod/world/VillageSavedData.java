package com.villagemod.world;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.villagemod.core.village.Village;
import com.villagemod.core.village.VillageManager;
import com.villagemod.registry.ModRegistry;
import net.minecraft.core.UUIDUtil;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

// Salva as vilas no arquivo do mundo (fica em <mundo>/data/villagemod/villages.dat).
// É a "ponte" entre o core (Java puro) e o sistema de salvamento do Minecraft.
//
// Regra importante: TODA mudança nas vilas passa por aqui e chama setDirty().
// setDirty() avisa o jogo "estes dados mudaram, salve no próximo salvamento".
// Sem isso, a mudança se perde ao fechar o mundo.
public class VillageSavedData extends SavedData {

    // CODEC: a "receita" de como transformar uma Village em dados salvos e vice-versa.
    // Cada fieldOf("nome") vira um campo no arquivo; forGetter diz de onde ler o valor ao salvar;
    // apply(..., Village::new) diz como montar a Village de volta ao carregar.
    private static final Codec<Village> VILLAGE_CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.INT.fieldOf("id").forGetter(Village::id),
            Codec.STRING.fieldOf("name").forGetter(Village::name),
            Codec.STRING.fieldOf("dimension").forGetter(Village::dimension),
            Codec.INT.fieldOf("x").forGetter(Village::x),
            Codec.INT.fieldOf("y").forGetter(Village::y),
            Codec.INT.fieldOf("z").forGetter(Village::z),
            Codec.INT.fieldOf("radius").forGetter(Village::radius),
            // optionalFieldOf: se o campo não existir no arquivo (vilas salvas antes da H3.2),
            // usa a lista vazia em vez de dar erro. Assim mundos antigos continuam abrindo.
            UUIDUtil.CODEC.listOf().optionalFieldOf("residents", List.of()).forGetter(Village::residents)
    ).apply(instance, Village::new));

    // O arquivo inteiro: a lista de vilas e o próximo id.
    private static final Codec<VillageSavedData> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            VILLAGE_CODEC.listOf().fieldOf("villages").forGetter(data -> data.manager.all()),
            Codec.INT.fieldOf("next_id").forGetter(data -> data.manager.nextId())
    ).apply(instance, (villages, nextId) -> new VillageSavedData(new VillageManager(villages, nextId))));

    // Identificação do arquivo para o jogo. O último parâmetro (DataFixTypes) serve para o
    // Minecraft converter arquivos antigos entre versões; mods normalmente passam null.
    private static final SavedDataType<VillageSavedData> TYPE = new SavedDataType<>(
            ModRegistry.id("villages"), VillageSavedData::new, CODEC, null);

    private final VillageManager manager;

    // Mundo sem vilas ainda (primeira vez que o mod roda neste mundo).
    public VillageSavedData() {
        this(new VillageManager());
    }

    private VillageSavedData(VillageManager manager) {
        this.manager = manager;
    }

    // Pega os dados de vilas do servidor: carrega do arquivo, ou cria vazio se não existir.
    // Fica no armazenamento do SERVIDOR (e não de uma dimensão), assim vilas de todas as
    // dimensões ficam num lugar só.
    public static VillageSavedData get(MinecraftServer server) {
        return server.getDataStorage().computeIfAbsent(TYPE);
    }

    public Village found(String name, String dimension, int x, int y, int z) {
        Village village = manager.found(name, dimension, x, y, z);
        setDirty();
        return village;
    }

    public Optional<Village> abandonByMarker(String dimension, int x, int y, int z) {
        Optional<Village> village = manager.abandonByMarker(dimension, x, y, z);
        if (village.isPresent()) {
            setDirty();
        }
        return village;
    }

    public void addResident(Village village, UUID resident) {
        village.addResident(resident);
        setDirty();
    }

    public Optional<Village> removeResident(UUID resident) {
        Optional<Village> village = manager.removeResident(resident);
        if (village.isPresent()) {
            setDirty();
        }
        return village;
    }

    public Optional<Village> findById(int id) {
        return manager.findById(id);
    }

    public Optional<Village> findByMarker(String dimension, int x, int y, int z) {
        return manager.findByMarker(dimension, x, y, z);
    }

    public List<Village> all() {
        return manager.all();
    }
}
