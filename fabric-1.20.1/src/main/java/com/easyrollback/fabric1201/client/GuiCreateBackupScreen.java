package com.easyrollback.fabric1201.client;

import com.easyrollback.core.model.BackupMetadata;
import com.easyrollback.fabric1201.backup.DimensionIdMapper;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.MapColor;
import org.lwjgl.glfw.GLFW;

public class GuiCreateBackupScreen extends Screen {

    private static final int MAP_GRID = 11;
    private static final int MAP_HALF = MAP_GRID / 2;
    private static final int CELL_PX = 12;
    private static final int SUB_SAMPLES = 4;
    private static final int SAMPLE_PX = CELL_PX / SUB_SAMPLES;

    private static final int[] RADII = new int[] {0, 1, 2, 4};

    private final GuiRollbackPanel parentPanel;
    private boolean partialMode = false;
    private int radiusIndex = 1;

    private int playerChunkX = 0;
    private int playerChunkZ = 0;
    private int selCenterX = 0;
    private int selCenterZ = 0;
    private boolean coordsInitialized = false;

    private int cachedViewX = Integer.MIN_VALUE;
    private int cachedViewZ = Integer.MIN_VALUE;
    private final int[] terrainCache = new int[MAP_GRID * MAP_GRID * SUB_SAMPLES * SUB_SAMPLES];

    private int cardX, cardY, cardW, cardH;
    private int mapX, mapY, mapSize;

    private Button btnToggleMode;
    private Button btnCycleRadius;

    public GuiCreateBackupScreen(GuiRollbackPanel parentPanel) {
        super(Component.translatable("easyrollback.gui.create.title"));
        this.parentPanel = parentPanel;
    }

    @Override
    protected void init() {
        super.init();
        clearWidgets();

        if (minecraft != null && minecraft.player != null) {
            playerChunkX = minecraft.player.chunkPosition().x;
            playerChunkZ = minecraft.player.chunkPosition().z;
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
            btnToggleMode = addRenderableWidget(Button.builder(Component.empty(), b -> {
                partialMode = true;
                init();
            }).bounds(cx - 115, cy - 22, 230, 20).build());
            addRenderableWidget(Button.builder(
                    Component.literal(ClientI18n.format("easyrollback.gui.create.confirm")),
                    b -> confirmBackup()).bounds(cx - 115, cy + 30, 110, 20).build());
            addRenderableWidget(Button.builder(
                    Component.literal(ClientI18n.format("easyrollback.gui.btn.cancel")),
                    b -> minecraft.setScreen(parentPanel)).bounds(cx + 5, cy + 30, 110, 20).build());
            btnCycleRadius = null;
        } else {
            int rightX = mapX + mapSize + 14;
            int rightW = (cardX + cardW - 12) - rightX;

            btnToggleMode = addRenderableWidget(Button.builder(Component.empty(), b -> {
                partialMode = false;
                init();
            }).bounds(rightX, mapY, rightW, 20).build());

            btnCycleRadius = addRenderableWidget(Button.builder(Component.empty(), b -> {
                radiusIndex = (radiusIndex + 1) % RADII.length;
                refreshButtons();
            }).bounds(rightX, mapY + 24, rightW, 20).build());

            int dpadTop = mapY + 52;
            int btnSz = 22;
            int centerBtnW = Math.min(64, Math.max(40, rightW - btnSz * 2 - 8));
            int dpadCenterX = rightX + rightW / 2;
            addRenderableWidget(Button.builder(Component.literal("\u2191"), b -> shiftSelection(0, -1))
                    .bounds(dpadCenterX - btnSz / 2, dpadTop, btnSz, 18).build());
            addRenderableWidget(Button.builder(Component.literal("\u2190"), b -> shiftSelection(-1, 0))
                    .bounds(dpadCenterX - centerBtnW / 2 - btnSz - 3, dpadTop + 20, btnSz, 18).build());
            addRenderableWidget(Button.builder(
                    Component.literal(ClientI18n.format("easyrollback.gui.create.recenter")),
                    b -> recenterSelection())
                    .bounds(dpadCenterX - centerBtnW / 2, dpadTop + 20, centerBtnW, 18).build());
            addRenderableWidget(Button.builder(Component.literal("\u2192"), b -> shiftSelection(1, 0))
                    .bounds(dpadCenterX + centerBtnW / 2 + 3, dpadTop + 20, btnSz, 18).build());
            addRenderableWidget(Button.builder(Component.literal("\u2193"), b -> shiftSelection(0, 1))
                    .bounds(dpadCenterX - btnSz / 2, dpadTop + 40, btnSz, 18).build());

            int bottomY = cardY + cardH - 28;
            int halfW = (cardW - 32) / 2;
            addRenderableWidget(Button.builder(
                    Component.literal(ClientI18n.format("easyrollback.gui.create.confirm")),
                    b -> confirmBackup()).bounds(cardX + 12, bottomY, halfW, 20).build());
            addRenderableWidget(Button.builder(
                    Component.literal(ClientI18n.format("easyrollback.gui.btn.cancel")),
                    b -> minecraft.setScreen(parentPanel)).bounds(cardX + 20 + halfW, bottomY, halfW, 20).build());

            invalidateTerrainCache();
        }

        refreshButtons();
    }

