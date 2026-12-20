package com.easyrollback.forge1710.client;

import com.easyrollback.core.model.BackupMetadata;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import net.minecraft.block.Block;
import net.minecraft.block.material.MapColor;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.world.World;
import net.minecraft.world.chunk.Chunk;
import org.lwjgl.input.Keyboard;

/**
 * Dialog allowing players to choose between Whole-World Backup (default, balanced)
 * and Partial-Chunk Backup with an interactive live top-down chunk map selector
 * (click any chunk, press WASD/Arrows, or use D-pad buttons to move selection).
 */
@SideOnly(Side.CLIENT)
public class GuiCreateBackupScreen extends GuiScreen {

    private static final int ID_TOGGLE_MODE = 1;
    private static final int ID_CYCLE_RADIUS = 2;
    private static final int ID_CONFIRM = 3;
    private static final int ID_CANCEL = 4;
    private static final int ID_MOVE_N = 5;
    private static final int ID_MOVE_S = 6;
    private static final int ID_MOVE_W = 7;
    private static final int ID_MOVE_E = 8;
    private static final int ID_RECENTER = 9;

    private static final int MAP_GRID = 11; // 11x11 chunks visible
    private static final int MAP_HALF = MAP_GRID / 2;
    private static final int CELL_PX = 12; // 12x12 px per chunk -> 132x132 px map
    private static final int SUB_SAMPLES = 4; // 4x4 terrain samples per chunk (3x3 px each)
    private static final int SAMPLE_PX = CELL_PX / SUB_SAMPLES;

    private static final int[] RADII = new int[] {0, 1, 2, 4}; // 1x1, 3x3, 5x5, 9x9

    private final GuiRollbackPanel parentPanel;

    private boolean partialMode = false;
    private int radiusIndex = 1; // Default 3x3 (r=1)

    private int playerChunkX = 0;
    private int playerChunkZ = 0;
    private int selCenterX = 0;
    private int selCenterZ = 0;
    private boolean coordsInitialized = false;

    // Cached terrain ARGB colors for the current 11x11 view centered on (cachedViewX, cachedViewZ)
    private int cachedViewX = Integer.MIN_VALUE;
    private int cachedViewZ = Integer.MIN_VALUE;
    private final int[] terrainCache = new int[MAP_GRID * MAP_GRID * SUB_SAMPLES * SUB_SAMPLES];

    // Layout geometry
    private int cardX, cardY, cardW, cardH;
    private int mapX, mapY, mapSize;

    private GuiButton btnToggleMode;
    private GuiButton btnCycleRadius;
    private GuiButton btnMoveN, btnMoveS, btnMoveW, btnMoveE, btnRecenter;
    private GuiButton btnConfirm, btnCancel;

    public GuiCreateBackupScreen(GuiRollbackPanel parentPanel) {
        this.parentPanel = parentPanel;
    }

