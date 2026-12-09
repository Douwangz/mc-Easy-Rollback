package com.easyrollback.forge1710.client;

import com.easyrollback.core.model.PlayerPermissionEntry;
import com.easyrollback.forge1710.network.NetworkHandler;
import com.easyrollback.forge1710.network.packet.C2SModifyPermissionPacket;
import com.easyrollback.forge1710.network.packet.C2SRequestPermissionsPacket;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import java.util.Collections;
import java.util.List;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiTextField;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

/**
 * In-game permission management screen (owner-only) for granting or revoking
 * backup and rollback access to other players.
 */
@SideOnly(Side.CLIENT)
public class GuiPermissionScreen extends GuiScreen {

    private static final int ID_GRANT_BY_NAME = 1;
    private static final int ID_REFRESH = 2;
    private static final int ID_BACK = 3;

    private static final int ROW_HEIGHT = 22;
    private static final int ACTION_BTN_W = 58;
    private static final int ACTION_BTN_H = 16;

    private final GuiRollbackPanel parentPanel;

    private boolean loaded = false;
    private boolean isOwner = false;
    private List<PlayerPermissionEntry> entries = Collections.emptyList();
    private int scrollOffset = 0;

    private int listLeft;
    private int listTop;
    private int listWidth;
    private int listHeight;
    private int visibleRows;

    private GuiTextField nameField;
    private GuiButton btnGrantByName;
    private GuiButton btnRefresh;

    public GuiPermissionScreen(GuiRollbackPanel parentPanel) {
        this.parentPanel = parentPanel;
    }

    @Override
    @SuppressWarnings("unchecked")
    public void initGui() {
        Keyboard.enableRepeatEvents(true);
        buttonList.clear();

        listLeft = 40;
        listTop = 36;
        listWidth = Math.max(240, width - 80);
        listHeight = Math.max(ROW_HEIGHT * 2, height - 108);
        visibleRows = Math.max(1, listHeight / ROW_HEIGHT);

        int bottomBarY = height - 62;
        nameField = new GuiTextField(fontRendererObj, listLeft, bottomBarY, Math.max(120, listWidth - 108), 18);
        nameField.setMaxStringLength(32);

        btnGrantByName = new GuiButton(
                ID_GRANT_BY_NAME, listLeft + listWidth - 100, bottomBarY - 1, 100, 20,
                ClientI18n.format("easyrollback.gui.perm.grant_by_name"));
        btnRefresh = new GuiButton(
                ID_REFRESH, width / 2 - 105, height - 30, 100, 20,
                ClientI18n.format("easyrollback.gui.btn.refresh"));
        GuiButton btnBack = new GuiButton(
                ID_BACK, width / 2 + 5, height - 30, 100, 20,
                ClientI18n.format("easyrollback.gui.btn.back"));

        buttonList.add(btnGrantByName);
        buttonList.add(btnRefresh);
        buttonList.add(btnBack);

        updateControlStates();
        requestPermissions();
    }

    @Override
    public void onGuiClosed() {
        Keyboard.enableRepeatEvents(false);
    }

    @Override
    public void updateScreen() {
        if (nameField != null) {
            nameField.updateCursorCounter();
        }
    }

    private void requestPermissions() {
        loaded = false;
        updateControlStates();
        NetworkHandler.INSTANCE.sendToServer(new C2SRequestPermissionsPacket());
    }

    public void onPermissionsReceived(boolean isOwner, List<PlayerPermissionEntry> entries) {
        this.loaded = true;
        this.isOwner = isOwner;
        this.entries = entries != null ? entries : Collections.<PlayerPermissionEntry>emptyList();
        if (scrollOffset >= this.entries.size()) {
            scrollOffset = Math.max(0, this.entries.size() - 1);
        }
        updateControlStates();
    }

    private void updateControlStates() {
        boolean canEdit = loaded && isOwner;
        if (nameField != null) {
            nameField.setEnabled(canEdit);
        }
        if (btnGrantByName != null) {
            btnGrantByName.enabled = canEdit && nameField != null && !nameField.getText().trim().isEmpty();
        }
    }

    @Override
    protected void actionPerformed(GuiButton button) {
        if (button == null) {
            return;
        }
        if (button.id == ID_GRANT_BY_NAME) {
            if (isOwner && nameField != null) {
                String name = nameField.getText().trim();
                if (!name.isEmpty()) {
                    nameField.setText("");
                    NetworkHandler.INSTANCE.sendToServer(new C2SModifyPermissionPacket("", name, true));
                    updateControlStates();
                }
            }
        } else if (button.id == ID_REFRESH) {
            requestPermissions();
        } else if (button.id == ID_BACK) {
            mc.displayGuiScreen(parentPanel);
        }
    }

    @Override
    protected void keyTyped(char typedChar, int keyCode) {
        if (nameField != null && nameField.textboxKeyTyped(typedChar, keyCode)) {
            updateControlStates();
            return;
        }
        if (keyCode == Keyboard.KEY_ESCAPE) {
            mc.displayGuiScreen(parentPanel);
            return;
        }
        super.keyTyped(typedChar, keyCode);
    }

