package com.nexus.media.client;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;

public final class ColorUtil {
    private ColorUtil() { }

    private static final int FALLBACK = 0xFF5865F2;

    /**
     * Extrai uma cor de destaque "vibrante" da capa: amostra os pixels e escolhe
     * o de maior saturacao*brilho, evitando cores cinza/lavadas.
     */
    public static int extractAccent(byte[] bytes) {
        if (bytes == null) return FALLBACK;
        try {
            BufferedImage img = ImageIO.read(new ByteArrayInputStream(bytes));
            if (img == null) return FALLBACK;

            int w = img.getWidth();
            int h = img.getHeight();
            int step = Math.max(1, Math.min(w, h) / 32);

            double bestScore = -1;
            int bestColor = FALLBACK;
            float[] hsb = new float[3];

            for (int y = 0; y < h; y += step) {
                for (int x = 0; x < w; x += step) {
                    int rgb = img.getRGB(x, y);
                    int r = (rgb >> 16) & 0xFF;
                    int g = (rgb >> 8) & 0xFF;
                    int b = rgb & 0xFF;
                    Color.RGBtoHSB(r, g, b, hsb);
                    // favorece saturado e com brilho medio-alto (descarta preto e branco puro)
                    double score = hsb[1] * (0.5 + 0.5 * hsb[2]) * (hsb[2] > 0.15 ? 1.0 : 0.2);
                    if (score > bestScore) {
                        bestScore = score;
                        bestColor = 0xFF000000 | (r << 16) | (g << 8) | b;
                    }
                }
            }
            return bestColor;
        } catch (Exception e) {
            return FALLBACK;
        }
    }

    /** Versao mais escura de uma cor ARGB, para gradientes/fundos. */
    public static int darken(int argb, float factor) {
        int a = (argb >>> 24) & 0xFF;
        int r = (int) (((argb >> 16) & 0xFF) * factor);
        int g = (int) (((argb >> 8) & 0xFF) * factor);
        int b = (int) ((argb & 0xFF) * factor);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    /** Aplica um alfa (0-255) a uma cor ARGB, ignorando o alfa original. */
    public static int withAlpha(int argb, int alpha) {
        return (argb & 0x00FFFFFF) | ((alpha & 0xFF) << 24);
    }

    /** Mistura duas cores RGB. t=0 -> a, t=1 -> b. Mantem alfa de 'a'. */
    public static int blend(int a, int b, float t) {
        int aa = (a >>> 24) & 0xFF;
        int ar = (a >> 16) & 0xFF, ag = (a >> 8) & 0xFF, ab = a & 0xFF;
        int br = (b >> 16) & 0xFF, bg = (b >> 8) & 0xFF, bb = b & 0xFF;
        int r = Math.round(ar + (br - ar) * t);
        int g = Math.round(ag + (bg - ag) * t);
        int bl = Math.round(ab + (bb - ab) * t);
        return (aa << 24) | (r << 16) | (g << 8) | bl;
    }

    /** Luminancia percebida (0..1) de uma cor RGB. */
    public static float luminance(int argb) {
        int r = (argb >> 16) & 0xFF, g = (argb >> 8) & 0xFF, b = argb & 0xFF;
        return (0.2126f * r + 0.7152f * g + 0.0722f * b) / 255f;
    }

    /** Versao "neon": satura ao maximo e estoura o brilho, mantendo a matiz. */
    public static int neon(int argb) {
        int r = (argb >> 16) & 0xFF, g = (argb >> 8) & 0xFF, b = argb & 0xFF;
        float[] hsb = Color.RGBtoHSB(r, g, b, null);
        int rgb = Color.HSBtoRGB(hsb[0], Math.min(1f, hsb[1] * 1.25f + 0.25f), 1.0f);
        return 0xFF000000 | (rgb & 0x00FFFFFF);
    }
}
