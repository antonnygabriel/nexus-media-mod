package com.nexus.media.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.nexus.media.NexusMediaMod;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.RotationAxis;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.util.Objects;

/**
 * Card "tocando agora" com temas (incl. Hotbar: equalizador na hotbar + capa girando como CD),
 * capa, progresso, equalizador, fade, escala e notificacoes no topo quando o card esta oculto.
 */
@Environment(EnvType.CLIENT)
public class MediaOverlay {
    private static final Identifier ALBUM_TEX_ID = new Identifier(NexusMediaMod.MOD_ID, "album_art");
    private static final Identifier CD_TEX_ID = new Identifier(NexusMediaMod.MOD_ID, "album_cd");

    public static final int PANEL_W = 214;
    public static final int PANEL_H = 64;
    private static final int MARGIN = 8;
    private static final long FADE_MS = 320;
    private static final float PRESENCE_SPEED = 7f;
    public static final float MIN_SCALE = 0.5f;
    public static final float MAX_SCALE = 2.5f;
    private static final long TOAST_MS = 2200;

    private final MediaState state;
    private final OverlayConfig config;

    private NativeImageBackedTexture albumTex;
    private NativeImageBackedTexture cdTex;
    private boolean hasTexture = false;
    private boolean hasCd = false;

    public boolean visible = true;

    private float presence = 0f;
    private long lastFrameMs = 0;
    private String lastTitle = null;
    private long trackChangeAt = 0;

    private float[] displaySpectrum = new float[24];
    private float cdAngle = 0f;
    private long lastTitleMs = 0;

    private String lastThemeSeen;

    // notificacoes
    private String toastText;
    private int toastColor = 0xFFFFFFFF;
    private boolean toastCover;
    private long toastUntil = 0;
    private String lastTitleToast;
    private Boolean lastPlayToast;

    public MediaOverlay(MediaState state, OverlayConfig config) {
        this.state = state;
        this.config = config;
    }

    // ---------- escala / posicao ----------
    public float scale() {
        float s = config.scale <= 0 ? 1f : config.scale;
        return MathHelper.clamp(s, MIN_SCALE, MAX_SCALE);
    }

    public int scaledWidth() { return Math.round(PANEL_W * scale()); }
    public int scaledHeight() { return Math.round(PANEL_H * scale()); }

    public int resolvedX(int screenW) {
        int x = config.x >= 0 ? config.x : screenW - scaledWidth() - MARGIN;
        return MathHelper.clamp(x, 0, Math.max(0, screenW - scaledWidth()));
    }

    public int resolvedY(int screenH) {
        int y = config.y >= 0 ? config.y : MARGIN;
        return MathHelper.clamp(y, 0, Math.max(0, screenH - scaledHeight()));
    }

    public static int seekBarLeft(int x) { return x + 8; }
    public static int seekBarRight(int x) { return x + PANEL_W - 8; }
    public static int seekBarTop(int y) { return y + PANEL_H - 9; }
    public static int seekBarHeight() { return 4; }

    // ---------- HUD ----------
    public void render(DrawContext ctx, float tickDelta) {
        MinecraftClient mc = MinecraftClient.getInstance();
        long now = System.currentTimeMillis();
        float dt = lastFrameMs == 0 ? 0 : (now - lastFrameMs) / 1000f;
        lastFrameMs = now;

        ensureTextures(mc);
        updateSpectrum(dt);

        boolean hotbar = "hotbar".equals(config.theme);
        boolean toastsOn = !visible || hotbar;

        // aviso de troca de tema
        if (!Objects.equals(config.theme, lastThemeSeen)) {
            if (lastThemeSeen != null) setToast("Tema: " + Theme.displayName(config.theme), 0xFFFFFFFF, false, now);
            lastThemeSeen = config.theme;
        }
        detectToasts(now, toastsOn);

        if (state.playing) cdAngle = (cdAngle + dt * 80f) % 360f;

        float target = state.hasMedia ? 1f : 0f;
        presence += (target - presence) * Math.min(1f, dt * PRESENCE_SPEED);

        if (visible) {
            if (hotbar) {
                if (presence > 0.01f && state.hasMedia) drawHotbar(ctx, mc, Math.min(1f, presence));
            } else if (presence >= 0.01f || state.hasMedia) {
                if (state.hasMedia && !state.title.equals(lastTitle)) { lastTitle = state.title; trackChangeAt = now; }
                float appear = ease(MathHelper.clamp((now - trackChangeAt) / (float) FADE_MS, 0f, 1f));
                float alpha = presence * (state.hasMedia ? appear : 1f);
                if (alpha >= 0.02f) {
                    int x = resolvedX(ctx.getScaledWindowWidth()) + Math.round((1f - appear) * 10f);
                    int y = resolvedY(ctx.getScaledWindowHeight());
                    drawCardAt(ctx, mc, x, y, alpha, false, scale());
                }
            }
        }

        renderToast(ctx, mc, now);
    }

