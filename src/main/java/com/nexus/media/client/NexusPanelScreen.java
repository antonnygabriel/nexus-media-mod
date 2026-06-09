package com.nexus.media.client;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Locale;

/**
 * Painel unico (tecla B): tocando agora, controles, busca, conectar e fonte — tudo num lugar.
 * Tema aplicado (mesmo do card), redimensionavel (scroll) e com botao de Ajustes.
 */
@Environment(EnvType.CLIENT)
public class NexusPanelScreen extends Screen {
    private static final int LW = 204;
    private static final int ROW_H = 22;
    private static final int THUMB = 18;
    private static final Identifier NP_ID = new Identifier("nexusmedia", "panel_np");

    private final OverlayConfig config = NexusMediaClient.CONFIG;
    private final MediaState state = NexusMediaClient.STATE;

    private Theme th;

    private String inputText = "";
    private boolean inputFocused;
    private boolean inputIsClientId;

    private NativeImageBackedTexture npTex;
    private byte[] npThumbRef;
    private final List<NativeImageBackedTexture> thumbTex = new ArrayList<>();
    private Identifier[] thumbIds = new Identifier[0];
    private List<SpotifyTrack> texturedFor;

    private int[] rSource, rSettings, rConnect, rSearch, rPrev, rPlay, rNext, rShuffle, rRepeat, rVolDown, rVolUp, rInput, rReconnect;
    private int[] seekBar;
    private int listTop = -1;

    public NexusPanelScreen() { super(Text.literal("Nexus Media")); }

    private float scale() { return MathHelper.clamp(config.panelScale <= 0 ? 1f : config.panelScale, 0.6f, 2.0f); }
    private boolean isSpotify() { return "spotify".equals(config.source); }
    private boolean canControl() { return !isSpotify() || state.spotifyPremium; }
    private int acc() { return th.accent; }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        renderBackground(ctx);
        refreshTextures();
        th = Theme.of(config.theme, state.accentColor);

        float s = scale();
        int localH = (int) (height / s);
        double lx = mouseX / s, ly = mouseY / s;