    @Override
    @SuppressWarnings("unchecked")
    public void initGui() {
        buttonList.clear();
        if (mc != null && mc.thePlayer != null) {
            playerChunkX = mc.thePlayer.chunkCoordX;
            playerChunkZ = mc.thePlayer.chunkCoordZ;
            if (!coordsInitialized) {
                selCenterX = playerChunkX;
                selCenterZ = playerChunkZ;
                coordsInitialized = true;
            }
        }

        computeLayout();

        if (!partialMode) {
            int cx = width / 2;
            int cy = height / 2;
            btnToggleMode = new GuiButton(ID_TOGGLE_MODE, cx - 115, cy - 22, 230, 20, "");
            btnConfirm = new GuiButton(ID_CONFIRM, cx - 115, cy + 30, 110, 20,
                    ClientI18n.format("easyrollback.gui.create.confirm"));
            btnCancel = new GuiButton(ID_CANCEL, cx + 5, cy + 30, 110, 20,
                    ClientI18n.format("easyrollback.gui.btn.cancel"));
            buttonList.add(btnToggleMode);
            buttonList.add(btnConfirm);
            buttonList.add(btnCancel);
            btnCycleRadius = null;
            btnMoveN = btnMoveS = btnMoveW = btnMoveE = btnRecenter = null;
        } else {
            int rightX = mapX + mapSize + 14;
            int rightW = (cardX + cardW - 12) - rightX;

            btnToggleMode = new GuiButton(ID_TOGGLE_MODE, rightX, mapY, rightW, 20, "");
            btnCycleRadius = new GuiButton(ID_CYCLE_RADIUS, rightX, mapY + 24, rightW, 20, "");

            int dpadTop = mapY + 52;
            int btnSz = 22;
            int centerBtnW = Math.min(64, Math.max(40, rightW - btnSz * 2 - 8));
            int dpadCenterX = rightX + rightW / 2;
            btnMoveN = new GuiButton(ID_MOVE_N, dpadCenterX - btnSz / 2, dpadTop, btnSz, 18, "\u2191");
            btnMoveW = new GuiButton(ID_MOVE_W, dpadCenterX - centerBtnW / 2 - btnSz - 3, dpadTop + 20, btnSz, 18, "\u2190");
            btnRecenter = new GuiButton(ID_RECENTER, dpadCenterX - centerBtnW / 2, dpadTop + 20, centerBtnW, 18,
                    ClientI18n.format("easyrollback.gui.create.recenter"));
            btnMoveE = new GuiButton(ID_MOVE_E, dpadCenterX + centerBtnW / 2 + 3, dpadTop + 20, btnSz, 18, "\u2192");
            btnMoveS = new GuiButton(ID_MOVE_S, dpadCenterX - btnSz / 2, dpadTop + 40, btnSz, 18, "\u2193");

            int bottomY = cardY + cardH - 28;
            int halfW = (cardW - 32) / 2;
            btnConfirm = new GuiButton(ID_CONFIRM, cardX + 12, bottomY, halfW, 20,
                    ClientI18n.format("easyrollback.gui.create.confirm"));
            btnCancel = new GuiButton(ID_CANCEL, cardX + 20 + halfW, bottomY, halfW, 20,
                    ClientI18n.format("easyrollback.gui.btn.cancel"));

            buttonList.add(btnToggleMode);
            buttonList.add(btnCycleRadius);
            buttonList.add(btnMoveN);
            buttonList.add(btnMoveW);
            buttonList.add(btnRecenter);
            buttonList.add(btnMoveE);
            buttonList.add(btnMoveS);
            buttonList.add(btnConfirm);
            buttonList.add(btnCancel);

            invalidateTerrainCache();
        }

        refreshButtons();
    }

    private void computeLayout() {
        mapSize = MAP_GRID * CELL_PX;
        if (!partialMode) {
            cardW = Math.min(350, width - 20);
            cardH = 148;
            cardX = (width - cardW) / 2;
            cardY = (height - cardH) / 2;
        } else {
            cardW = Math.min(400, width - 16);
            cardH = Math.min(234, height - 14);
            cardX = (width - cardW) / 2;
            cardY = (height - cardH) / 2;
            mapX = cardX + 14;
            mapY = cardY + 34;
        }
    }

    private void refreshButtons() {
        if (btnToggleMode != null) {
            btnToggleMode.displayString = ClientI18n.format(
                    partialMode ? "easyrollback.gui.create.mode_partial" : "easyrollback.gui.create.mode_whole");
        }
        if (btnCycleRadius != null) {
            int r = getRadius();
            int size = r * 2 + 1;
            btnCycleRadius.displayString = ClientI18n.format(
                    "easyrollback.gui.create.radius",
                    Integer.valueOf(size), Integer.valueOf(size), Integer.valueOf(r));
        }
    }

    private int getRadius() {
        return RADII[radiusIndex % RADII.length];
    }

    private void shiftSelection(int dx, int dz) {
        selCenterX += dx;
        selCenterZ += dz;
        invalidateTerrainCache();
    }

    private void recenterSelection() {
        if (mc != null && mc.thePlayer != null) {
            playerChunkX = mc.thePlayer.chunkCoordX;
            playerChunkZ = mc.thePlayer.chunkCoordZ;
        }
        selCenterX = playerChunkX;
        selCenterZ = playerChunkZ;
        invalidateTerrainCache();
    }

