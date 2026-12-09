package com.easyrollback.forge1165.client;

import com.easyrollback.core.config.AutoBackupConfig;
import com.easyrollback.forge1165.network.NetworkHandler;
import com.easyrollback.forge1165.network.packet.C2SRequestAutoConfigPacket;
import com.easyrollback.forge1165.network.packet.C2SUpdateAutoConfigPacket;
import com.mojang.blaze3d.matrix.MatrixStack;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.gui.widget.button.Button;
import net.minecraft.util.text.StringTextComponent;
import net.minecraft.util.text.TranslationTextComponent;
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
    private TextFieldWidget notifyPrefixField;
    private TextFieldWidget notifyMessageField;

    public GuiAutoBackupSettingsScreen(GuiRollbackPanel parentPanel) {
        super(new TranslationTextComponent("easyrollback.gui.auto.title"));
        this.parentPanel = parentPanel;
    }

    @Override
    protected void init() {
        super.init();
        minecraft.keyboardHandler.setSendRepeatsToGui(true);

        int centerX = width / 2;
        int startY = 26;
        int rowStep = 21;
        int btnH = 18;

        btnToggleEnabled = addButton(new Button(centerX + 10, startY, 136, btnH, new StringTextComponent(""),
                b -> { enabled = !enabled; refreshLabels(); }));

        int y1 = startY + rowStep;
        addButton(new Button(centerX + 10, y1, 30, btnH, new StringTextComponent("-5"),
                b -> { intervalMinutes = clamp(intervalMinutes - 5, 1, 1440); refreshLabels(); }));
        addButton(new Button(centerX + 42, y1, 30, btnH, new StringTextComponent("-1"),
                b -> { intervalMinutes = clamp(intervalMinutes - 1, 1, 1440); refreshLabels(); }));
        addButton(new Button(centerX + 76, y1, 30, btnH, new StringTextComponent("+1"),
                b -> { intervalMinutes = clamp(intervalMinutes + 1, 1, 1440); refreshLabels(); }));
        addButton(new Button(centerX + 108, y1, 30, btnH, new StringTextComponent("+5"),
                b -> { intervalMinutes = clamp(intervalMinutes + 5, 1, 1440); refreshLabels(); }));

        int y2 = startY + rowStep * 2;
        addButton(new Button(centerX + 10, y2, 30, btnH, new StringTextComponent("-5"),
                b -> { maxBackupsPerDimension = clamp(maxBackupsPerDimension - 5, 1, 500); refreshLabels(); }));
        addButton(new Button(centerX + 42, y2, 30, btnH, new StringTextComponent("-1"),
                b -> { maxBackupsPerDimension = clamp(maxBackupsPerDimension - 1, 1, 500); refreshLabels(); }));
        addButton(new Button(centerX + 76, y2, 30, btnH, new StringTextComponent("+1"),
                b -> { maxBackupsPerDimension = clamp(maxBackupsPerDimension + 1, 1, 500); refreshLabels(); }));
        addButton(new Button(centerX + 108, y2, 30, btnH, new StringTextComponent("+5"),
                b -> { maxBackupsPerDimension = clamp(maxBackupsPerDimension + 5, 1, 500); refreshLabels(); }));

        int y3 = startY + rowStep * 3;
        addButton(new Button(centerX + 10, y3, 64, btnH, new StringTextComponent("-128 MB"),
                b -> { maxStorageMBPerDimension = clamp(maxStorageMBPerDimension - 128, 64, 65536); refreshLabels(); }));
        addButton(new Button(centerX + 80, y3, 64, btnH, new StringTextComponent("+128 MB"),
                b -> { maxStorageMBPerDimension = clamp(maxStorageMBPerDimension + 128, 64, 65536); refreshLabels(); }));

        int y4 = startY + rowStep * 4;
        btnProtectManual = addButton(new Button(centerX + 10, y4, 136, btnH, new StringTextComponent(""),
                b -> { protectManualBackups = !protectManualBackups; refreshLabels(); }));

        int y5 = startY + rowStep * 5;
        btnOnlyOnline = addButton(new Button(centerX + 10, y5, 136, btnH, new StringTextComponent(""),
                b -> { backupOnlyWhenPlayersOnline = !backupOnlyWhenPlayersOnline; refreshLabels(); }));

        int y6 = startY + rowStep * 6;
        btnNotifyChat = addButton(new Button(centerX + 10, y6, 136, btnH, new StringTextComponent(""),
                b -> { notifyInChat = !notifyInChat; refreshLabels(); }));

        int y7 = startY + rowStep * 7;
        notifyPrefixField = new TextFieldWidget(font, centerX + 10, y7, 68, btnH, new StringTextComponent(""));
        notifyPrefixField.setMaxLength(24);
        notifyPrefixField.setValue(notifyPrefix);
        notifyPrefixField.setResponder(s -> notifyPrefix = s);
        addWidget(notifyPrefixField);

        notifyMessageField = new TextFieldWidget(font, centerX + 82, y7, 120, btnH, new StringTextComponent(""));
        notifyMessageField.setMaxLength(80);
        notifyMessageField.setValue(notifyMessage);
        notifyMessageField.setResponder(s -> notifyMessage = s);
        addWidget(notifyMessageField);

        btnSave = addButton(new Button(
                centerX - 110, height - 24, 100, 18,
                new StringTextComponent(ClientI18n.format("easyrollback.gui.btn.save")),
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
                }));
        addButton(new Button(
                centerX + 10, height - 24, 100, 18,
                new StringTextComponent(ClientI18n.format("easyrollback.gui.btn.back")),
                b -> minecraft.setScreen(parentPanel)));

        refreshLabels();
        NetworkHandler.sendToServer(new C2SRequestAutoConfigPacket());
    }

    @Override
    public void onClose() {
        minecraft.keyboardHandler.setSendRepeatsToGui(false);
        super.onClose();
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
            btnToggleEnabled.setMessage(new StringTextComponent(ClientI18n.format(
                    enabled ? "easyrollback.gui.auto.enabled_on" : "easyrollback.gui.auto.enabled_off")));
        }
        if (btnProtectManual != null) {
            btnProtectManual.setMessage(new StringTextComponent(ClientI18n.format(
                    protectManualBackups ? "easyrollback.gui.auto.protect_on" : "easyrollback.gui.auto.protect_off")));
        }
        if (btnOnlyOnline != null) {
            btnOnlyOnline.setMessage(new StringTextComponent(ClientI18n.format(
                    backupOnlyWhenPlayersOnline ? "easyrollback.gui.auto.online_on" : "easyrollback.gui.auto.online_off")));
        }
        if (btnNotifyChat != null) {
            btnNotifyChat.setMessage(new StringTextComponent(ClientI18n.format(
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
    public void render(MatrixStack ms, int mouseX, int mouseY, float partialTicks) {
        renderBackground(ms);
        int centerX = width / 2;
        int labelX = Math.max(12, centerX - 165);
        int startY = 26;
        int rowStep = 21;

        GuiTheme.drawHeaderBar(ms, width, 24);
        int cardW = Math.min(392, width - 16);
        GuiTheme.drawPanelBox(ms, centerX - cardW / 2, 23, cardW, rowStep * 8 + 26);

        drawCenteredString(ms, font, ClientI18n.format("easyrollback.gui.auto.title"), centerX, 8, 0xFFFFFF);

        drawString(ms, font, ClientI18n.format("easyrollback.gui.auto.enabled_label"), labelX, startY + 5, 0xE0E0E0);
        drawString(ms, font, ClientI18n.format("easyrollback.gui.auto.interval_label", Integer.valueOf(intervalMinutes)), labelX, startY + rowStep + 5, 0xE0E0E0);
        drawString(ms, font, ClientI18n.format("easyrollback.gui.auto.max_count_label", Integer.valueOf(maxBackupsPerDimension)), labelX, startY + rowStep * 2 + 5, 0xE0E0E0);
        drawString(ms, font, ClientI18n.format("easyrollback.gui.auto.max_mb_label", Integer.valueOf(maxStorageMBPerDimension)), labelX, startY + rowStep * 3 + 5, 0xE0E0E0);
        drawString(ms, font, ClientI18n.format("easyrollback.gui.auto.protect_label"), labelX, startY + rowStep * 4 + 5, 0xE0E0E0);
        drawString(ms, font, ClientI18n.format("easyrollback.gui.auto.online_label"), labelX, startY + rowStep * 5 + 5, 0xE0E0E0);
        drawString(ms, font, ClientI18n.format("easyrollback.gui.auto.notify_label"), labelX, startY + rowStep * 6 + 5, 0xE0E0E0);
        drawString(ms, font, ClientI18n.format("easyrollback.gui.auto.notify_text_label"), labelX, startY + rowStep * 7 + 5, 0xE0E0E0);

        if (notifyPrefixField != null) {
            notifyPrefixField.render(ms, mouseX, mouseY, partialTicks);
        }
        if (notifyMessageField != null) {
            notifyMessageField.render(ms, mouseX, mouseY, partialTicks);
        }

        if (!loadedFromServer) {
            drawCenteredString(ms, font, ClientI18n.format("easyrollback.gui.auto.syncing"), centerX, height - 38, 0xFFFFAA);
        }

        super.render(ms, mouseX, mouseY, partialTicks);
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
