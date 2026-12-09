package com.easyrollback.forge1165.client;

import com.easyrollback.core.model.PlayerPermissionEntry;
import com.easyrollback.forge1165.network.NetworkHandler;
import com.easyrollback.forge1165.network.packet.C2SModifyPermissionPacket;
import com.easyrollback.forge1165.network.packet.C2SRequestPermissionsPacket;
import com.mojang.blaze3d.matrix.MatrixStack;
import java.util.Collections;
import java.util.List;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.gui.widget.button.Button;
import net.minecraft.util.text.StringTextComponent;
import net.minecraft.util.text.TranslationTextComponent;
import org.lwjgl.glfw.GLFW;

public class GuiPermissionScreen extends Screen {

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

    private TextFieldWidget nameField;
    private Button btnGrantByName;

    public GuiPermissionScreen(GuiRollbackPanel parentPanel) {
        super(new TranslationTextComponent("easyrollback.gui.perm.title"));
        this.parentPanel = parentPanel;
    }

    @Override
    protected void init() {
        super.init();
        minecraft.keyboardHandler.setSendRepeatsToGui(true);

        listLeft = 40;
        listTop = 36;
        listWidth = Math.max(240, width - 80);
        listHeight = Math.max(ROW_HEIGHT * 2, height - 108);
        visibleRows = Math.max(1, listHeight / ROW_HEIGHT);

        int bottomBarY = height - 62;
        nameField = new TextFieldWidget(font, listLeft, bottomBarY, Math.max(120, listWidth - 108), 18, new StringTextComponent(""));
        nameField.setMaxLength(32);
        nameField.setResponder(s -> updateControlStates());
        addWidget(nameField);

        btnGrantByName = addButton(new Button(
                listLeft + listWidth - 100, bottomBarY - 1, 100, 20,
                new StringTextComponent(ClientI18n.format("easyrollback.gui.perm.grant_by_name")),
                b -> {
                    if (isOwner && nameField != null) {
                        String name = nameField.getValue().trim();
                        if (!name.isEmpty()) {
                            nameField.setValue("");
                            NetworkHandler.sendToServer(new C2SModifyPermissionPacket("", name, true));
                            updateControlStates();
                        }
                    }
                }));
        addButton(new Button(
                width / 2 - 105, height - 30, 100, 20,
                new StringTextComponent(ClientI18n.format("easyrollback.gui.btn.refresh")),
                b -> requestPermissions()));
        addButton(new Button(
                width / 2 + 5, height - 30, 100, 20,
                new StringTextComponent(ClientI18n.format("easyrollback.gui.btn.back")),
                b -> minecraft.setScreen(parentPanel)));

        updateControlStates();
        requestPermissions();
    }

    @Override
    public void onClose() {
        minecraft.keyboardHandler.setSendRepeatsToGui(false);
        super.onClose();
    }

    @Override
    public void tick() {
        if (nameField != null) {
            nameField.tick();
        }
    }

