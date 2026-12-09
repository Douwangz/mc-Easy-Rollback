package com.easyrollback.forge1165.client;

import com.mojang.blaze3d.matrix.MatrixStack;
import net.minecraft.client.gui.AbstractGui;
import net.minecraft.client.gui.FontRenderer;

public final class GuiTheme {

    public static final int BG_HEADER = 0xAA10141D;
    public static final int BG_CARD = 0xB8141923;
    public static final int BG_CARD_DARK = 0xCC0D1118;
    public static final int BORDER_SUBTLE = 0xFF2D3748;
    public static final int BORDER_THUMB = 0xFF3E4C63;
    public static final int DIVIDER = 0x553A4659;

    public static final int ACCENT_BLUE = 0xFF4C8BF5;
    public static final int ACCENT_GREEN = 0xFF3FA66B;
    public static final int ACCENT_GOLD = 0xFFE5A93C;
    public static final int ACCENT_RED = 0xFFD9534F;

    public static final int ROW_HOVER = 0x40334155;
    public static final int ROW_SELECTED = 0x70254B7C;
    public static final int ROW_BATCH_CHECKED = 0x706B2228;

    private GuiTheme() {
    }

    public static void drawHeaderBar(MatrixStack ms, int screenWidth, int height) {
        AbstractGui.fill(ms, 0, 0, screenWidth, height, BG_HEADER);
        AbstractGui.fill(ms, 0, height - 1, screenWidth, height, BORDER_SUBTLE);
    }

    public static void drawPanelBox(MatrixStack ms, int x, int y, int w, int h) {
        AbstractGui.fill(ms, x, y, x + w, y + h, BG_CARD);
        drawBorder(ms, x, y, w, h, BORDER_SUBTLE);
    }

    public static void drawCard(MatrixStack ms, int x, int y, int w, int h, int accentColor) {
        AbstractGui.fill(ms, x, y, x + w, y + h, BG_CARD_DARK);
        drawBorder(ms, x, y, w, h, BORDER_SUBTLE);
        AbstractGui.fill(ms, x + 1, y + 1, x + w - 1, y + 3, accentColor);
    }

    public static void drawBorder(MatrixStack ms, int x, int y, int w, int h, int color) {
        AbstractGui.fill(ms, x, y, x + w, y + 1, color);
        AbstractGui.fill(ms, x, y + h - 1, x + w, y + h, color);
        AbstractGui.fill(ms, x, y, x + 1, y + h, color);
        AbstractGui.fill(ms, x + w - 1, y, x + w, y + h, color);
    }

    public static void drawPillButton(
            MatrixStack ms, FontRenderer fr, int x, int y, int w, int h,
            String label, int mouseX, int mouseY,
            int normalBg, int hoverBg, int textColor) {
        boolean hovered = mouseX >= x && mouseX <= x + w && mouseY >= y && mouseY <= y + h;
        int bg = hovered ? hoverBg : normalBg;
        AbstractGui.fill(ms, x, y, x + w, y + h, bg);
        AbstractGui.fill(ms, x, y, x + w, y + 1, hovered ? 0x66FFFFFF : 0x33FFFFFF);
        AbstractGui.fill(ms, x, y + h - 1, x + w, y + h, 0x66000000);
        AbstractGui.fill(ms, x, y, x + 1, y + h, 0x22FFFFFF);
        AbstractGui.fill(ms, x + w - 1, y, x + w, y + h, 0x44000000);
        String clipped = fr.plainSubstrByWidth(label, Math.max(8, w - 4));
        fr.drawShadow(
                ms, clipped,
                x + (w - fr.width(clipped)) / 2.0F,
                y + (h - 8) / 2.0F,
                hovered ? 0xFFFFFFFF : textColor);
    }

    public static void drawScrollbar(
            MatrixStack ms, int x, int y, int trackH, int totalItems, int visibleItems, int scrollOffset) {
        if (totalItems <= visibleItems || visibleItems <= 0 || trackH <= 12) {
            return;
        }
        AbstractGui.fill(ms, x, y, x + 4, y + trackH, 0x55000000);
        int thumbH = Math.max(16, (int) ((double) visibleItems / totalItems * trackH));
        int maxScroll = Math.max(1, totalItems - visibleItems);
        int maxThumbTop = trackH - thumbH;
        int thumbY = y + (int) ((double) scrollOffset / maxScroll * maxThumbTop);
        AbstractGui.fill(ms, x, thumbY, x + 4, thumbY + thumbH, 0xCC64748B);
    }
}