    @Override
    protected void mouseClicked(int mouseX, int mouseY, int mouseButton) {
        super.mouseClicked(mouseX, mouseY, mouseButton);
        if (nameField != null) {
            nameField.mouseClicked(mouseX, mouseY, mouseButton);
        }
        if (mouseButton != 0 || !loaded || !isOwner) {
            return;
        }
        if (mouseX >= listLeft && mouseX <= listLeft + listWidth
                && mouseY >= listTop && mouseY <= listTop + listHeight) {
            int row = (mouseY - listTop) / ROW_HEIGHT;
            int index = scrollOffset + row;
            if (index >= 0 && index < entries.size()) {
                PlayerPermissionEntry entry = entries.get(index);
                int rowY = listTop + row * ROW_HEIGHT;
                boolean hasScroll = entries.size() > visibleRows;
                int btnX = listLeft + listWidth - ACTION_BTN_W - (hasScroll ? 10 : 6);
                int btnY = rowY + (ROW_HEIGHT - ACTION_BTN_H) / 2;
                if (mouseX >= btnX && mouseX <= btnX + ACTION_BTN_W
                        && mouseY >= btnY && mouseY <= btnY + ACTION_BTN_H) {
                    NetworkHandler.INSTANCE.sendToServer(new C2SModifyPermissionPacket(
                            entry.getUuid(),
                            entry.getPlayerName(),
                            !entry.isAuthorized()));
                }
            }
        }
    }

    @Override
    public void handleMouseInput() {
        super.handleMouseInput();
        int wheel = Mouse.getEventDWheel();
        if (wheel != 0 && entries.size() > visibleRows) {
            int delta = wheel > 0 ? -1 : 1;
            int maxOffset = Math.max(0, entries.size() - visibleRows);
            scrollOffset = Math.max(0, Math.min(maxOffset, scrollOffset + delta));
        }
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        drawDefaultBackground();

        GuiTheme.drawHeaderBar(width, 28);
        drawCenteredString(
                fontRendererObj,
                ClientI18n.format("easyrollback.gui.perm.title"),
                width / 2, 10, 0xFFFFFF);
        GuiTheme.drawPanelBox(listLeft, listTop, listWidth, listHeight);

        if (!loaded) {
            drawCenteredString(
                    fontRendererObj,
                    ClientI18n.format("easyrollback.gui.perm.loading"),
                    listLeft + listWidth / 2,
                    listTop + listHeight / 2 - 4,
                    0xFF94A3B8);
        } else if (!isOwner) {
            drawCenteredString(
                    fontRendererObj,
                    ClientI18n.format("easyrollback.gui.perm.not_owner"),
                    listLeft + listWidth / 2,
                    listTop + listHeight / 2 - 4,
                    0xFFF87171);
        } else if (entries.isEmpty()) {
            drawCenteredString(
                    fontRendererObj,
                    ClientI18n.format("easyrollback.gui.perm.empty"),
                    listLeft + listWidth / 2,
                    listTop + listHeight / 2 - 4,
                    0xFF94A3B8);
        } else {
            int end = Math.min(entries.size(), scrollOffset + visibleRows);
            boolean hasScroll = entries.size() > visibleRows;
            int btnX = listLeft + listWidth - ACTION_BTN_W - (hasScroll ? 10 : 6);
            for (int i = scrollOffset; i < end; i++) {
                PlayerPermissionEntry entry = entries.get(i);
                int rowY = listTop + (i - scrollOffset) * ROW_HEIGHT;
                boolean hoveredRow = mouseX >= listLeft + 1 && mouseX <= listLeft + listWidth - 1
                        && mouseY >= rowY + 1 && mouseY <= rowY + ROW_HEIGHT - 1;
                if (hoveredRow) {
                    drawRect(listLeft + 1, rowY + 1, listLeft + listWidth - 1, rowY + ROW_HEIGHT - 1, GuiTheme.ROW_HOVER);
                }
                if (i < end - 1) {
                    drawRect(listLeft + 6, rowY + ROW_HEIGHT - 1, listLeft + listWidth - 6, rowY + ROW_HEIGHT, GuiTheme.DIVIDER);
                }

                String onlineTag = ClientI18n.format(
                        entry.isOnline() ? "easyrollback.gui.perm.online" : "easyrollback.gui.perm.offline");
                String authTag = ClientI18n.format(
                        entry.isAuthorized() ? "easyrollback.gui.perm.authorized" : "easyrollback.gui.perm.unauthorized");
                int statusColor = entry.isAuthorized() ? 0xFF86EFAC : 0xFF94A3B8;

                drawString(fontRendererObj, onlineTag + entry.getPlayerName(), listLeft + 8, rowY + 7, 0xFFF1F5F9);
                drawString(fontRendererObj, authTag, btnX - 54, rowY + 7, statusColor);

                int btnY = rowY + (ROW_HEIGHT - ACTION_BTN_H) / 2;
                GuiTheme.drawPillButton(
                        fontRendererObj,
                        btnX,
                        btnY,
                        ACTION_BTN_W,
                        ACTION_BTN_H,
                        ClientI18n.format(entry.isAuthorized()
                                ? "easyrollback.gui.perm.revoke"
                                : "easyrollback.gui.perm.grant"),
                        mouseX,
                        mouseY,
                        entry.isAuthorized() ? 0xCC692828 : 0xCC23533A,
                        entry.isAuthorized() ? 0xEE993535 : 0xEE2F7A52,
                        0xFFFFFFFF);
            }
            GuiTheme.drawScrollbar(
                    listLeft + listWidth - 5,
                    listTop + 2,
                    listHeight - 4,
                    entries.size(),
                    visibleRows,
                    scrollOffset);
        }

        if (nameField != null) {
            nameField.drawTextBox();
        }

        super.drawScreen(mouseX, mouseY, partialTicks);
    }

    @Override
    public boolean doesGuiPauseGame() {
        return false;
    }
}