    private void requestPermissions() {
        loaded = false;
        updateControlStates();
        NetworkHandler.sendToServer(new C2SRequestPermissionsPacket());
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
            nameField.setEditable(canEdit);
        }
        if (btnGrantByName != null) {
            btnGrantByName.active = canEdit && nameField != null && !nameField.getValue().trim().isEmpty();
        }
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            minecraft.setScreen(parentPanel);
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (super.mouseClicked(mouseX, mouseY, button)) {
            return true;
        }
        if (button != 0 || !loaded || !isOwner) {
            return false;
        }
        if (mouseX >= listLeft && mouseX <= listLeft + listWidth
                && mouseY >= listTop && mouseY <= listTop + listHeight) {
            int row = (int) ((mouseY - listTop) / ROW_HEIGHT);
            int index = scrollOffset + row;
            if (index >= 0 && index < entries.size()) {
                PlayerPermissionEntry entry = entries.get(index);
                int rowY = listTop + row * ROW_HEIGHT;
                boolean hasScroll = entries.size() > visibleRows;
                int btnX = listLeft + listWidth - ACTION_BTN_W - (hasScroll ? 10 : 6);
                int btnY = rowY + (ROW_HEIGHT - ACTION_BTN_H) / 2;
                if (mouseX >= btnX && mouseX <= btnX + ACTION_BTN_W
                        && mouseY >= btnY && mouseY <= btnY + ACTION_BTN_H) {
                    NetworkHandler.sendToServer(new C2SModifyPermissionPacket(
                            entry.getUuid(), entry.getPlayerName(), !entry.isAuthorized()));
                    return true;
                }
            }
        }
        return false;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        if (delta != 0.0 && entries.size() > visibleRows) {
            int maxOffset = Math.max(0, entries.size() - visibleRows);
            scrollOffset = Math.max(0, Math.min(maxOffset, scrollOffset + (delta > 0 ? -1 : 1)));
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, delta);
    }

    @Override
    public void render(MatrixStack ms, int mouseX, int mouseY, float partialTicks) {
        renderBackground(ms);
        GuiTheme.drawHeaderBar(ms, width, 28);
        drawCenteredString(ms, font, ClientI18n.format("easyrollback.gui.perm.title"), width / 2, 10, 0xFFFFFF);
        GuiTheme.drawPanelBox(ms, listLeft, listTop, listWidth, listHeight);

        if (!loaded) {
            drawCenteredString(ms, font, ClientI18n.format("easyrollback.gui.perm.loading"),
                    listLeft + listWidth / 2, listTop + listHeight / 2 - 4, 0xFF94A3B8);
        } else if (!isOwner) {
            drawCenteredString(ms, font, ClientI18n.format("easyrollback.gui.perm.not_owner"),
                    listLeft + listWidth / 2, listTop + listHeight / 2 - 4, 0xFFF87171);
        } else if (entries.isEmpty()) {
            drawCenteredString(ms, font, ClientI18n.format("easyrollback.gui.perm.empty"),
                    listLeft + listWidth / 2, listTop + listHeight / 2 - 4, 0xFF94A3B8);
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
                    fill(ms, listLeft + 1, rowY + 1, listLeft + listWidth - 1, rowY + ROW_HEIGHT - 1, GuiTheme.ROW_HOVER);
                }
                if (i < end - 1) {
                    fill(ms, listLeft + 6, rowY + ROW_HEIGHT - 1, listLeft + listWidth - 6, rowY + ROW_HEIGHT, GuiTheme.DIVIDER);
                }

                String onlineTag = ClientI18n.format(
                        entry.isOnline() ? "easyrollback.gui.perm.online" : "easyrollback.gui.perm.offline");
                String authTag = ClientI18n.format(
                        entry.isAuthorized() ? "easyrollback.gui.perm.authorized" : "easyrollback.gui.perm.unauthorized");
                int statusColor = entry.isAuthorized() ? 0xFF86EFAC : 0xFF94A3B8;

                drawString(ms, font, onlineTag + entry.getPlayerName(), listLeft + 8, rowY + 7, 0xFFF1F5F9);
                drawString(ms, font, authTag, btnX - 54, rowY + 7, statusColor);

                int btnY = rowY + (ROW_HEIGHT - ACTION_BTN_H) / 2;
                GuiTheme.drawPillButton(
                        ms, font, btnX, btnY, ACTION_BTN_W, ACTION_BTN_H,
                        ClientI18n.format(entry.isAuthorized()
                                ? "easyrollback.gui.perm.revoke"
                                : "easyrollback.gui.perm.grant"),
                        mouseX, mouseY,
                        entry.isAuthorized() ? 0xCC692828 : 0xCC23533A,
                        entry.isAuthorized() ? 0xEE993535 : 0xEE2F7A52,
                        0xFFFFFFFF);
            }
            GuiTheme.drawScrollbar(ms, listLeft + listWidth - 5, listTop + 2, listHeight - 4,
                    entries.size(), visibleRows, scrollOffset);
        }

        if (nameField != null) {
            nameField.render(ms, mouseX, mouseY, partialTicks);
        }

        super.render(ms, mouseX, mouseY, partialTicks);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