    // ---------- modo HOTBAR ----------
    private void drawHotbar(DrawContext ctx, MinecraftClient mc, float alpha) {
        int sw = ctx.getScaledWindowWidth(), sh = ctx.getScaledWindowHeight();
        int hbW = 182, hbX = (sw - hbW) / 2, hbTop = sh - 22;
        int accent = state.accentColor;

        // equalizador subindo da hotbar
        int n = displaySpectrum.length;
        float bw = hbW / (float) n;
        int maxH = 40;
        float energy = 0;
        for (int i = 0; i < n; i++) {
            energy += displaySpectrum[i];
            int h = Math.round(displaySpectrum[i] * maxH);
            if (h < 1) continue;
            int bx = hbX + Math.round(i * bw);
            int bx2 = Math.max(bx + 1, hbX + Math.round((i + 1) * bw) - 1);
            ctx.fillGradient(bx, hbTop - h, bx2, hbTop,
                    mul(ColorUtil.withAlpha(accent, 0x05), alpha), mul(ColorUtil.withAlpha(accent, 0xC0), alpha));
        }
        energy = n > 0 ? energy / n : 0;

        // linha reativa no topo da hotbar (pulsa com a energia)
        int lineA = (int) (0x28 + MathHelper.clamp(energy, 0f, 1f) * 0xB0);
        ctx.fill(hbX, hbTop - 1, hbX + hbW, hbTop, mul(ColorUtil.withAlpha(accent, lineA), alpha));
        // brilho lateral nas pontas
        ctx.fill(hbX - 1, hbTop - 1, hbX + 1, hbTop, mul(ColorUtil.withAlpha(accent, 0xFF), alpha));
        ctx.fill(hbX + hbW - 1, hbTop - 1, hbX + hbW + 1, hbTop, mul(ColorUtil.withAlpha(accent, 0xFF), alpha));

        // fade reativo NA textura da hotbar (transparente no topo -> accent embaixo, pulsando)
        int eA = (int) (0x12 + MathHelper.clamp(energy, 0f, 1f) * 0x6E);
        ctx.fillGradient(hbX, hbTop, hbX + hbW, hbTop + 22,
                mul(ColorUtil.withAlpha(accent, 0x00), alpha), mul(ColorUtil.withAlpha(accent, eA), alpha));

        // CD girando no canto direito (compacto, sem borda)
        int cd = 40;
        int ccx = sw - 10 - cd / 2;
        int ccy = sh - 26 - cd / 2;
        drawCd(ctx, ccx, ccy, cd, alpha);
    }