    private void invalidateTerrainCache() {
        cachedViewX = Integer.MIN_VALUE;
        cachedViewZ = Integer.MIN_VALUE;
    }

    private void ensureTerrainCache() {
        if (cachedViewX == selCenterX && cachedViewZ == selCenterZ) {
            return;
        }
        cachedViewX = selCenterX;
        cachedViewZ = selCenterZ;

        World world = mc != null ? mc.theWorld : null;
        int idx = 0;
        for (int gz = 0; gz < MAP_GRID; gz++) {
            int cz = selCenterZ - MAP_HALF + gz;
            for (int gx = 0; gx < MAP_GRID; gx++) {
                int cx = selCenterX - MAP_HALF + gx;
                Chunk chunk = null;
                boolean loaded = false;
                if (world != null && world.getChunkProvider() != null
                        && world.getChunkProvider().chunkExists(cx, cz)) {
                    chunk = world.getChunkFromChunkCoords(cx, cz);
                    loaded = chunk != null && !chunk.isEmpty();
                }
                for (int sy = 0; sy < SUB_SAMPLES; sy++) {
                    int lz = sy * 4 + 2;
                    for (int sx = 0; sx < SUB_SAMPLES; sx++) {
                        int lx = sx * 4 + 2;
                        int argb = 0xFF141B26;
                        if (loaded) {
                            argb = sampleChunkColor(chunk, lx, lz);
                        } else if (((gx + gz) & 1) == 0) {
                            argb = 0xFF18202D;
                        }
                        terrainCache[idx++] = argb;
                    }
                }
            }
        }
    }

    private static int sampleChunkColor(Chunk chunk, int lx, int lz) {
        int topY = Math.min(255, Math.max(0, chunk.getHeightValue(lx, lz)));
        for (int y = topY; y >= 0; y--) {
            Block b = chunk.getBlock(lx, y, lz);
            if (b != null) {
                int meta = chunk.getBlockMetadata(lx, y, lz);
                MapColor mc = b.getMapColor(meta);
                if (mc != null && mc.colorValue != 0) {
                    int rgb = mc.colorValue;
                    // Subtle elevation shading for depth readability
                    float shade = 0.78F + 0.28F * Math.min(1.0F, Math.max(0.0F, (y - 40) / 80.0F));
                    int r = Math.min(255, (int) (((rgb >> 16) & 0xFF) * shade));
                    int g = Math.min(255, (int) (((rgb >> 8) & 0xFF) * shade));
                    int bl = Math.min(255, (int) ((rgb & 0xFF) * shade));
                    return 0xFF000000 | (r << 16) | (g << 8) | bl;
                }
            }
        }
        return 0xFF1E293B;
    }

    @Override
    protected void actionPerformed(GuiButton button) {
        if (button == null) {
            return;
        }
        if (button.id == ID_TOGGLE_MODE) {
            partialMode = !partialMode;
            initGui();
        } else if (button.id == ID_CYCLE_RADIUS) {
            radiusIndex = (radiusIndex + 1) % RADII.length;
            refreshButtons();
        } else if (button.id == ID_MOVE_N) {
            shiftSelection(0, -1);
        } else if (button.id == ID_MOVE_S) {
            shiftSelection(0, 1);
        } else if (button.id == ID_MOVE_W) {
            shiftSelection(-1, 0);
        } else if (button.id == ID_MOVE_E) {
            shiftSelection(1, 0);
        } else if (button.id == ID_RECENTER) {
            recenterSelection();
        } else if (button.id == ID_CONFIRM) {
            if (partialMode && mc != null && mc.thePlayer != null && mc.theWorld != null) {
                int dimId = mc.theWorld.provider.dimensionId;
                int r = getRadius();
                parentPanel.dispatchManualBackup(
                        true, dimId,
                        selCenterX - r, selCenterX + r,
                        selCenterZ - r, selCenterZ + r);
            } else {
                parentPanel.dispatchManualBackup(false, BackupMetadata.WHOLE_WORLD_DIM_ID, 0, 0, 0, 0);
            }
            mc.displayGuiScreen(parentPanel);
        } else if (button.id == ID_CANCEL) {
            mc.displayGuiScreen(parentPanel);
        }
    }

