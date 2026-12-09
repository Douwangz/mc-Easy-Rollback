package com.easyrollback.forge1201.client;

import com.easyrollback.core.config.AutoBackupConfig;
import com.easyrollback.forge1201.network.NetworkHandler;
import com.easyrollback.forge1201.network.packet.C2SRequestAutoConfigPacket;
import com.easyrollback.forge1201.network.packet.C2SUpdateAutoConfigPacket;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

public class GuiAutoBackupSettingsScreen extends Screen {

    private final GuiRollbackPanel parentPanel;

    private boolean enabled = AutoBackupConfig.DEFAULT_ENABLED;
    private int intervalMinutes = AutoBackupConfig.DEFAULT_INTERVAL_MINUTES;
    private int maxBackupsPerDimension = AutoBackupConfig.DEFAULT_MAX_BACKUPS_PER_DIM;
    private int maxStorageMBPerDimension = AutoBackupConfig.DEFAULT_MAX_STORAGE_MB_PER_DIM;
    private boolean protectManualBackups = AutoBackupConfig.DEFAULT_PROTECT_MANUAL_BACKUPS;
    private boolean backupOnlyWhenPlayersOnline = AutoBackupConfig.DEFAULT_BACKUP_ONLY_WHEN_PLAYERS_ONLINE;
    private boolean notifyInChat = AutoBackupConfig.DEFAULT_NOTIFY_IN_CHAT;
    private String notifyPrefix = AutoBackupConfig.DEFAULT_NOTIFY_PREFIX;
    private String notifyMessage = AutoBackupConfig.DEFAULT_NOTIFY_MESSAGE;

    private boolean loadedFromServer = false;

    private Button btnToggleEnabled;
    private Button btnProtectManual;
    private Button btnOnlyOnline;
    private Button btnNotifyChat;
    private Button btnSave;
    private EditBox notifyPrefixField;
    private EditBox notifyMessageField;

    public GuiAutoBackupSettingsScreen(GuiRollbackPanel parentPanel) {
        super(Component.translatable("easyrollback.gui.auto.title"));
        this.parentPanel = parentPanel;
    }