        MatrixStack m = ctx.getMatrices();
        m.push();
        m.scale(s, s, 1f);
        draw(ctx, lx, ly, localH);
        m.pop();
    }

    private void draw(DrawContext ctx, double mx, double my, int localH) {
        ctx.fillGradient(0, 0, LW, localH, th.bgTop, th.bgBot);
        if (th.glass) ctx.fillGradient(0, 0, LW, localH / 2, 0x22FFFFFF, 0x00FFFFFF);
        ctx.fill(LW, 0, LW + 2, localH, acc());

        ctx.drawTextWithShadow(textRenderer, Text.literal("♪ Nexus Media"), 10, 9, acc());
        rSettings = new int[]{LW - 22, 5, 16, 16};
        drawButton(ctx, rSettings, "⚙", mx, my, false, true);
        ctx.fill(10, 24, LW - 10, 25, ColorUtil.withAlpha(acc(), 0x55));

        rSource = rConnect = rSearch = rPrev = rPlay = rNext = rShuffle = rRepeat = rVolDown = rVolUp = rInput = rReconnect = null;
        seekBar = null; listTop = -1;

        if (isSpotify() && !state.spotifyLoggedIn) {
            drawLogin(ctx, mx, my);
            drawFooter(ctx, mx, my, localH);
            return;
        }

        int y = 30;
        y = drawNowPlaying(ctx, y);
        y = drawTransport(ctx, mx, my, y + 4);
        if (isSpotify()) y = drawSpotifyControls(ctx, mx, my, y + 4);
        else y = drawVolume(ctx, mx, my, y + 4);

        if (isSpotify() && state.spotifyLoggedIn) {
            String accLbl = state.spotifyPremium ? "● Premium" : "○ Free";
            ctx.drawTextWithShadow(textRenderer, Text.literal(accLbl), 10, y + 4, state.spotifyPremium ? acc() : th.time);
            rReconnect = new int[]{LW - 80, y, 72, 14};
            drawButton(ctx, rReconnect, "reconectar", mx, my, false, true);
            y += 18;
            ctx.fill(10, y, LW - 10, y + 1, ColorUtil.withAlpha(0xFFFFFF, 0x22));
            y += 6;
            drawSearch(ctx, mx, my, y, localH);
        }

        drawFooter(ctx, mx, my, localH);
    }

    private void drawFooter(DrawContext ctx, double mx, double my, int localH) {
        rSource = new int[]{10, localH - 22, LW - 20, 18};
        drawButton(ctx, rSource, "Fonte: " + (isSpotify() ? "Spotify" : "PC"), mx, my, isSpotify(), true);
    }

    private void drawLogin(DrawContext ctx, double mx, double my) {
        if (config.spotifyClientId == null || config.spotifyClientId.isBlank()) {
            String[] lines = {"Crie um app gratis em", "developer.spotify.com", "",
                    "Redirect URI:", "127.0.0.1:8888/callback", "", "Cole o Client ID abaixo:"};
            int ty = 32;
            for (String l : lines) { ctx.drawTextWithShadow(textRenderer, Text.literal(l), 10, ty, th.artist); ty += 10; }
            inputIsClientId = true;
            rInput = new int[]{10, 104, LW - 20, 16};
            drawInput(ctx, rInput, "Client ID");
            rConnect = new int[]{10, 124, LW - 20, 18};
            drawButton(ctx, rConnect, "Salvar ID", mx, my, true, true);
        } else {
            ctx.drawTextWithShadow(textRenderer, Text.literal("Conecte sua conta Spotify:"), 10, 36, th.artist);
            rConnect = new int[]{10, 52, LW - 20, 18};
            drawButton(ctx, rConnect, "Conectar Spotify", mx, my, true, true);
            ctx.drawTextWithShadow(textRenderer, Text.literal("(autorize no navegador)"), 10, 76, th.time);
        }
    }

    private int drawNowPlaying(DrawContext ctx, int y) {
        int art = 44, ax = 10, ay = y;
        if (npTex != null) ctx.drawTexture(NP_ID, ax, ay, 0, 0, art, art, art, art);
        else ctx.fill(ax, ay, ax + art, ay + art, th.albumPlaceholder);
        ctx.drawBorder(ax - 1, ay - 1, art + 2, art + 2, ColorUtil.withAlpha(acc(), 0xAA));

        int tx = ax + art + 8;
        boolean has = state.hasMedia;
        ctx.drawTextWithShadow(textRenderer, Text.literal(trim(has ? (state.title.isEmpty() ? "—" : state.title) : "Nada tocando", LW - tx - 8)), tx, y + 2, th.title);
        ctx.drawTextWithShadow(textRenderer, Text.literal(trim(has ? state.artist : "", LW - tx - 8)), tx, y + 14, th.artist);

        double dur = state.durationSec, pos = state.interpolatedPosition();
        ctx.drawTextWithShadow(textRenderer, Text.literal(dur > 0 ? fmt(pos) + " / " + fmt(dur) : "--:--"), tx, y + 28, th.time);

        int bx0 = 10, bx1 = LW - 10, by = y + art + 6;
        ctx.fill(bx0, by, bx1, by + 4, th.trail);
        if (dur > 0) {
            float frac = (float) MathHelper.clamp(pos / dur, 0, 1);
            int fx = bx0 + Math.round((bx1 - bx0) * frac);
            ctx.fill(bx0, by, fx, by + 4, acc());
            ctx.fill(fx - 1, by - 1, fx + 2, by + 5, th.knob);
        }
        seekBar = new int[]{bx0, by, bx1};
        return by + 8;
    }

    private int drawTransport(DrawContext ctx, double mx, double my, int y) {
        int bw = 36, h = 18, gap = 8, total = bw * 3 + gap * 2, x = (LW - total) / 2;
        boolean en = canControl();
        rPrev = new int[]{x, y, bw, h};
        rPlay = new int[]{x + bw + gap, y, bw, h};
        rNext = new int[]{x + 2 * (bw + gap), y, bw, h};
        drawButton(ctx, rPrev, "◀◀", mx, my, false, en);
        drawButton(ctx, rPlay, state.playing ? "❚❚" : "▶", mx, my, true, en);
        drawButton(ctx, rNext, "▶▶", mx, my, false, en);
        return y + h;
    }

    private int drawSpotifyControls(DrawContext ctx, double mx, double my, int y) {
        boolean en = canControl();
        rShuffle = new int[]{10, y, 90, 16};
        rRepeat = new int[]{LW - 100, y, 90, 16};
        drawToggle(ctx, rShuffle, "Shuffle", state.shuffle, mx, my, en);
        drawToggle(ctx, rRepeat, "Repeat", !"off".equals(state.repeat), mx, my, en);
        return drawVolume(ctx, mx, my, y + 20);
    }

    private int drawVolume(DrawContext ctx, double mx, double my, int y) {
        boolean en = canControl();
        ctx.drawTextWithShadow(textRenderer, Text.literal("Volume"), 10, y + 3, en ? th.title : th.time);
        rVolDown = new int[]{64, y, 16, 14};
        rVolUp = new int[]{LW - 28, y, 16, 14};
        drawButton(ctx, rVolDown, "−", mx, my, false, en);
        drawButton(ctx, rVolUp, "+", mx, my, false, en);
        String vol = state.volume >= 0 ? state.volume + "%" : (isSpotify() ? "--" : "sys");
        ctx.drawCenteredTextWithShadow(textRenderer, Text.literal(vol), (84 + LW - 28) / 2, y + 3, en ? acc() : th.time);
        return y + 16;
    }

    private void drawSearch(DrawContext ctx, double mx, double my, int y, int localH) {
        inputIsClientId = false;
        rInput = new int[]{10, y, LW - 20, 16};
        drawInput(ctx, rInput, "Buscar musica...");
        rSearch = new int[]{10, y + 20, LW - 20, 14};
        drawButton(ctx, rSearch, "Buscar", mx, my, true, true);

        listTop = y + 40;
        List<SpotifyTrack> results = state.searchResults;
        int maxRows = Math.max(0, (localH - 30 - listTop) / ROW_H);
        for (int i = 0; i < results.size() && i < maxRows; i++) {
            SpotifyTrack t = results.get(i);
            int ry = listTop + i * ROW_H;
            boolean hover = mx >= 4 && mx <= LW - 4 && my >= ry && my < ry + ROW_H - 1;
            if (hover) ctx.fill(4, ry - 1, LW - 4, ry + ROW_H - 2, ColorUtil.withAlpha(acc(), 0x40));
            if (i < thumbIds.length && thumbIds[i] != null)
                ctx.drawTexture(thumbIds[i], 8, ry, 0, 0, THUMB, THUMB, THUMB, THUMB);
            else ctx.fill(8, ry, 8 + THUMB, ry + THUMB, th.albumPlaceholder);
            ctx.drawBorder(8, ry, THUMB, THUMB, hover ? acc() : 0x66000000);
            int tx = 8 + THUMB + 6;
            ctx.drawTextWithShadow(textRenderer, Text.literal(trim(t.title(), LW - tx - 6)), tx, ry, th.title);
            ctx.drawTextWithShadow(textRenderer, Text.literal(trim(t.artist(), LW - tx - 6)), tx, ry + 10, th.artist);
        }
    }

    // ---------- widgets ----------
    private void drawButton(DrawContext ctx, int[] r, String label, double mx, double my, boolean primary, boolean enabled) {
        boolean hover = enabled && in(r, mx, my);
        int bg = !enabled ? 0xFF3A3A40 : primary ? (hover ? th.accentHi() : acc()) : (hover ? 0x40FFFFFF : 0x22FFFFFF);
        ctx.fill(r[0], r[1], r[0] + r[2], r[1] + r[3], bg);
        int tc = !enabled ? 0xFF6A6A70 : primary ? primaryText() : th.title;
        ctx.drawCenteredTextWithShadow(textRenderer, Text.literal(label), r[0] + r[2] / 2, r[1] + (r[3] - 8) / 2, tc);
    }

    private void drawToggle(DrawContext ctx, int[] r, String label, boolean on, double mx, double my, boolean enabled) {
        boolean hover = enabled && in(r, mx, my);
        ctx.fill(r[0], r[1], r[0] + r[2], r[1] + r[3], hover ? 0x33FFFFFF : 0x1AFFFFFF);
        ctx.drawTextWithShadow(textRenderer, Text.literal(label), r[0] + 5, r[1] + (r[3] - 8) / 2, enabled ? th.title : th.time);
        int bs = 10, bx = r[0] + r[2] - bs - 5, by = r[1] + (r[3] - bs) / 2;
        ctx.fill(bx, by, bx + bs, by + bs, on && enabled ? acc() : 0x33FFFFFF);
        ctx.drawBorder(bx, by, bs, bs, on && enabled ? th.accentHi() : 0x55FFFFFF);
        if (on && enabled) ctx.drawTextWithShadow(textRenderer, Text.literal("✓"), bx + 1, by + 1, primaryText());
    }

    private void drawInput(DrawContext ctx, int[] r, String placeholder) {
        ctx.fill(r[0], r[1], r[0] + r[2], r[1] + r[3], 0xC0000000);
        ctx.drawBorder(r[0], r[1], r[2], r[3], inputFocused ? acc() : 0x55FFFFFF);
        String shown = inputText.isEmpty() ? placeholder : inputText;
        int col = inputText.isEmpty() ? 0xFF707078 : 0xFFFFFFFF;
        String fit = trim(shown, r[2] - 10);
        ctx.drawTextWithShadow(textRenderer, Text.literal(fit + (inputFocused && (System.currentTimeMillis() / 500) % 2 == 0 ? "_" : "")), r[0] + 4, r[1] + (r[3] - 8) / 2, col);
    }

    private int primaryText() {
        return ColorUtil.luminance(acc()) > 0.6f ? 0xFF0A0A0A : 0xFFFFFFFF;
    }

    private boolean in(int[] r, double mx, double my) {
        return r != null && mx >= r[0] && mx <= r[0] + r[2] && my >= r[1] && my <= r[1] + r[3];
    }

    // ---------- input ----------
    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button != 0) return false;
        float s = scale();
        double mx = mouseX / s, my = mouseY / s;
        inputFocused = in(rInput, mx, my);

        if (in(rSettings, mx, my)) { client.setScreen(new NexusSettingsScreen()); return true; }
        if (in(rSource, mx, my)) { toggleSource(); return true; }
        if (in(rConnect, mx, my)) {
            if (inputIsClientId && (config.spotifyClientId == null || config.spotifyClientId.isBlank())) {
                config.spotifyClientId = inputText.trim();
                config.save();
                NexusMediaClient.HELPER.send("spotify_setid " + config.spotifyClientId);
                inputText = "";
            } else NexusMediaClient.HELPER.send("spotify_login");
            return true;
        }
        if (in(rReconnect, mx, my)) { NexusMediaClient.HELPER.send("spotify_login"); return true; }
        if (in(rSearch, mx, my)) { doSearch(); return true; }
        if (in(rPrev, mx, my) && canControl()) { NexusMediaClient.HELPER.send("prev"); return true; }
        if (in(rPlay, mx, my) && canControl()) { NexusMediaClient.HELPER.send("playpause"); return true; }
        if (in(rNext, mx, my) && canControl()) { NexusMediaClient.HELPER.send("next"); return true; }
        if (in(rVolDown, mx, my) && canControl()) { NexusMediaClient.HELPER.send("voldown"); return true; }
        if (in(rVolUp, mx, my) && canControl()) { NexusMediaClient.HELPER.send("volup"); return true; }
        if (in(rShuffle, mx, my) && canControl()) { NexusMediaClient.HELPER.send("spotify_shuffle"); return true; }
        if (in(rRepeat, mx, my) && canControl()) { NexusMediaClient.HELPER.send("spotify_repeat"); return true; }

        if (seekBar != null && canControl() && mx >= seekBar[0] && mx <= seekBar[2] && my >= seekBar[1] - 3 && my <= seekBar[1] + 7 && state.durationSec > 0) {
            float frac = MathHelper.clamp((float) ((mx - seekBar[0]) / (seekBar[2] - seekBar[0])), 0f, 1f);
            NexusMediaClient.HELPER.send(String.format(Locale.ROOT, "seek %.2f", frac * state.durationSec));
            return true;
        }

        if (listTop >= 0 && my >= listTop && mx < LW) {
            int idx = (int) ((my - listTop) / ROW_H);
            List<SpotifyTrack> results = state.searchResults;
            if (idx >= 0 && idx < results.size()) {
                if (!state.spotifyPremium) return true;
                SpotifyTrack t = results.get(idx);
                NexusMediaClient.HELPER.send("spotify_play " + t.uri() + " " + t.albumUri());
                return true;
            }
        }
        return false;
    }

    private void toggleSource() {
        config.source = isSpotify() ? "pc" : "spotify";
        config.save();
        NexusMediaClient.HELPER.send("set_source " + config.source);
    }

    private void doSearch() {
        String q = inputText.trim();
        if (!q.isEmpty()) NexusMediaClient.HELPER.send("spotify_search " + q);
    }

    @Override
    public boolean charTyped(char chr, int modifiers) {
        if (inputFocused && chr >= 32 && chr != 127 && inputText.length() < 120) { inputText += chr; return true; }
        return super.charTyped(chr, modifiers);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (inputFocused) {
            if (keyCode == 259 && !inputText.isEmpty()) { inputText = inputText.substring(0, inputText.length() - 1); return true; }
            if (keyCode == 257 || keyCode == 335) {
                if (inputIsClientId) {
                    config.spotifyClientId = inputText.trim();
                    config.save();
                    NexusMediaClient.HELPER.send("spotify_setid " + config.spotifyClientId);
                    inputText = "";
                } else doSearch();
                return true;
            }
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double amount) {
        config.panelScale = MathHelper.clamp(scale() + (float) amount * 0.1f, 0.6f, 2.0f);
        config.save();
        return true;
    }

    // ---------- texturas ----------
    private void refreshTextures() {
        if (state.thumbnail != npThumbRef) {
            if (npTex != null) { npTex.close(); npTex = null; }
            if (state.thumbnail != null) npTex = register(NP_ID, state.thumbnail);
            npThumbRef = state.thumbnail;
        }
        List<SpotifyTrack> results = state.searchResults;
        if (results != texturedFor) {
            for (NativeImageBackedTexture t : thumbTex) t.close();
            thumbTex.clear();
            thumbIds = new Identifier[results.size()];
            for (int i = 0; i < results.size(); i++) {
                String b64 = results.get(i).image();
                if (b64 == null || b64.isEmpty()) continue;
                Identifier id = new Identifier("nexusmedia", "panel_thumb_" + i);
                NativeImageBackedTexture tex = register(id, Base64.getDecoder().decode(b64));
                if (tex != null) { thumbTex.add(tex); thumbIds[i] = id; }
            }
            texturedFor = results;
        }
    }

    private NativeImageBackedTexture register(Identifier id, byte[] bytes) {
        try {
            BufferedImage bi = ImageIO.read(new ByteArrayInputStream(bytes));
            if (bi == null) return null;
            int w = bi.getWidth(), h = bi.getHeight();
            NativeImage img = new NativeImage(w, h, false);
            for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
                int argb = bi.getRGB(x, y);
                int a = (argb >>> 24) & 0xFF, r = (argb >> 16) & 0xFF, g = (argb >> 8) & 0xFF, b = argb & 0xFF;
                img.setColor(x, y, (a << 24) | (b << 16) | (g << 8) | r);
            }
            NativeImageBackedTexture tex = new NativeImageBackedTexture(img);
            client.getTextureManager().registerTexture(id, tex);
            return tex;
        } catch (Exception e) { return null; }
    }

    private String trim(String s, int maxW) {
        if (s == null || s.isEmpty()) return "";
        if (textRenderer.getWidth(s) <= maxW) return s;
        return textRenderer.trimToWidth(s, maxW - textRenderer.getWidth("…")) + "…";
    }

    private static String fmt(double seconds) {
        int s = (int) Math.round(seconds);
        return (s / 60) + ":" + String.format("%02d", s % 60);
    }

    @Override
    public void removed() {
        if (npTex != null) npTex.close();
        for (NativeImageBackedTexture t : thumbTex) t.close();
        thumbTex.clear();
        super.removed();
    }

    @Override
    public boolean shouldPause() { return false; }
}