    @Override
    protected void mouseClicked(int mouseX, int mouseY, int mouseButton) {
        super.mouseClicked(mouseX, mouseY, mouseButton);
        if (partialMode && mouseButton == 0
                && mouseX >= mapX && mouseX < mapX + mapSize
                && mouseY >= mapY && mouseY < mapY + mapSize) {
            int gx = (mouseX - mapX) / CELL_PX;
            int gz = (mouseY - mapY) / CELL_PX;
            selCenterX = selCenterX - MAP_HALF + gx;
            selCenterZ = selCenterZ - MAP_HALF + gz;
            invalidateTerrainCache();
        }
    }

    @Override
    protected void keyTyped(char typedChar, int keyCode) {
        if (keyCode == Keyboard.KEY_ESCAPE) {
            mc.displayGuiScreen(parentPanel);
            return;
        }
        if (partialMode) {
            if (keyCode == Keyboard.KEY_W || keyCode == Keyboard.KEY_UP) {
                shiftSelection(0, -1);
                return;
            }
            if (keyCode == Keyboard.KEY_S || keyCode == Keyboard.KEY_DOWN) {
                shiftSelection(0, 1);
                return;
            }
            if (keyCode == Keyboard.KEY_A || keyCode == Keyboard.KEY_LEFT) {
                shiftSelection(-1, 0);
                return;
            }
            if (keyCode == Keyboard.KEY_D || keyCode == Keyboard.KEY_RIGHT) {
                shiftSelection(1, 0);
                return;
            }
            if (keyCode == Keyboard.KEY_R || keyCode == Keyboard.KEY_SPACE) {
                recenterSelection();
                return;
            }
        }
        super.keyTyped(typedChar, keyCode);
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        drawDefaultBackground();

        GuiTheme.drawCard(cardX, cardY, cardW, cardH,
                partialMode ? GuiTheme.ACCENT_GOLD : GuiTheme.ACCENT_BLUE);

        drawCenteredString(
                fontRendererObj,
                ClientI18n.format("easyrollback.gui.create.title"),
                width / 2,
                cardY + 10,
                0xFFFFFFFF);

        if (!partialMode) {
            drawCenteredString(
                    fontRendererObj,
                    ClientI18n.format("easyrollback.gui.create.desc_whole"),
                    width / 2,
                    cardY + 26,
                    0xFF94A3B8);
        } else {
            drawChunkMap(mouseX, mouseY);
            drawPartialInfoPanel();
        }

        super.drawScreen(mouseX, mouseY, partialTicks);
    }

