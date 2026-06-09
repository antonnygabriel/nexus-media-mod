package com.nexus.media.client;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;
import net.minecraft.util.math.MathHelper;

/**
 * Janela unica de Ajustes visuais do player: tema, tamanho/posicao do card (preview arrastavel),
 * tamanho do painel e mostrar/ocultar. Abre pela tecla O ou pelo botao ⚙ do painel.
 */
@Environment(EnvType.CLIENT)
public class NexusSettingsScreen extends Screen {
    private final OverlayConfig config = NexusMediaClient.CONFIG;
    private final MediaState state = NexusMediaClient.STATE;
    private final MediaOverlay overlay = NexusMediaClient.OVERLAY;

    private Theme th;
    private final int[][] rThemes = new int[Theme.ORDER.length][];
    private int[] rCardMinus, rCardPlus, rPanelMinus, rPanelPlus, rShow;

    private boolean dragging;
    private int dragOffX, dragOffY;

    public NexusSettingsScreen() { super(Text.literal("Ajustes do Player")); }

    private int acc() { return th.accent; }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        renderBackground(ctx);
        th = Theme.of(config.theme, state.accentColor);

        ctx.drawCenteredTextWithShadow(textRenderer, Text.literal("⚙ Ajustes do Player"), width / 2, 12, acc());

        // ----- temas -----
        ctx.drawTextWithShadow(textRenderer, Text.literal("Tema"), width / 2 - 176, 32, th.title);
        int bw = 84, bh = 18, gap = 8, perRow = 4;
        int rowW = perRow * bw + (perRow - 1) * gap;
        int startX = (width - rowW) / 2;
        for (int i = 0; i < Theme.ORDER.length; i++) {
            int col = i % perRow, row = i / perRow;
            int bx = startX + col * (bw + gap), by = 42 + row * (bh + gap);
            rThemes[i] = new int[]{bx, by, bw, bh};
            boolean active = Theme.ORDER[i].equals(config.theme == null ? "dark" : config.theme);
            drawBtn(ctx, rThemes[i], Theme.displayName(Theme.ORDER[i]), mouseX, mouseY, active);
            if (active) ctx.drawBorder(bx - 1, by - 1, bw + 2, bh + 2, th.accentHi());
        }

        // ----- preview do card (arrastavel) -----
        boolean hotbar = "hotbar".equals(config.theme);
        if (hotbar) {
            ctx.drawCenteredTextWithShadow(textRenderer,
                    Text.literal("Tema Hotbar: equalizador na hotbar + capa girando (CD)."), width / 2, 100, th.title);
            ctx.drawCenteredTextWithShadow(textRenderer,
                    Text.literal("Sem card flutuante — aparece direto no jogo."), width / 2, 114, th.time);
        } else {
            ctx.drawCenteredTextWithShadow(textRenderer,
                    Text.literal("Arraste o card para mover • scroll = tamanho do card"), width / 2, 92, th.time);
            int cx = overlay.resolvedX(width), cy = overlay.resolvedY(height);
            overlay.drawCardAt(ctx, client, cx, cy, 1f, true, overlay.scale());
            ctx.drawBorder(cx - 1, cy - 1, overlay.scaledWidth() + 2, overlay.scaledHeight() + 2, th.accentHi());
        }

        // ----- controles inferiores -----
        int y1 = height - 56, y2 = height - 32;
        // tamanho do card
        ctx.drawTextWithShadow(textRenderer, Text.literal("Tamanho do card"), 20, y1 + 5, th.title);
        rCardMinus = new int[]{150, y1, 18, 16};
        rCardPlus = new int[]{222, y1, 18, 16};
        drawBtn(ctx, rCardMinus, "−", mouseX, mouseY, false);
        drawBtn(ctx, rCardPlus, "+", mouseX, mouseY, false);
        ctx.drawCenteredTextWithShadow(textRenderer, Text.literal(Math.round(overlay.scale() * 100) + "%"), 205, y1 + 5, acc());
        // mostrar/ocultar
        rShow = new int[]{260, y1, 130, 16};
        drawBtn(ctx, rShow, overlay.visible ? "Card: visivel" : "Card: oculto", mouseX, mouseY, overlay.visible);