    private void confirmBackup() {
        if (partialMode && minecraft != null && minecraft.player != null && minecraft.level != null) {
            int dimId = DimensionIdMapper.toInt(minecraft.level.dimension());
            int r = getRadius();
            parentPanel.dispatchManualBackup(
                    true, dimId,
                    selCenterX - r, selCenterX + r,
                    selCenterZ - r, selCenterZ + r);
        } else {
            parentPanel.dispatchManualBackup(false, BackupMetadata.WHOLE_WORLD_DIM_ID, 0, 0, 0, 0);
        }
        minecraft.setScreen(parentPanel);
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
            btnToggleMode.setMessage(Component.literal(ClientI18n.format(
                    partialMode ? "easyrollback.gui.create.mode_partial" : "easyrollback.gui.create.mode_whole")));
        }
        if (btnCycleRadius != null) {
            int r = getRadius();
            int size = r * 2 + 1;
            btnCycleRadius.setMessage(Component.literal(ClientI18n.format(
                    "easyrollback.gui.create.radius",
                    Integer.valueOf(size), Integer.valueOf(size), Integer.valueOf(r))));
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
        if (minecraft != null && minecraft.player != null) {
            playerChunkX = minecraft.player.chunkPosition().x;
            playerChunkZ = minecraft.player.chunkPosition().z;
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

        ClientLevel level = minecraft != null ? minecraft.level : null;
        BlockPos.MutableBlockPos mpos = new BlockPos.MutableBlockPos();
        int idx = 0;
        for (int gz = 0; gz < MAP_GRID; gz++) {
            int cz = selCenterZ - MAP_HALF + gz;
            for (int gx = 0; gx < MAP_GRID; gx++) {
                int cx = selCenterX - MAP_HALF + gx;
                LevelChunk chunk = level != null ? level.getChunkSource().getChunkNow(cx, cz) : null;
                boolean loaded = chunk != null && !chunk.isEmpty();
                for (int sy = 0; sy < SUB_SAMPLES; sy++) {
                    int lz = sy * 4 + 2;
                    for (int sx = 0; sx < SUB_SAMPLES; sx++) {
                        int lx = sx * 4 + 2;
                        int argb = 0xFF141B26;
                        if (loaded) {
                            argb = sampleChunkColor(level, chunk, (cx << 4) + lx, (cz << 4) + lz, lx, lz, mpos);
                        } else if (((gx + gz) & 1) == 0) {
                            argb = 0xFF18202D;
                        }
                        terrainCache[idx++] = argb;
                    }
                }
            }
        }
    }

    private static int sampleChunkColor(
            ClientLevel level, LevelChunk chunk, int wx, int wz, int lx, int lz, BlockPos.MutableBlockPos mpos) {
        int minY = level.getMinBuildHeight();
        int maxY = level.getMaxBuildHeight() - 1;
        int topY = Math.min(maxY, Math.max(minY, chunk.getHeight(Heightmap.Types.WORLD_SURFACE, lx, lz)));
        for (int y = topY; y >= minY; y--) {
            mpos.set(wx, y, wz);
            BlockState state = chunk.getBlockState(mpos);
            MapColor mc = state.getMapColor(level, mpos);
            if (mc != null && mc.col != 0) {
                int rgb = mc.col;
                float shade = 0.78F + 0.28F * Math.min(1.0F, Math.max(0.0F, (y - 40) / 80.0F));
                int r = Math.min(255, (int) (((rgb >> 16) & 0xFF) * shade));
                int g = Math.min(255, (int) (((rgb >> 8) & 0xFF) * shade));
                int bl = Math.min(255, (int) ((rgb & 0xFF) * shade));
                return 0xFF000000 | (r << 16) | (g << 8) | bl;
            }
        }
        return 0xFF1E293B;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (partialMode && button == 0
                && mouseX >= mapX && mouseX < mapX + mapSize
                && mouseY >= mapY && mouseY < mapY + mapSize) {
            int gx = ((int) mouseX - mapX) / CELL_PX;
            int gz = ((int) mouseY - mapY) / CELL_PX;
            selCenterX = selCenterX - MAP_HALF + gx;
            selCenterZ = selCenterZ - MAP_HALF + gz;
            invalidateTerrainCache();
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            minecraft.setScreen(parentPanel);
            return true;
        }
        if (partialMode) {
            if (keyCode == GLFW.GLFW_KEY_W || keyCode == GLFW.GLFW_KEY_UP) {
                shiftSelection(0, -1);
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_S || keyCode == GLFW.GLFW_KEY_DOWN) {
                shiftSelection(0, 1);
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_A || keyCode == GLFW.GLFW_KEY_LEFT) {
                shiftSelection(-1, 0);
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_D || keyCode == GLFW.GLFW_KEY_RIGHT) {
                shiftSelection(1, 0);
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_R || keyCode == GLFW.GLFW_KEY_SPACE) {
                recenterSelection();
                return true;
            }
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTicks) {
        renderBackground(g);
        GuiTheme.drawCard(g, cardX, cardY, cardW, cardH,
                partialMode ? GuiTheme.ACCENT_GOLD : GuiTheme.ACCENT_BLUE);

        g.drawCenteredString(font, ClientI18n.format("easyrollback.gui.create.title"),
                width / 2, cardY + 10, 0xFFFFFFFF);

        if (!partialMode) {
            g.drawCenteredString(font, ClientI18n.format("easyrollback.gui.create.desc_whole"),
                    width / 2, cardY + 26, 0xFF94A3B8);
        } else {
            drawChunkMap(g, mouseX, mouseY);
            drawPartialInfoPanel(g);
        }

        super.render(g, mouseX, mouseY, partialTicks);
    }

    private void drawChunkMap(GuiGraphics g, int mouseX, int mouseY) {
        ensureTerrainCache();
        GuiTheme.drawBorder(g, mapX - 2, mapY - 2, mapSize + 4, mapSize + 4, GuiTheme.BORDER_THUMB);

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
                        g.fill(px, py, px + SAMPLE_PX, py + SAMPLE_PX, terrainCache[idx++]);
                    }
                }

                g.fill(cellX, cellY, cellX + CELL_PX, cellY + 1, 0x33000000);
                g.fill(cellX, cellY, cellX + 1, cellY + CELL_PX, 0x33000000);

                boolean inSelection = Math.abs(cx - selCenterX) <= r && Math.abs(cz - selCenterZ) <= r;
                if (inSelection) {
                    g.fill(cellX, cellY, cellX + CELL_PX, cellY + CELL_PX, 0x5522C55E);
                }
                if (gx == hoverGx && gz == hoverGz) {
                    g.fill(cellX, cellY, cellX + CELL_PX, cellY + CELL_PX, 0x44FFFFFF);
                }
                if (cx == playerChunkX && cz == playerChunkZ) {
                    int midX = cellX + CELL_PX / 2;
                    int midY = cellY + CELL_PX / 2;
                    g.fill(midX - 3, midY - 3, midX + 3, midY + 3, 0xFF0F172A);
                    g.fill(midX - 2, midY - 2, midX + 2, midY + 2, 0xFF38BDF8);
                }
            }
        }

        int selStartG = Math.max(0, MAP_HALF - r);
        int selEndG = Math.min(MAP_GRID - 1, MAP_HALF + r);
        int selBoxX = mapX + selStartG * CELL_PX;
        int selBoxY = mapY + selStartG * CELL_PX;
        int selBoxW = (selEndG - selStartG + 1) * CELL_PX;
        GuiTheme.drawBorder(g, selBoxX, selBoxY, selBoxW, selBoxW, 0xFFFACC15);

        g.drawCenteredString(font, "N", mapX + mapSize / 2, mapY + 2, 0xFFFDE047);

        String mapFooter = (hoverGx >= 0)
                ? ClientI18n.format("easyrollback.gui.create.map_hover",
                        Integer.valueOf(selCenterX - MAP_HALF + hoverGx),
                        Integer.valueOf(selCenterZ - MAP_HALF + hoverGz))
                : ClientI18n.format("easyrollback.gui.create.map_hint");
        g.drawString(font, font.plainSubstrByWidth(mapFooter, mapSize + 6),
                mapX, mapY + mapSize + 5, 0xFF94A3B8, true);
    }

    private void drawPartialInfoPanel(GuiGraphics g) {
        int rightX = mapX + mapSize + 14;
        int rightW = (cardX + cardW - 12) - rightX;
        int r = getRadius();
        int size = r * 2 + 1;
        int totalChunks = size * size;
        int infoY = mapY + 114;

        String centerStr = ClientI18n.format("easyrollback.gui.create.center_chunk",
                Integer.valueOf(selCenterX), Integer.valueOf(selCenterZ), Integer.valueOf(totalChunks));
        g.drawString(font, font.plainSubstrByWidth(centerStr, rightW), rightX, infoY, 0xFFE2E8F0, true);

        String blockRange = ClientI18n.format("easyrollback.gui.create.block_range",
                Integer.valueOf((selCenterX - r) << 4),
                Integer.valueOf(((selCenterX + r) << 4) + 15),
                Integer.valueOf((selCenterZ - r) << 4),
                Integer.valueOf(((selCenterZ + r) << 4) + 15));
        g.drawString(font, font.plainSubstrByWidth(blockRange, rightW), rightX, infoY + 12, 0xFF94A3B8, true);

        String warn = font.plainSubstrByWidth(
                ClientI18n.format("easyrollback.gui.create.balance_warn"), cardW - 24);
        g.drawCenteredString(font, warn, width / 2, cardY + cardH - 42, 0xFFFCA5A5);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
