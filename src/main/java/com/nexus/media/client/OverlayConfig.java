package com.nexus.media.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.nexus.media.NexusMediaMod;
import net.fabricmc.loader.api.FabricLoader;

import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Posicao do card, persistida em config/nexusmedia.json.
 * x/y = -1 significa "ainda nao definido" -> usa o canto superior direito por padrao.
 */
public class OverlayConfig {
    public int x = -1;
    public int y = -1;
    /** Escala do card (1.0 = padrao). */
    public float scale = 1.0f;
    /** "dark", "light", "glass", "neon", "aurora" ou "auto". */
    public String theme = "dark";

    // ----- spotify (opcional) -----
    /** "pc" = midia do Windows; "spotify" = puxa da Spotify Web API. */
    public String source = "pc";
    public String spotifyClientId = "";
    /** Escala do painel unificado (tecla B). */
    public float panelScale = 1.0f;

    public void cycleTheme() {
        theme = switch (theme == null ? "dark" : theme) {
            case "dark" -> "light";
            case "light" -> "glass";
            case "glass" -> "neon";
            case "neon" -> "aurora";
            case "aurora" -> "hotbar";
            case "hotbar" -> "auto";
            default -> "dark";
        };
        save();
    }

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private static Path file() {
        return FabricLoader.getInstance().getConfigDir().resolve("nexusmedia.json");
    }

    public static OverlayConfig load() {
        Path f = file();
        if (Files.exists(f)) {
            try (Reader r = Files.newBufferedReader(f, StandardCharsets.UTF_8)) {
                OverlayConfig cfg = GSON.fromJson(r, OverlayConfig.class);
                if (cfg != null) return cfg;
            } catch (Exception e) {
                NexusMediaMod.LOGGER.warn("[Nexus Media] Falha ao ler config, usando padrao", e);
            }
        }
        return new OverlayConfig();
    }

    public void save() {
        try (Writer w = Files.newBufferedWriter(file(), StandardCharsets.UTF_8)) {
            GSON.toJson(this, w);
        } catch (Exception e) {
            NexusMediaMod.LOGGER.warn("[Nexus Media] Falha ao salvar config", e);
        }
    }
}
