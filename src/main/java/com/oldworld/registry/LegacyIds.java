package com.oldworld.registry;

import com.oldworld.OldWorld;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;

// O mod se chamava "villagemod" antes de virar "Old World" (id "oldworld").
// Mundos antigos guardam os blocos e itens como "villagemod:village_marker", "villagemod:copper_coin"...
// Sem isto, o jogo não acharia esses ids e trocaria os blocos por ar (e sumiria com os itens).
// O addAlias (da Fabric API) diz ao registro: "quando pedirem o id velho, entregue o novo".
public final class LegacyIds {
    private static final String OLD_NAMESPACE = "villagemod";

    private LegacyIds() {
    }

    // Chamado pelo OldWorld DEPOIS de registrar os blocos e itens (precisa deles já registrados).
    public static void initialize() {
        addAliases(BuiltInRegistries.BLOCK);
        addAliases(BuiltInRegistries.ITEM);
    }

    // Para cada id "oldworld:x" do registro, cria o apelido "villagemod:x".
    private static void addAliases(Registry<?> registry) {
        for (Identifier id : registry.keySet()) {
            if (id.getNamespace().equals(OldWorld.MOD_ID)) {
                registry.addAlias(Identifier.fromNamespaceAndPath(OLD_NAMESPACE, id.getPath()), id);
            }
        }
    }
}
