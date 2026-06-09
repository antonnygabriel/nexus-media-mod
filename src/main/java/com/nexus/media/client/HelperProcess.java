package com.nexus.media.client;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.nexus.media.NexusMediaMod;
import net.fabricmc.loader.api.FabricLoader;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Base64;

/**
 * Extrai o helper .exe dos recursos do mod, inicia o processo e faz a ponte:
 * le o stdout (JSON) atualizando o MediaState e envia comandos pelo stdin.
 */
public class HelperProcess {
    private static final String HELPER_RESOURCE = "/helper/nexus-media-helper.exe";

    private final MediaState state;
    private Process process;
    private BufferedWriter writer;

    public HelperProcess(MediaState state) {
        this.state = state;
    }

    public void start() {
        try {
            Path exe = extractHelper();
            ProcessBuilder pb = new ProcessBuilder(exe.toString());
            pb.redirectErrorStream(false);
            process = pb.start();

            writer = new BufferedWriter(
                    new OutputStreamWriter(process.getOutputStream(), StandardCharsets.UTF_8));

            Thread reader = new Thread(this::readLoop, "NexusMedia-Helper-Reader");
            reader.setDaemon(true);
            reader.start();

            NexusMediaMod.LOGGER.info("[Nexus Media] Helper iniciado: {}", exe);
        } catch (Exception e) {
            NexusMediaMod.LOGGER.error("[Nexus Media] Falha ao iniciar o helper", e);
        }
    }

    /**
     * Extrai o helper para uma pasta estavel (gameDir/nexusmedia) e so re-extrai quando a versao do
     * mod muda. Evita jogar 88 MB no temp a cada inicializacao e da um caminho fixo (melhor com antivirus).
     */
    private Path extractHelper() throws IOException {
        Path dir = FabricLoader.getInstance().getGameDir().resolve("nexusmedia");
        Files.createDirectories(dir);
        Path exe = dir.resolve("nexus-media-helper.exe");
        Path stamp = dir.resolve("helper.version");

        String version = FabricLoader.getInstance().getModContainer(NexusMediaMod.MOD_ID)
                .map(c -> c.getMetadata().getVersion().getFriendlyString())
                .orElse("dev");

        boolean upToDate = Files.exists(exe) && Files.exists(stamp)
                && version.equals(Files.readString(stamp, StandardCharsets.UTF_8).trim());

        if (!upToDate) {
            try (InputStream in = HelperProcess.class.getResourceAsStream(HELPER_RESOURCE)) {
                if (in == null) {
                    throw new FileNotFoundException("Helper nao encontrado em " + HELPER_RESOURCE
                            + " (compile o projeto C# e copie o exe para src/main/resources/helper/)");
                }
                Files.copy(in, exe, StandardCopyOption.REPLACE_EXISTING);
                Files.writeString(stamp, version, StandardCharsets.UTF_8);
            } catch (IOException copyErr) {
                // se o exe esta em uso (outra instancia) e ja existe, usa o que tem
                if (!Files.exists(exe)) throw copyErr;
                NexusMediaMod.LOGGER.warn("[Nexus Media] Nao deu pra atualizar o helper; usando o existente.", copyErr);
            }
        }
        return exe;
    }

    private void readLoop() {
        try (BufferedReader br = new BufferedReader(
                new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = br.readLine()) != null) {
                handleLine(line);
            }
        } catch (IOException ignored) {
            // processo terminou
        }
    }

    private void handleLine(String line) {
        try {
            JsonObject o = JsonParser.parseString(line).getAsJsonObject();
            String type = o.has("type") ? o.get("type").getAsString() : "";

            switch (type) {
                case "now_playing" -> {
                    state.hasMedia = true;
                    state.playing = o.has("playing") && o.get("playing").getAsBoolean();
                    state.title = getStr(o, "title");
                    state.artist = getStr(o, "artist");
                    state.app = getStr(o, "app");
                    state.durationSec = getNum(o, "duration");
                    state.positionSec = getNum(o, "position");
                    state.progressUpdatedAt = System.currentTimeMillis();
                    String thumb = getStr(o, "thumbnail");
                    if (!thumb.isEmpty()) {
                        state.thumbnail = Base64.getDecoder().decode(thumb);
                        state.thumbnailDirty = true;
                    }
                }
                case "progress" -> {
                    state.playing = o.has("playing") && o.get("playing").getAsBoolean();
                    state.durationSec = getNum(o, "duration");
                    state.positionSec = getNum(o, "position");
                    state.progressUpdatedAt = System.currentTimeMillis();
                }
                case "spotify_status" -> {
                    state.spotifyLoggedIn = o.has("loggedIn") && o.get("loggedIn").getAsBoolean();
                    if (o.has("premium")) state.spotifyPremium = o.get("premium").getAsBoolean();
                }
                case "spotify_player" -> {
                    state.shuffle = o.has("shuffle") && o.get("shuffle").getAsBoolean();
                    state.repeat = getStr(o, "repeat");
                    state.volume = o.has("volume") && !o.get("volume").isJsonNull() ? o.get("volume").getAsInt() : -1;
                    if (o.has("premium")) state.spotifyPremium = o.get("premium").getAsBoolean();
                }
                case "search_results" -> {
                    java.util.List<SpotifyTrack> list = new java.util.ArrayList<>();
                    if (o.has("items") && o.get("items").isJsonArray()) {
                        for (var el : o.getAsJsonArray("items")) {
                            JsonObject t = el.getAsJsonObject();
                            list.add(new SpotifyTrack(getStr(t, "title"), getStr(t, "artist"),
                                    getStr(t, "uri"), getStr(t, "albumUri"), getStr(t, "image")));
                        }
                    }
                    state.searchResults = list;
                }
                case "spectrum" -> {
                    if (o.has("bands") && o.get("bands").isJsonArray()) {
                        var arr = o.getAsJsonArray("bands");
                        float[] bands = new float[arr.size()];
                        for (int i = 0; i < arr.size(); i++) {
                            bands[i] = arr.get(i).getAsFloat();
                        }
                        state.spectrum = bands;
                    }
                }
                case "nothing" -> state.hasMedia = false;
                case "error" -> NexusMediaMod.LOGGER.warn("[Nexus Media] Helper: {}", getStr(o, "message"));
                default -> { }
            }
        } catch (Exception ignored) {
            // linha malformada, ignora
        }
    }

    private static String getStr(JsonObject o, String key) {
        return o.has(key) && !o.get(key).isJsonNull() ? o.get(key).getAsString() : "";
    }

    private static double getNum(JsonObject o, String key) {
        try {
            return o.has(key) && !o.get(key).isJsonNull() ? o.get(key).getAsDouble() : 0;
        } catch (Exception e) {
            return 0;
        }
    }

    /** Envia um comando (play, pause, playpause, next, prev, volup, voldown, mute). */
    public synchronized void send(String cmd) {
        if (writer == null) return;
        try {
            writer.write(cmd);
            writer.write("\n");
            writer.flush();
        } catch (IOException e) {
            NexusMediaMod.LOGGER.warn("[Nexus Media] Falha ao enviar comando '{}'", cmd);
        }
    }

    public void stop() {
        if (process != null) {
            process.destroy();
        }
    }
}
