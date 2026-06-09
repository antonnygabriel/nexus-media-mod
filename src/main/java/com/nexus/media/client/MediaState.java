package com.nexus.media.client;

/**
 * Estado atual da midia, compartilhado entre a thread que le o helper e a thread de render.
 * Campos volatile pois sao escritos pela thread do helper e lidos pela render thread.
 */
public class MediaState {
    public volatile boolean hasMedia = false;
    public volatile boolean playing = false;
    public volatile String title = "";
    public volatile String artist = "";
    public volatile String app = "";

    /** Bytes crus da capa (png/jpg). null = sem capa. */
    public volatile byte[] thumbnail = null;
    /** Marca que a capa mudou e a textura precisa ser reconstruida na render thread. */
    public volatile boolean thumbnailDirty = false;

    /** Cor de destaque (ARGB) extraida da capa. Default: roxo Discord-ish. */
    public volatile int accentColor = 0xFF5865F2;

    // ----- progresso -----
    /** Posicao (segundos) no instante da ultima atualizacao do helper. */
    public volatile double positionSec = 0;
    /** Duracao total (segundos). 0 = desconhecida/stream ao vivo. */
    public volatile double durationSec = 0;
    /** Momento (System.currentTimeMillis) em que positionSec foi recebido, para interpolar. */
    public volatile long progressUpdatedAt = 0;

    // ----- visualizador (espectro de audio) -----
    /** Niveis das bandas de frequencia (0..1), atualizado ~30x/s pelo helper. */
    public volatile float[] spectrum = new float[24];

    // ----- spotify -----
    public volatile boolean spotifyLoggedIn = false;
    public volatile boolean spotifyPremium = false;
    public volatile java.util.List<SpotifyTrack> searchResults = java.util.List.of();
    public volatile boolean shuffle = false;
    public volatile String repeat = "off";
    public volatile int volume = -1; // -1 = desconhecido

    /** Posicao interpolada agora, considerando o tempo passado se estiver tocando. */
    public double interpolatedPosition() {
        if (durationSec <= 0) return 0;
        double pos = positionSec;
        if (playing) {
            pos += (System.currentTimeMillis() - progressUpdatedAt) / 1000.0;
        }
        return Math.max(0, Math.min(pos, durationSec));
    }
}
