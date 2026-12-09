package com.easyrollback.forge1710.client;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.Gui;

/**
 * Shared dark slate-glass visual theme and drawing primitives for Easy Rollback GUIs.
 */
@SideOnly(Side.CLIENT)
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

    public static void drawHeaderBar(int screenWidth, int height) {
        Gui.drawRect(0, 0, screenWidth, height, BG_HEADER);
        Gui.drawRect(0, height - 1, screenWidth, height, BORDER_SUBTLE);
    }

    public static void drawPanelBox(int x, int y, int w, int h) {
        Gui.drawRect(x, y, x + w, y + h, BG_CARD);
        drawBorder(x, y, w, h, BORDER_SUBTLE);
    }

    public static void drawCard(int x, int y, int w, int h, int accentColor) {
        Gui.drawRect(x, y, x + w, y + h, BG_CARD_DARK);
        drawBorder(x, y, w, h, BORDER_SUBTLE);
        Gui.drawRect(x + 1, y + 1, x + w - 1, y + 3, accentColor);
    }

    public static void drawBorder(int x, int y, int w, int h, int color) {
        Gui.drawRect(x, y, x + w, y + 1, color);
        Gui.drawRect(x, y + h - 1, x + w, y + h, color);
        Gui.drawRect(x, y, x + 1, y + h, color);
        Gui.drawRect(x + w - 1, y, x + w, y + h, color);
    }

    public static void drawPillButton(
            FontRenderer fr,
            int x,
            int y,
            int w,
            int h,
            String label,
            int mouseX,
            int mouseY,
            int normalBg,
            int hoverBg,
            int textColor) {
        boolean hovered = mouseX >= x && mouseX <= x + w && mouseY >= y && mouseY <= y + h;
        int bg = hovered ? hoverBg : normalBg;
        Gui.drawRect(x, y, x + w, y + h, bg);
        Gui.drawRect(x, y, x + w, y + 1, hovered ? 0x66FFFFFF : 0x33FFFFFF);
        Gui.drawRect(x, y + h - 1, x + w, y + h, 0x66000000);
        Gui.drawRect(x, y, x + 1, y + h, 0x22FFFFFF);
        Gui.drawRect(x + w - 1, y, x + w, y + h, 0x44000000);
        String clipped = fr.trimStringToWidth(label, Math.max(8, w - 4));
        fr.drawStringWithShadow(
                clipped,
                x + (w - fr.getStringWidth(clipped)) / 2,
                y + (h - 8) / 2,
                hovered ? 0xFFFFFFFF : textColor);
    }

    public static void drawScrollbar(
            int x,
            int y,
            int trackH,
            int totalItems,
            int visibleItems,
            int scrollOffset) {
        if (totalItems <= visibleItems || visibleItems <= 0 || trackH <= 12) {
            return;
        }
        Gui.drawRect(x, y, x + 4, y + trackH, 0x55000000);
        int thumbH = Math.max(16, (int) ((double) visibleItems / totalItems * trackH));
        int maxScroll = Math.max(1, totalItems - visibleItems);
        int maxThumbTop = trackH - thumbH;
        int thumbY = y + (int) ((double) scrollOffset / maxScroll * maxThumbTop);
        Gui.drawRect(x, thumbY, x + 4, thumbY + thumbH, 0xCC64748B);
    }
}