        // tamanho do painel
        ctx.drawTextWithShadow(textRenderer, Text.literal("Tamanho do painel"), 20, y2 + 5, th.title);
        rPanelMinus = new int[]{150, y2, 18, 16};
        rPanelPlus = new int[]{222, y2, 18, 16};
        drawBtn(ctx, rPanelMinus, "−", mouseX, mouseY, false);
        drawBtn(ctx, rPanelPlus, "+", mouseX, mouseY, false);
        ctx.drawCenteredTextWithShadow(textRenderer, Text.literal(Math.round(panelScale() * 100) + "%"), 205, y2 + 5, acc());

        ctx.drawCenteredTextWithShadow(textRenderer, Text.literal("ESC para fechar/salvar"), width / 2, height - 12, th.time);
        super.render(ctx, mouseX, mouseY, delta);
    }

    private float panelScale() { return MathHelper.clamp(config.panelScale <= 0 ? 1f : config.panelScale, 0.6f, 2.0f); }

    private void drawBtn(DrawContext ctx, int[] r, String label, int mx, int my, boolean primary) {
        boolean hover = in(r, mx, my);
        int bg = primary ? (hover ? th.accentHi() : acc()) : (hover ? 0x40FFFFFF : 0x22FFFFFF);
        ctx.fill(r[0], r[1], r[0] + r[2], r[1] + r[3], bg);
        int tc = primary ? (ColorUtil.luminance(acc()) > 0.6f ? 0xFF0A0A0A : 0xFFFFFFFF) : th.title;
        ctx.drawCenteredTextWithShadow(textRenderer, Text.literal(label), r[0] + r[2] / 2, r[1] + (r[3] - 8) / 2, tc);
    }

    private boolean in(int[] r, double mx, double my) {
        return r != null && mx >= r[0] && mx <= r[0] + r[2] && my >= r[1] && my <= r[1] + r[3];
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button != 0) return false;

        for (int i = 0; i < rThemes.length; i++) {
            if (in(rThemes[i], mouseX, mouseY)) { config.theme = Theme.ORDER[i]; config.save(); return true; }
        }
        if (in(rCardMinus, mouseX, mouseY)) { setCardScale(overlay.scale() - 0.1f); return true; }
        if (in(rCardPlus, mouseX, mouseY)) { setCardScale(overlay.scale() + 0.1f); return true; }
        if (in(rPanelMinus, mouseX, mouseY)) { setPanelScale(panelScale() - 0.1f); return true; }
        if (in(rPanelPlus, mouseX, mouseY)) { setPanelScale(panelScale() + 0.1f); return true; }
        if (in(rShow, mouseX, mouseY)) { overlay.visible = !overlay.visible; return true; }

        // arrastar o card (nao no tema hotbar)
        if ("hotbar".equals(config.theme)) return super.mouseClicked(mouseX, mouseY, button);
        int cx = overlay.resolvedX(width), cy = overlay.resolvedY(height);
        if (mouseX >= cx && mouseX <= cx + overlay.scaledWidth() && mouseY >= cy && mouseY <= cy + overlay.scaledHeight()) {
            dragging = true;
            dragOffX = (int) (mouseX - cx);
            dragOffY = (int) (mouseY - cy);
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dx, double dy) {
        if (dragging) {
            config.x = MathHelper.clamp((int) (mouseX - dragOffX), 0, width - overlay.scaledWidth());
            config.y = MathHelper.clamp((int) (mouseY - dragOffY), 0, height - overlay.scaledHeight());
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (dragging) { dragging = false; config.save(); return true; }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double amount) {
        setCardScale(overlay.scale() + (float) amount * 0.1f);
        return true;
    }

    private void setCardScale(float s) {
        config.scale = MathHelper.clamp(s, MediaOverlay.MIN_SCALE, MediaOverlay.MAX_SCALE);
        config.save();
    }

    private void setPanelScale(float s) {
        config.panelScale = MathHelper.clamp(s, 0.6f, 2.0f);
        config.save();
    }

    @Override
    public boolean shouldPause() { return false; }
}
