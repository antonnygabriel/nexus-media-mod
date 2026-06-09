package com.nexus.media.client;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;

/**
 * Paleta de cores de um tema. Usada tanto pelo card flutuante (MediaOverlay) quanto pelo painel.
 */
@Environment(EnvType.CLIENT)
public final class Theme {
    public int accent, bgTop, bgBot, title, artist, time, trail, knob, hi, border, barTop, barBot, albumPlaceholder;
    public boolean glass, neon;

    /** Ordem usada pelos seletores. */
    public static final String[] ORDER = {"dark", "light", "glass", "neon", "aurora", "hotbar", "auto"};

    public static String displayName(String t) {
        if (t == null) return "Escuro";
        return switch (t) {
            case "light" -> "Claro";
            case "glass" -> "Liquid Glass";
            case "neon" -> "Neon";
            case "aurora" -> "Aurora";
            case "hotbar" -> "Hotbar";
            case "auto" -> "Auto";
            default -> "Escuro";
        };
    }

    public static Theme of(String name, int rawAccent) {
        String t = name == null ? "dark" : name;
        if (t.equals("auto")) t = ColorUtil.luminance(rawAccent) > 0.62f ? "light" : "dark";
        if (t.equals("hotbar")) t = "dark"; // paleta base p/ painel/preview; HUD usa modo especial

        Theme p = new Theme();
        p.accent = rawAccent;
        switch (t) {
            case "light" -> {
                p.bgTop = ColorUtil.withAlpha(ColorUtil.blend(0xFFFFFF, rawAccent, 0.14f), 0xF4);
                p.bgBot = ColorUtil.withAlpha(ColorUtil.blend(0xFFFFFF, rawAccent, 0.30f), 0xF4);
                p.title = 0xFF1A1A1E; p.artist = 0xFF4A4A52; p.time = 0xFF70707A;
                p.trail = 0x33000000; p.knob = 0xFF1A1A1E; p.hi = 0x33FFFFFF;
                p.border = ColorUtil.withAlpha(rawAccent, 0x66);
                p.barTop = ColorUtil.withAlpha(rawAccent, 0x10); p.barBot = ColorUtil.withAlpha(rawAccent, 0x55);
                p.albumPlaceholder = 0xFFE2E2E6;
            }
            case "glass" -> { // Liquid Glass (Apple): vidro translucido, fino e luminoso
                p.bgTop = ColorUtil.withAlpha(0xFFFFFF, 0x33);
                p.bgBot = ColorUtil.withAlpha(0xCAD6F2, 0x26);
                p.title = 0xFFFFFFFF; p.artist = 0xFFEAEDF6; p.time = 0xFFD2D7E4;
                p.trail = 0x3CFFFFFF; p.knob = 0xFFFFFFFF; p.hi = 0x99FFFFFF;
                p.border = 0x73FFFFFF;
                p.barTop = ColorUtil.withAlpha(0xFFFFFF, 0x0E); p.barBot = ColorUtil.withAlpha(rawAccent, 0x4A);
                p.albumPlaceholder = 0x3CFFFFFF;
                p.glass = true;
            }
            case "neon" -> {
                p.accent = ColorUtil.neon(rawAccent);
                p.bgTop = ColorUtil.withAlpha(0x0A0A14, 0xF4);
                p.bgBot = ColorUtil.withAlpha(0x000005, 0xF4);
                p.title = 0xFFFFFFFF; p.artist = ColorUtil.withAlpha(ColorUtil.blend(0xFFFFFF, p.accent, 0.5f), 0xFF);
                p.time = ColorUtil.withAlpha(p.accent, 0xC0);
                p.trail = 0x33FFFFFF; p.knob = p.accent; p.hi = ColorUtil.withAlpha(p.accent, 0x22);
                p.border = p.accent;
                p.barTop = ColorUtil.withAlpha(p.accent, 0x1A); p.barBot = ColorUtil.withAlpha(p.accent, 0x99);
                p.albumPlaceholder = 0xFF101018;
                p.neon = true;
            }
            case "aurora" -> {
                p.bgTop = ColorUtil.withAlpha(ColorUtil.blend(0x3A1C71, rawAccent, 0.30f), 0xEE);
                p.bgBot = ColorUtil.withAlpha(0x0B2350, 0xEE);
                p.title = 0xFFFFFFFF; p.artist = 0xFFD8D8F2; p.time = 0xFFAEB0D8;
                p.trail = 0x55FFFFFF; p.knob = 0xFFFFFFFF; p.hi = 0x33FFFFFF;
                p.border = ColorUtil.withAlpha(0xFFFFFF, 0x40);
                p.barTop = ColorUtil.withAlpha(0xFF5FC9, 0x16); p.barBot = ColorUtil.withAlpha(rawAccent, 0x66);
                p.albumPlaceholder = 0xFF241B45;
            }
            default -> {
                p.bgTop = ColorUtil.withAlpha(ColorUtil.darken(rawAccent, 0.16f), 0xEE);
                p.bgBot = ColorUtil.withAlpha(0x05050A, 0xEE);
                p.title = 0xFFFFFFFF; p.artist = 0xFFB8B8C0; p.time = 0xFF8A8A92;
                p.trail = 0x55FFFFFF; p.knob = 0xFFFFFFFF; p.hi = 0x22FFFFFF;
                p.border = ColorUtil.withAlpha(rawAccent, 0x55);
                p.barTop = ColorUtil.withAlpha(rawAccent, 0x10); p.barBot = ColorUtil.withAlpha(rawAccent, 0x4A);
                p.albumPlaceholder = 0xFF24242A;
            }
        }
        return p;
    }

    /** Cor de destaque clareada (para hover de botoes). */
    public int accentHi() {
        return ColorUtil.blend(accent, 0xFFFFFF, 0.25f) | 0xFF000000;
    }
}