    @Override
    protected void init() {
        super.init();
        int centerX = width / 2;
        int startY = 26;
        int rowStep = 21;
        int btnH = 18;

        btnToggleEnabled = addRenderableWidget(Button.builder(Component.empty(),
                b -> { enabled = !enabled; refreshLabels(); })
                .bounds(centerX + 10, startY, 136, btnH).build());

        int y1 = startY + rowStep;
        addRenderableWidget(Button.builder(Component.literal("-5"), b -> { intervalMinutes = clamp(intervalMinutes - 5, 1, 1440); refreshLabels(); }).bounds(centerX + 10, y1, 30, btnH).build());
        addRenderableWidget(Button.builder(Component.literal("-1"), b -> { intervalMinutes = clamp(intervalMinutes - 1, 1, 1440); refreshLabels(); }).bounds(centerX + 42, y1, 30, btnH).build());
        addRenderableWidget(Button.builder(Component.literal("+1"), b -> { intervalMinutes = clamp(intervalMinutes + 1, 1, 1440); refreshLabels(); }).bounds(centerX + 76, y1, 30, btnH).build());
        addRenderableWidget(Button.builder(Component.literal("+5"), b -> { intervalMinutes = clamp(intervalMinutes + 5, 1, 1440); refreshLabels(); }).bounds(centerX + 108, y1, 30, btnH).build());

        int y2 = startY + rowStep * 2;
        addRenderableWidget(Button.builder(Component.literal("-5"), b -> { maxBackupsPerDimension = clamp(maxBackupsPerDimension - 5, 1, 500); refreshLabels(); }).bounds(centerX + 10, y2, 30, btnH).build());
        addRenderableWidget(Button.builder(Component.literal("-1"), b -> { maxBackupsPerDimension = clamp(maxBackupsPerDimension - 1, 1, 500); refreshLabels(); }).bounds(centerX + 42, y2, 30, btnH).build());
        addRenderableWidget(Button.builder(Component.literal("+1"), b -> { maxBackupsPerDimension = clamp(maxBackupsPerDimension + 1, 1, 500); refreshLabels(); }).bounds(centerX + 76, y2, 30, btnH).build());
        addRenderableWidget(Button.builder(Component.literal("+5"), b -> { maxBackupsPerDimension = clamp(maxBackupsPerDimension + 5, 1, 500); refreshLabels(); }).bounds(centerX + 108, y2, 30, btnH).build());

        int y3 = startY + rowStep * 3;
        addRenderableWidget(Button.builder(Component.literal("-128 MB"), b -> { maxStorageMBPerDimension = clamp(maxStorageMBPerDimension - 128, 64, 65536); refreshLabels(); }).bounds(centerX + 10, y3, 64, btnH).build());
        addRenderableWidget(Button.builder(Component.literal("+128 MB"), b -> { maxStorageMBPerDimension = clamp(maxStorageMBPerDimension + 128, 64, 65536); refreshLabels(); }).bounds(centerX + 80, y3, 64, btnH).build());

        int y4 = startY + rowStep * 4;
        btnProtectManual = addRenderableWidget(Button.builder(Component.empty(),
                b -> { protectManualBackups = !protectManualBackups; refreshLabels(); })
                .bounds(centerX + 10, y4, 136, btnH).build());

        int y5 = startY + rowStep * 5;
        btnOnlyOnline = addRenderableWidget(Button.builder(Component.empty(),
                b -> { backupOnlyWhenPlayersOnline = !backupOnlyWhenPlayersOnline; refreshLabels(); })
                .bounds(centerX + 10, y5, 136, btnH).build());

        int y6 = startY + rowStep * 6;
        btnNotifyChat = addRenderableWidget(Button.builder(Component.empty(),
                b -> { notifyInChat = !notifyInChat; refreshLabels(); })
                .bounds(centerX + 10, y6, 136, btnH).build());

        int y7 = startY + rowStep * 7;
        notifyPrefixField = new EditBox(font, centerX + 10, y7, 68, btnH, Component.empty());
        notifyPrefixField.setMaxLength(24);
        notifyPrefixField.setValue(notifyPrefix);
        notifyPrefixField.setResponder(s -> notifyPrefix = s);
        addWidget(notifyPrefixField);

        notifyMessageField = new EditBox(font, centerX + 82, y7, 120, btnH, Component.empty());
        notifyMessageField.setMaxLength(80);
        notifyMessageField.setValue(notifyMessage);
        notifyMessageField.setResponder(s -> notifyMessage = s);
        addWidget(notifyMessageField);

        btnSave = addRenderableWidget(Button.builder(
                Component.literal(ClientI18n.format("easyrollback.gui.btn.save")),
                b -> {
                    String prefix = notifyPrefixField != null ? notifyPrefixField.getValue().trim() : notifyPrefix;
                    if (prefix.isEmpty()) {
                        prefix = AutoBackupConfig.DEFAULT_NOTIFY_PREFIX;
                    }
                    String msg = notifyMessageField != null ? notifyMessageField.getValue().trim() : notifyMessage;
                    if (msg.isEmpty()) {
                        msg = AutoBackupConfig.DEFAULT_NOTIFY_MESSAGE;
                    }
                    AutoBackupConfig next = new AutoBackupConfig(
                            enabled, intervalMinutes, maxBackupsPerDimension, maxStorageMBPerDimension,
                            protectManualBackups, backupOnlyWhenPlayersOnline, notifyInChat, prefix, msg);
                    NetworkHandler.sendToServer(new C2SUpdateAutoConfigPacket(next));
                    minecraft.setScreen(parentPanel);
                }).bounds(centerX - 110, height - 24, 100, 18).build());

        addRenderableWidget(Button.builder(
                Component.literal(ClientI18n.format("easyrollback.gui.btn.back")),
                b -> minecraft.setScreen(parentPanel))
                .bounds(centerX + 10, height - 24, 100, 18).build());

        refreshLabels();
        NetworkHandler.sendToServer(new C2SRequestAutoConfigPacket());
    }

    @Override
    public void tick() {
        if (notifyPrefixField != null) {
            notifyPrefixField.tick();
        }
        if (notifyMessageField != null) {
            notifyMessageField.tick();
        }
    }

    public void onConfigReceived(AutoBackupConfig cfg) {
        if (cfg == null) {
            return;
        }
        this.enabled = cfg.isEnabled();
        this.intervalMinutes = cfg.getIntervalMinutes();
        this.maxBackupsPerDimension = cfg.getMaxBackupsPerDimension();
        this.maxStorageMBPerDimension = cfg.getMaxStorageMBPerDimension();
        this.protectManualBackups = cfg.isProtectManualBackups();
        this.backupOnlyWhenPlayersOnline = cfg.isBackupOnlyWhenPlayersOnline();
        this.notifyInChat = cfg.isNotifyInChat();
        this.notifyPrefix = cfg.getNotifyPrefix();
        this.notifyMessage = cfg.getNotifyMessage();
        if (notifyPrefixField != null) {
            notifyPrefixField.setValue(this.notifyPrefix);
        }
        if (notifyMessageField != null) {
            notifyMessageField.setValue(this.notifyMessage);
        }
        this.loadedFromServer = true;
        refreshLabels();
    }