    /** Desenha o CD (capa circular girando) centrado em (ccx,ccy) com tamanho cd. */
    private void drawCd(DrawContext ctx, int ccx, int ccy, int cd, float alpha) {
        if (hasCd) {
            MatrixStack m = ctx.getMatrices();
            m.push();
            m.translate(ccx, ccy, 0);
            m.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(cdAngle));
            RenderSystem.enableBlend();
            RenderSystem.setShaderColor(1f, 1f, 1f, alpha);
            ctx.drawTexture(CD_TEX_ID, -cd / 2, -cd / 2, 0, 0, cd, cd, cd, cd);
            RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
            m.pop();
        } else {
            ctx.fill(ccx - cd / 2, ccy - cd / 2, ccx + cd / 2, ccy + cd / 2, mul(0xFF24242A, alpha));
        }
        // eixo central pequeno (nao gira)
        ctx.fill(ccx - 1, ccy - 1, ccx + 2, ccy + 2, mul(ColorUtil.withAlpha(state.accentColor, 0xFF), alpha));
    }

    /** CD com a musica atual na tela inicial (menu). Chamado via ScreenEvents. */
    public void renderTitleCd(DrawContext ctx, MinecraftClient mc) {
        if (!state.hasMedia) return;
        long now = System.currentTimeMillis();
        float dt = lastTitleMs == 0 ? 0 : (now - lastTitleMs) / 1000f;
        lastTitleMs = now;
        ensureTextures(mc);
        if (state.playing) cdAngle = (cdAngle + dt * 80f) % 360f;

        int sw = ctx.getScaledWindowWidth(), sh = ctx.getScaledWindowHeight();
        int cd = 60, ccx = sw - 18 - cd / 2, ccy = sh / 2 - 8;
        drawCd(ctx, ccx, ccy, cd, 1f);

        // largura segura p/ o texto nao sair da tela (titulo longo)
        int maxW = 2 * Math.max(24, Math.min(ccx - 6, sw - ccx - 6));
        TextRenderer font = mc.textRenderer;
        String pre = state.playing ? "▶ " : "⏸ ";
        ctx.drawCenteredTextWithShadow(font, Text.literal(trim(font, pre + state.title, maxW)), ccx, ccy + cd / 2 + 8, 0xFFFFFFFF);
        if (!state.artist.isEmpty())
            ctx.drawCenteredTextWithShadow(font, Text.literal(trim(font, state.artist, maxW)), ccx, ccy + cd / 2 + 18, 0xFFB0B0B8);
    }

    // ---------- notificacoes ----------
    private void detectToasts(long now, boolean toastsOn) {
        if (state.hasMedia) {
            if (toastsOn) {
                if (lastTitleToast != null && !state.title.equals(lastTitleToast) && !state.title.isEmpty())
                    setToast(state.title + (state.artist.isEmpty() ? "" : " — " + state.artist), state.accentColor, true, now);
                if (lastPlayToast != null && state.playing != lastPlayToast)
                    setToast(state.playing ? "▶ Tocando" : "⏸ Pausado", state.accentColor, false, now);
            }
            lastTitleToast = state.title;
            lastPlayToast = state.playing;
        }
    }

    private void setToast(String text, int color, boolean cover, long now) {
        toastText = text;
        toastColor = color;
        toastCover = cover;
        toastUntil = now + TOAST_MS;
    }

    private void renderToast(DrawContext ctx, MinecraftClient mc, long now) {
        if (toastText == null || now >= toastUntil) return;
        TextRenderer font = mc.textRenderer;
        boolean cover = toastCover && hasTexture;
        int sw = ctx.getScaledWindowWidth();
        int iconW = cover ? 16 : 0, gap = cover ? 6 : 0, padX = 9, boxH = 20, r = 6;
        String txt = trim(font, toastText, Math.min(sw - 60, 240));
        int tw = font.getWidth(txt);
        int boxW = padX * 2 + iconW + gap + tw;
        int bx = (sw - boxW) / 2, by = 6;

        long rem = toastUntil - now, since = TOAST_MS - rem;
        float a = since < 150 ? since / 150f : (rem < 300 ? rem / 300f : 1f);

        fillRoundedV(ctx, bx, by, boxW, boxH, r, 0xF01C1C22, 0xF00E0E12, a);
        drawRoundedEdges(ctx, bx, by, boxW, boxH, r, ColorUtil.withAlpha(toastColor, 0x99), a);
        int ix = bx + padX;
        if (cover) {
            RenderSystem.enableBlend();
            RenderSystem.setShaderColor(1f, 1f, 1f, a);
            ctx.drawTexture(ALBUM_TEX_ID, ix, by + 2, 0, 0, 16, 16, 16, 16);
            RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
            ix += iconW + gap;
        }
        ctx.drawTextWithShadow(font, Text.literal(txt), ix, by + (boxH - 8) / 2, mul(0xFFFFFFFF, a));
    }

    // ---------- card ----------
    public void drawCardAt(DrawContext ctx, MinecraftClient mc, int x, int y, float alpha, boolean preview, float scale) {
        MatrixStack m = ctx.getMatrices();
        m.push();
        m.translate(x, y, 0);
        m.scale(scale, scale, 1f);
        drawCard(ctx, mc, 0, 0, alpha, preview);
        m.pop();
    }

    public void drawCard(DrawContext ctx, MinecraftClient mc, int x, int y, float alpha, boolean preview) {
        ensureTextures(mc);

        TextRenderer font = mc.textRenderer;
        Theme p = Theme.of(config.theme, state.accentColor);
        int accent = p.accent;
        boolean showData = state.hasMedia || preview;

        int r = 7;
        // sombra arredondada (no neon o glow substitui)
        if (!p.neon) {
            fillRoundedV(ctx, x + 1, y + 3, PANEL_W + 2, PANEL_H + 3, r, 0x40000000, 0x18000000, alpha * (p.glass ? 0.7f : 1f));
        }
        // fundo arredondado com gradiente
        fillRoundedV(ctx, x, y, PANEL_W, PANEL_H, r, p.bgTop, p.bgBot, alpha);
        if (p.glass) {
            // brilho especular no topo + dupla linha de luz (look Apple)
            fillRoundedV(ctx, x, y, PANEL_W, Math.round(PANEL_H * 0.55f), r,
                    ColorUtil.withAlpha(0xFFFFFF, 0x2C), ColorUtil.withAlpha(0xFFFFFF, 0x00), alpha);
            ctx.fill(x + r, y + 2, x + PANEL_W - r, y + 3, mul(0x59FFFFFF, alpha));
        }

        drawSpectrum(ctx, x, y, p, alpha);

        if (p.neon) {
            for (int gw = 3; gw >= 1; gw--)
                ctx.drawBorder(x - gw, y - gw, PANEL_W + 2 * gw, PANEL_H + 2 * gw,
                        mul(ColorUtil.withAlpha(accent, 0x12 + (3 - gw) * 0x14), alpha));
        }

        // barra de destaque a esquerda (trecho reto) + brilho do topo + borda arredondada
        ctx.fillGradient(x, y + r, x + 3, y + PANEL_H - r, mul(accent, alpha), mul(ColorUtil.darken(accent, 0.55f), alpha));
        ctx.fill(x + r, y + 1, x + PANEL_W - r, y + 2, mul(p.hi, alpha));
        drawRoundedEdges(ctx, x, y, PANEL_W, PANEL_H, r, p.border, alpha);

        int art = 44, ax = x + 8, ay = y + 8;
        if (hasTexture) ctx.drawTexture(ALBUM_TEX_ID, ax, ay, 0, 0, art, art, art, art);
        else ctx.fill(ax, ay, ax + art, ay + art, mul(p.albumPlaceholder, alpha));
        ctx.drawBorder(ax - 1, ay - 1, art + 2, art + 2, mul(ColorUtil.withAlpha(accent, 0xCC), alpha));

        int tx = ax + art + 8;
        int maxTextW = (x + PANEL_W - 12) - tx;
        String titleStr = showData ? (state.title.isEmpty() ? "Sem titulo" : state.title) : "Nada tocando";
        ctx.drawTextWithShadow(font, Text.literal(trim(font, titleStr, maxTextW)), tx, y + 9, mul(p.title, alpha));
        ctx.drawTextWithShadow(font, Text.literal(trim(font, showData ? state.artist : "", maxTextW)), tx, y + 20, mul(p.artist, alpha));

        int gx = x + PANEL_W - 15, gy = y + 7;
        ctx.fill(gx - 3, gy - 1, gx + 9, gy + 10, mul(ColorUtil.withAlpha(accent, 0x33), alpha));
        ctx.drawTextWithShadow(font, Text.literal(state.playing ? "▶" : "⏸"), gx, gy + 1, mul(accent, alpha));

        double dur = state.durationSec, pos = state.interpolatedPosition();
        ctx.drawTextWithShadow(font, Text.literal(dur > 0 ? fmt(pos) + " / " + fmt(dur) : "--:--"), tx, y + 32, mul(p.time, alpha));

        int bx0 = seekBarLeft(x), bx1 = seekBarRight(x), by = seekBarTop(y), barH = seekBarHeight();
        ctx.fill(bx0, by, bx1, by + barH, mul(p.trail, alpha));
        if (dur > 0) {
            float frac = (float) MathHelper.clamp(pos / dur, 0, 1);
            int fillX = bx0 + Math.round((bx1 - bx0) * frac);
            ctx.fillGradient(bx0, by, fillX, by + barH, mul(accent, alpha), mul(ColorUtil.darken(accent, 0.7f), alpha));
            ctx.fill(fillX - 2, by - 2, fillX + 3, by + barH + 2, mul(p.knob, alpha));
            ctx.fill(fillX - 1, by - 1, fillX + 2, by + barH + 1, mul(accent, alpha));
        }
    }

    private void updateSpectrum(float dt) {
        float[] spec = state.spectrum;
        if (spec == null || spec.length == 0) return;
        if (displaySpectrum.length != spec.length) displaySpectrum = new float[spec.length];
        for (int i = 0; i < spec.length; i++) {
            float t = MathHelper.clamp(spec[i], 0f, 1f);
            float speed = t > displaySpectrum[i] ? 18f : 8f;
            displaySpectrum[i] += (t - displaySpectrum[i]) * Math.min(1f, dt * speed);
        }
    }

    private void drawSpectrum(DrawContext ctx, int x, int y, Theme p, float alpha) {
        int n = displaySpectrum.length;
        if (n == 0) return;
        int barsLeft = x + 5, barsRight = x + PANEL_W - 5;
        int bottom = y + PANEL_H - 12, topLimit = y + 5;
        int maxH = bottom - topLimit;
        float bw = (barsRight - barsLeft) / (float) n;
        for (int i = 0; i < n; i++) {
            int h = Math.round(displaySpectrum[i] * maxH);
            if (h < 1) continue;
            int bx = barsLeft + Math.round(i * bw);
            int bx2 = Math.max(bx + 1, barsLeft + Math.round((i + 1) * bw) - 1);
            ctx.fillGradient(bx, bottom - h, bx2, bottom, mul(p.barTop, alpha), mul(p.barBot, alpha));
        }
    }

    // ---------- texturas ----------
    private void ensureTextures(MinecraftClient mc) {
        if (state.thumbnailDirty && state.thumbnail != null) {
            updateTexture(mc);
            state.accentColor = ColorUtil.extractAccent(state.thumbnail);
            state.thumbnailDirty = false;
        }
    }

    private void updateTexture(MinecraftClient mc) {
        try {
            BufferedImage bi = ImageIO.read(new ByteArrayInputStream(state.thumbnail));
            if (bi == null) return;
            int w = bi.getWidth(), h = bi.getHeight();

            // album (quadrado)
            NativeImage img = new NativeImage(w, h, false);
            // CD (mascara circular + furo)
            NativeImage cd = new NativeImage(w, h, false);
            float cxF = w / 2f, cyF = h / 2f, R = Math.min(cxF, cyF) - 0.5f, hole = R * 0.16f;
            for (int yy = 0; yy < h; yy++) {
                for (int xx = 0; xx < w; xx++) {
                    int argb = bi.getRGB(xx, yy);
                    int a = (argb >>> 24) & 0xFF, r = (argb >> 16) & 0xFF, g = (argb >> 8) & 0xFF, b = argb & 0xFF;
                    int abgr = (a << 24) | (b << 16) | (g << 8) | r;
                    img.setColor(xx, yy, abgr);

                    float dx = xx - cxF + 0.5f, dy = yy - cyF + 0.5f, d = (float) Math.sqrt(dx * dx + dy * dy);
                    int ca = (d > R || d < hole) ? 0 : a;
                    cd.setColor(xx, yy, (ca << 24) | (b << 16) | (g << 8) | r);
                }
            }

            NativeImageBackedTexture tex = new NativeImageBackedTexture(img);
            mc.getTextureManager().registerTexture(ALBUM_TEX_ID, tex);
            if (albumTex != null) albumTex.close();
            albumTex = tex;
            hasTexture = true;

            NativeImageBackedTexture ctex = new NativeImageBackedTexture(cd);
            mc.getTextureManager().registerTexture(CD_TEX_ID, ctex);
            if (cdTex != null) cdTex.close();
            cdTex = ctex;
            hasCd = true;
        } catch (Exception e) {
            NexusMediaMod.LOGGER.warn("[Nexus Media] Falha ao carregar a capa", e);
            hasTexture = false;
            hasCd = false;
        }
    }

    // ---------- util ----------
    private String trim(TextRenderer font, String s, int maxW) {
        if (s == null || s.isEmpty()) return "";
        if (font.getWidth(s) <= maxW) return s;
        return font.trimToWidth(s, maxW - font.getWidth("…")) + "…";
    }

    private static String fmt(double seconds) {
        int s = (int) Math.round(seconds);
        return (s / 60) + ":" + String.format("%02d", s % 60);
    }

    private static float ease(float t) { return 1f - (1f - t) * (1f - t); }

    // ---------- formas arredondadas ----------
    private static void fillRoundedV(DrawContext ctx, int x, int y, int w, int h, int r, int top, int bot, float alpha) {
        r = Math.max(0, Math.min(r, Math.min(w, h) / 2));
        for (int row = 0; row < h; row++) {
            int d = Math.min(row, h - 1 - row);
            int inset = 0;
            if (d < r) {
                float dy = r - d - 0.5f;
                inset = (int) Math.round(r - Math.sqrt(Math.max(0.0, (double) r * r - dy * dy)));
            }
            float t = h <= 1 ? 0f : row / (float) (h - 1);
            int x0 = x + inset, x1 = x + w - inset;
            if (x1 > x0) ctx.fill(x0, y + row, x1, y + row + 1, mul(lerpColor(top, bot, t), alpha));
        }
    }

    private static void drawRoundedEdges(DrawContext ctx, int x, int y, int w, int h, int r, int color, float alpha) {
        int c = mul(color, alpha);
        ctx.fill(x + r, y, x + w - r, y + 1, c);
        ctx.fill(x + r, y + h - 1, x + w - r, y + h, c);
        ctx.fill(x, y + r, x + 1, y + h - r, c);
        ctx.fill(x + w - 1, y + r, x + w, y + h - r, c);
    }

    private static int lerpColor(int a, int b, float t) {
        int aa = (a >>> 24) & 0xFF, ar = (a >> 16) & 0xFF, ag = (a >> 8) & 0xFF, ab = a & 0xFF;
        int ba = (b >>> 24) & 0xFF, br = (b >> 16) & 0xFF, bg = (b >> 8) & 0xFF, bb = b & 0xFF;
        int na = Math.round(aa + (ba - aa) * t), nr = Math.round(ar + (br - ar) * t);
        int ng = Math.round(ag + (bg - ag) * t), nb = Math.round(ab + (bb - ab) * t);
        return (na << 24) | (nr << 16) | (ng << 8) | nb;
    }

    private static int mul(int argb, float factor) {
        int a = Math.round(((argb >>> 24) & 0xFF) * MathHelper.clamp(factor, 0f, 1f));
        return (a << 24) | (argb & 0x00FFFFFF);
    }
}