    private void drawChunkMap(int mouseX, int mouseY) {
        ensureTerrainCache();

        GuiTheme.drawBorder(mapX - 2, mapY - 2, mapSize + 4, mapSize + 4, GuiTheme.BORDER_THUMB);

        int r = getRadius();
        int hoverGx = -1;
        int hoverGz = -1;
        if (mouseX >= mapX && mouseX < mapX + mapSize && mouseY >= mapY && mouseY < mapY + mapSize) {
            hoverGx = (mouseX - mapX) / CELL_PX;
            hoverGz = (mouseY - mapY) / CELL_PX;
        }

        int idx = 0;
        for (int gz = 0; gz < MAP_GRID; gz++) {
            int cz = selCenterZ - MAP_HALF + gz;
            int cellY = mapY + gz * CELL_PX;
            for (int gx = 0; gx < MAP_GRID; gx++) {
                int cx = selCenterX - MAP_HALF + gx;
                int cellX = mapX + gx * CELL_PX;

                for (int sy = 0; sy < SUB_SAMPLES; sy++) {
                    int py = cellY + sy * SAMPLE_PX;
                    for (int sx = 0; sx < SUB_SAMPLES; sx++) {
                        int px = cellX + sx * SAMPLE_PX;
                        drawRect(px, py, px + SAMPLE_PX, py + SAMPLE_PX, terrainCache[idx++]);
                    }
                }

                // Subtle chunk gridlines
                drawRect(cellX, cellY, cellX + CELL_PX, cellY + 1, 0x33000000);
                drawRect(cellX, cellY, cellX + 1, cellY + CELL_PX, 0x33000000);

                boolean inSelection = Math.abs(cx - selCenterX) <= r && Math.abs(cz - selCenterZ) <= r;
                if (inSelection) {
                    drawRect(cellX, cellY, cellX + CELL_PX, cellY + CELL_PX, 0x5522C55E);
                }
                if (gx == hoverGx && gz == hoverGz) {
                    drawRect(cellX, cellY, cellX + CELL_PX, cellY + CELL_PX, 0x44FFFFFF);
                }
                if (cx == playerChunkX && cz == playerChunkZ) {
                    int midX = cellX + CELL_PX / 2;
                    int midY = cellY + CELL_PX / 2;
                    drawRect(midX - 3, midY - 3, midX + 3, midY + 3, 0xFF0F172A);
                    drawRect(midX - 2, midY - 2, midX + 2, midY + 2, 0xFF38BDF8);
                }
            }
        }

        // Golden highlight frame around the exact selected chunk area
        int selStartG = Math.max(0, MAP_HALF - r);
        int selEndG = Math.min(MAP_GRID - 1, MAP_HALF + r);
        int selBoxX = mapX + selStartG * CELL_PX;
        int selBoxY = mapY + selStartG * CELL_PX;
        int selBoxW = (selEndG - selStartG + 1) * CELL_PX;
        GuiTheme.drawBorder(selBoxX, selBoxY, selBoxW, selBoxW, 0xFFFACC15);

        // Compass N badge at top center of map
        drawCenteredString(fontRendererObj, "N", mapX + mapSize / 2, mapY + 2, 0xFFFDE047);

        // Map hint / hovered chunk readout directly below map
        String mapFooter;
        if (hoverGx >= 0) {
            int hcx = selCenterX - MAP_HALF + hoverGx;
            int hcz = selCenterZ - MAP_HALF + hoverGz;
            mapFooter = ClientI18n.format("easyrollback.gui.create.map_hover",
                    Integer.valueOf(hcx), Integer.valueOf(hcz));
        } else {
            mapFooter = ClientI18n.format("easyrollback.gui.create.map_hint");
        }
        drawString(
                fontRendererObj,
                fontRendererObj.trimStringToWidth(mapFooter, mapSize + 6),
                mapX,
                mapY + mapSize + 5,
                0xFF94A3B8);
    }

    private void drawPartialInfoPanel() {
        int rightX = mapX + mapSize + 14;
        int rightW = (cardX + cardW - 12) - rightX;
        int r = getRadius();
        int size = r * 2 + 1;
        int totalChunks = size * size;
        int infoY = mapY + 114;

        String centerStr = ClientI18n.format("easyrollback.gui.create.center_chunk",
                Integer.valueOf(selCenterX), Integer.valueOf(selCenterZ), Integer.valueOf(totalChunks));
        drawString(fontRendererObj, fontRendererObj.trimStringToWidth(centerStr, rightW),
                rightX, infoY, 0xFFE2E8F0);

        String blockRange = ClientI18n.format("easyrollback.gui.create.block_range",
                Integer.valueOf((selCenterX - r) << 4),
                Integer.valueOf(((selCenterX + r) << 4) + 15),
                Integer.valueOf((selCenterZ - r) << 4),
                Integer.valueOf(((selCenterZ + r) << 4) + 15));
        drawString(fontRendererObj, fontRendererObj.trimStringToWidth(blockRange, rightW),
                rightX, infoY + 12, 0xFF94A3B8);

        String warn = fontRendererObj.trimStringToWidth(
                ClientI18n.format("easyrollback.gui.create.balance_warn"), cardW - 24);
        drawCenteredString(fontRendererObj, warn, width / 2, cardY + cardH - 42, 0xFFFCA5A5);
    }

    @Override
    public boolean doesGuiPauseGame() {
        return false;
    }
}