    private void refreshLabels() {
        if (btnToggleEnabled != null) {
            btnToggleEnabled.setMessage(Component.literal(ClientI18n.format(
                    enabled ? "easyrollback.gui.auto.enabled_on" : "easyrollback.gui.auto.enabled_off")));
        }
        if (btnProtectManual != null) {
            btnProtectManual.setMessage(Component.literal(ClientI18n.format(
                    protectManualBackups ? "easyrollback.gui.auto.protect_on" : "easyrollback.gui.auto.protect_off")));
        }
        if (btnOnlyOnline != null) {
            btnOnlyOnline.setMessage(Component.literal(ClientI18n.format(
                    backupOnlyWhenPlayersOnline ? "easyrollback.gui.auto.online_on" : "easyrollback.gui.auto.online_off")));
        }
        if (btnNotifyChat != null) {
            btnNotifyChat.setMessage(Component.literal(ClientI18n.format(
                    notifyInChat ? "easyrollback.gui.auto.notify_on" : "easyrollback.gui.auto.notify_off")));
        }
        if (notifyPrefixField != null) {
            notifyPrefixField.setEditable(notifyInChat);
        }
        if (notifyMessageField != null) {
            notifyMessageField.setEditable(notifyInChat);
        }
        if (btnSave != null) {
            btnSave.active = loadedFromServer;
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
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTicks) {
        renderBackground(g);
        int centerX = width / 2;
        int labelX = Math.max(12, centerX - 165);
        int startY = 26;
        int rowStep = 21;

        GuiTheme.drawHeaderBar(g, width, 24);
        int cardW = Math.min(392, width - 16);
        GuiTheme.drawPanelBox(g, centerX - cardW / 2, 23, cardW, rowStep * 8 + 26);

        g.drawCenteredString(font, ClientI18n.format("easyrollback.gui.auto.title"), centerX, 8, 0xFFFFFF);

        g.drawString(font, ClientI18n.format("easyrollback.gui.auto.enabled_label"), labelX, startY + 5, 0xE0E0E0, true);
        g.drawString(font, ClientI18n.format("easyrollback.gui.auto.interval_label", Integer.valueOf(intervalMinutes)), labelX, startY + rowStep + 5, 0xE0E0E0, true);
        g.drawString(font, ClientI18n.format("easyrollback.gui.auto.max_count_label", Integer.valueOf(maxBackupsPerDimension)), labelX, startY + rowStep * 2 + 5, 0xE0E0E0, true);
        g.drawString(font, ClientI18n.format("easyrollback.gui.auto.max_mb_label", Integer.valueOf(maxStorageMBPerDimension)), labelX, startY + rowStep * 3 + 5, 0xE0E0E0, true);
        g.drawString(font, ClientI18n.format("easyrollback.gui.auto.protect_label"), labelX, startY + rowStep * 4 + 5, 0xE0E0E0, true);
        g.drawString(font, ClientI18n.format("easyrollback.gui.auto.online_label"), labelX, startY + rowStep * 5 + 5, 0xE0E0E0, true);
        g.drawString(font, ClientI18n.format("easyrollback.gui.auto.notify_label"), labelX, startY + rowStep * 6 + 5, 0xE0E0E0, true);
        g.drawString(font, ClientI18n.format("easyrollback.gui.auto.notify_text_label"), labelX, startY + rowStep * 7 + 5, 0xE0E0E0, true);

        if (notifyPrefixField != null) {
            notifyPrefixField.render(g, mouseX, mouseY, partialTicks);
        }
        if (notifyMessageField != null) {
            notifyMessageField.render(g, mouseX, mouseY, partialTicks);
        }

        if (!loadedFromServer) {
            g.drawCenteredString(font, ClientI18n.format("easyrollback.gui.auto.syncing"), centerX, height - 38, 0xFFFFAA);
        }

        super.render(g, mouseX, mouseY, partialTicks);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private static int clamp(int value, int min, int max) {
        if (value < min) {
            return min;
        }
        return Math.min(value, max);
    }
}
