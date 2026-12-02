package com.oldworld.client.settings;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Properties;

// CONFIGURAÇÕES do mod que são SÓ DO CLIENTE (o que este jogador vê, não o que acontece no mundo).
// Diferente das do world/ModSettings (que o servidor guarda), estas ficam num arquivo no PC do jogador:
// config/oldworld-client.properties. Valem em qualquer mundo ou servidor.
// A tela de configurações (K) mostra estas linhas depois das do servidor.
//  - "clouds_in_city_view": mostrar as nuvens na visão de cima da vila (padrão: desligado, elas tapam a vila)
public final class ClientSettings {
    private ClientSettings() {
    }

    public static final String CLOUDS_IN_CITY_VIEW = "clouds_in_city_view";

    private static final Logger LOGGER = LoggerFactory.getLogger("oldworld");

    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("oldworld-client.properties");

    private static boolean cloudsInCityView = false;

    // Lê o arquivo (se não existir, fica tudo no padrão).
    public static void load() {
        if (!Files.exists(FILE)) {
            return;
        }
        Properties properties = new Properties();
        try (Reader reader = Files.newBufferedReader(FILE)) {
            properties.load(reader);
            cloudsInCityView = Boolean.parseBoolean(properties.getProperty(CLOUDS_IN_CITY_VIEW, "false"));
        } catch (IOException e) {
            LOGGER.warn("Could not read {}", FILE, e);
        }
    }

    private static void save() {
        Properties properties = new Properties();
        properties.setProperty(CLOUDS_IN_CITY_VIEW, Boolean.toString(cloudsInCityView));
        try {
            Files.createDirectories(FILE.getParent());
            try (Writer writer = Files.newBufferedWriter(FILE)) {
                properties.store(writer, "oldworld client settings");
            }
        } catch (IOException e) {
            LOGGER.warn("Could not save {}", FILE, e);
        }
    }

    public static boolean cloudsInCityView() {
        return cloudsInCityView;
    }

    public static void setCloudsInCityView(boolean enabled) {
        cloudsInCityView = enabled;
        save();
    }

    // Os ids das configurações do cliente, na ordem da tela.
    public static List<String> ids() {
        return List.of(CLOUDS_IN_CITY_VIEW);
    }

    public static boolean get(String id) {
        return switch (id) {
            case CLOUDS_IN_CITY_VIEW -> cloudsInCityView;
            default -> false;
        };
    }

    public static void set(String id, boolean enabled) {
        switch (id) {
            case CLOUDS_IN_CITY_VIEW -> setCloudsInCityView(enabled);
            default -> {
            }
        }
    }
}
