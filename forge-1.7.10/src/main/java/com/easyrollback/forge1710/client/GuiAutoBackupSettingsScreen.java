package com.easyrollback.forge1710.client;

import com.easyrollback.core.config.AutoBackupConfig;
import com.easyrollback.forge1710.network.NetworkHandler;
import com.easyrollback.forge1710.network.packet.C2SRequestAutoConfigPacket;
import com.easyrollback.forge1710.network.packet.C2SUpdateAutoConfigPacket;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiTextField;
import org.lwjgl.input.Keyboard;

/**
 * In-game settings screen for scheduled auto-backups, retention limits, and chat notification.
 */
@SideOnly(Side.CLIENT)
public class GuiAutoBackupSettingsScreen extends GuiScreen {

    private static final int ID_TOGGLE_ENABLED = 1;
    private static final int ID_INTERVAL_MINUS5 = 2;
    private static final int ID_INTERVAL_MINUS1 = 3;
    private static final int ID_INTERVAL_PLUS1 = 4;
    private static final int ID_INTERVAL_PLUS5 = 5;

    private static final int ID_MAX_COUNT_MINUS5 = 6;
    private static final int ID_MAX_COUNT_MINUS1 = 7;
    private static final int ID_MAX_COUNT_PLUS1 = 8;
    private static final int ID_MAX_COUNT_PLUS5 = 9;

    private static final int ID_MAX_MB_MINUS = 10;
    private static final int ID_MAX_MB_PLUS = 11;

    private static final int ID_TOGGLE_PROTECT_MANUAL = 12;
    private static final int ID_TOGGLE_ONLY_ONLINE = 13;
    private static final int ID_TOGGLE_NOTIFY_CHAT = 15;

    private static final int ID_SAVE = 20;
    private static final int ID_BACK = 21;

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

    private GuiButton btnToggleEnabled;
    private GuiButton btnProtectManual;
    private GuiButton btnOnlyOnline;
    private GuiButton btnNotifyChat;
    private GuiButton btnSave;
    private GuiTextField notifyPrefixField;
    private GuiTextField notifyMessageField;

    public GuiAutoBackupSettingsScreen(GuiRollbackPanel parentPanel) {
        this.parentPanel = parentPanel;
    }

    @Override
    @SuppressWarnings("unchecked")
    public void initGui() {
        Keyboard.enableRepeatEvents(true);
        buttonList.clear();

        int centerX = width / 2;
        int startY = 26;
        int rowStep = 21;
        int btnH = 18;

        // Row 0: Enabled toggle
        btnToggleEnabled = new GuiButton(ID_TOGGLE_ENABLED, centerX + 10, startY, 136, btnH, "");
        buttonList.add(btnToggleEnabled);

        // Row 1: Interval minutes
        int y1 = startY + rowStep;
        buttonList.add(new GuiButton(ID_INTERVAL_MINUS5, centerX + 10, y1, 30, btnH, "-5"));
        buttonList.add(new GuiButton(ID_INTERVAL_MINUS1, centerX + 42, y1, 30, btnH, "-1"));
        buttonList.add(new GuiButton(ID_INTERVAL_PLUS1, centerX + 76, y1, 30, btnH, "+1"));
        buttonList.add(new GuiButton(ID_INTERVAL_PLUS5, centerX + 108, y1, 30, btnH, "+5"));

        // Row 2: Max backups per dimension
        int y2 = startY + rowStep * 2;
        buttonList.add(new GuiButton(ID_MAX_COUNT_MINUS5, centerX + 10, y2, 30, btnH, "-5"));
        buttonList.add(new GuiButton(ID_MAX_COUNT_MINUS1, centerX + 42, y2, 30, btnH, "-1"));
        buttonList.add(new GuiButton(ID_MAX_COUNT_PLUS1, centerX + 76, y2, 30, btnH, "+1"));
        buttonList.add(new GuiButton(ID_MAX_COUNT_PLUS5, centerX + 108, y2, 30, btnH, "+5"));

        // Row 3: Max storage MB per dimension
        int y3 = startY + rowStep * 3;
        buttonList.add(new GuiButton(ID_MAX_MB_MINUS, centerX + 10, y3, 64, btnH, "-128 MB"));
        buttonList.add(new GuiButton(ID_MAX_MB_PLUS, centerX + 80, y3, 64, btnH, "+128 MB"));

        // Row 4: Protect manual backups
        int y4 = startY + rowStep * 4;
        btnProtectManual = new GuiButton(ID_TOGGLE_PROTECT_MANUAL, centerX + 10, y4, 136, btnH, "");
        buttonList.add(btnProtectManual);

        // Row 5: Only when players online
        int y5 = startY + rowStep * 5;
        btnOnlyOnline = new GuiButton(ID_TOGGLE_ONLY_ONLINE, centerX + 10, y5, 136, btnH, "");
        buttonList.add(btnOnlyOnline);

        // Row 6: Notify in chat toggle
        int y6 = startY + rowStep * 6;
        btnNotifyChat = new GuiButton(ID_TOGGLE_NOTIFY_CHAT, centerX + 10, y6, 136, btnH, "");
        buttonList.add(btnNotifyChat);

        // Row 7: Notify prefix & message text fields
        int y7 = startY + rowStep * 7;
        notifyPrefixField = new GuiTextField(fontRendererObj, centerX + 10, y7, 68, btnH);
        notifyPrefixField.setMaxStringLength(24);
        notifyPrefixField.setText(notifyPrefix);

        notifyMessageField = new GuiTextField(fontRendererObj, centerX + 82, y7, 120, btnH);
        notifyMessageField.setMaxStringLength(80);
        notifyMessageField.setText(notifyMessage);

        // Bottom actions
        btnSave = new GuiButton(
                ID_SAVE, centerX - 110, height - 24, 100, 18,
                ClientI18n.format("easyrollback.gui.btn.save"));
        GuiButton btnBack = new GuiButton(
                ID_BACK, centerX + 10, height - 24, 100, 18,
                ClientI18n.format("easyrollback.gui.btn.back"));
        buttonList.add(btnSave);
        buttonList.add(btnBack);

        refreshLabels();
        NetworkHandler.INSTANCE.sendToServer(new C2SRequestAutoConfigPacket());
    }

    @Override
    public void onGuiClosed() {
        Keyboard.enableRepeatEvents(false);
    }

    @Override
    public void updateScreen() {
        if (notifyPrefixField != null) {
            notifyPrefixField.updateCursorCounter();
        }
        if (notifyMessageField != null) {
            notifyMessageField.updateCursorCounter();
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
            notifyPrefixField.setText(this.notifyPrefix);
        }
        if (notifyMessageField != null) {
            notifyMessageField.setText(this.notifyMessage);
        }
        this.loadedFromServer = true;
        refreshLabels();
    }

    private void refreshLabels() {
        if (btnToggleEnabled != null) {
            btnToggleEnabled.displayString = ClientI18n.format(
                    enabled ? "easyrollback.gui.auto.enabled_on" : "easyrollback.gui.auto.enabled_off");
        }
        if (btnProtectManual != null) {
            btnProtectManual.displayString = ClientI18n.format(
                    protectManualBackups ? "easyrollback.gui.auto.protect_on" : "easyrollback.gui.auto.protect_off");
        }
        if (btnOnlyOnline != null) {
            btnOnlyOnline.displayString = ClientI18n.format(
                    backupOnlyWhenPlayersOnline ? "easyrollback.gui.auto.online_on" : "easyrollback.gui.auto.online_off");
        }
        if (btnNotifyChat != null) {
            btnNotifyChat.displayString = ClientI18n.format(
                    notifyInChat ? "easyrollback.gui.auto.notify_on" : "easyrollback.gui.auto.notify_off");
        }
        if (notifyPrefixField != null) {
            notifyPrefixField.setEnabled(notifyInChat);
        }
        if (notifyMessageField != null) {
            notifyMessageField.setEnabled(notifyInChat);
        }
        if (btnSave != null) {
            btnSave.enabled = loadedFromServer;
        }
    }

    @Override
    protected void actionPerformed(GuiButton button) {
        if (button == null) {
            return;
        }
        switch (button.id) {
            case ID_TOGGLE_ENABLED:
                enabled = !enabled;
                break;
            case ID_INTERVAL_MINUS5:
                intervalMinutes = clamp(intervalMinutes - 5, 1, 1440);
                break;
            case ID_INTERVAL_MINUS1:
                intervalMinutes = clamp(intervalMinutes - 1, 1, 1440);
                break;
            case ID_INTERVAL_PLUS1:
                intervalMinutes = clamp(intervalMinutes + 1, 1, 1440);
                break;
            case ID_INTERVAL_PLUS5:
                intervalMinutes = clamp(intervalMinutes + 5, 1, 1440);
                break;
            case ID_MAX_COUNT_MINUS5:
                maxBackupsPerDimension = clamp(maxBackupsPerDimension - 5, 1, 500);
                break;
            case ID_MAX_COUNT_MINUS1:
                maxBackupsPerDimension = clamp(maxBackupsPerDimension - 1, 1, 500);
                break;
            case ID_MAX_COUNT_PLUS1:
                maxBackupsPerDimension = clamp(maxBackupsPerDimension + 1, 1, 500);
                break;
            case ID_MAX_COUNT_PLUS5:
                maxBackupsPerDimension = clamp(maxBackupsPerDimension + 5, 1, 500);
                break;
            case ID_MAX_MB_MINUS:
                maxStorageMBPerDimension = clamp(maxStorageMBPerDimension - 128, 64, 65536);
                break;
            case ID_MAX_MB_PLUS:
                maxStorageMBPerDimension = clamp(maxStorageMBPerDimension + 128, 64, 65536);
                break;
            case ID_TOGGLE_PROTECT_MANUAL:
                protectManualBackups = !protectManualBackups;
                break;
            case ID_TOGGLE_ONLY_ONLINE:
                backupOnlyWhenPlayersOnline = !backupOnlyWhenPlayersOnline;
                break;
            case ID_TOGGLE_NOTIFY_CHAT:
                notifyInChat = !notifyInChat;
                break;
            case ID_SAVE:
                String prefix = notifyPrefixField != null ? notifyPrefixField.getText().trim() : notifyPrefix;
                if (prefix.isEmpty()) {
                    prefix = AutoBackupConfig.DEFAULT_NOTIFY_PREFIX;
                }
                String msg = notifyMessageField != null ? notifyMessageField.getText().trim() : notifyMessage;
                if (msg.isEmpty()) {
                    msg = AutoBackupConfig.DEFAULT_NOTIFY_MESSAGE;
                }
                AutoBackupConfig next = new AutoBackupConfig(
                        enabled,
                        intervalMinutes,
                        maxBackupsPerDimension,
                        maxStorageMBPerDimension,
                        protectManualBackups,
                        backupOnlyWhenPlayersOnline,
                        notifyInChat,
                        prefix,
                        msg);
                NetworkHandler.INSTANCE.sendToServer(new C2SUpdateAutoConfigPacket(next));
                mc.displayGuiScreen(parentPanel);
                return;
            case ID_BACK:
                mc.displayGuiScreen(parentPanel);
                return;
            default:
                return;
        }
        refreshLabels();
    }

    @Override
    protected void keyTyped(char typedChar, int keyCode) {
        if (notifyPrefixField != null && notifyPrefixField.textboxKeyTyped(typedChar, keyCode)) {
            notifyPrefix = notifyPrefixField.getText();
            return;
        }
        if (notifyMessageField != null && notifyMessageField.textboxKeyTyped(typedChar, keyCode)) {
            notifyMessage = notifyMessageField.getText();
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
        if (notifyPrefixField != null) {
            notifyPrefixField.mouseClicked(mouseX, mouseY, mouseButton);
        }
        if (notifyMessageField != null) {
            notifyMessageField.mouseClicked(mouseX, mouseY, mouseButton);
        }
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        drawDefaultBackground();

        int centerX = width / 2;
        int labelX = Math.max(12, centerX - 165);
        int startY = 26;
        int rowStep = 21;

        GuiTheme.drawHeaderBar(width, 24);
        int cardW = Math.min(392, width - 16);
        GuiTheme.drawPanelBox(centerX - cardW / 2, 23, cardW, rowStep * 8 + 26);

        drawCenteredString(fontRendererObj, ClientI18n.format("easyrollback.gui.auto.title"), centerX, 8, 0xFFFFFF);

        drawString(fontRendererObj, ClientI18n.format("easyrollback.gui.auto.enabled_label"), labelX, startY + 5, 0xE0E0E0);
        drawString(fontRendererObj, ClientI18n.format("easyrollback.gui.auto.interval_label", Integer.valueOf(intervalMinutes)), labelX, startY + rowStep + 5, 0xE0E0E0);
        drawString(fontRendererObj, ClientI18n.format("easyrollback.gui.auto.max_count_label", Integer.valueOf(maxBackupsPerDimension)), labelX, startY + rowStep * 2 + 5, 0xE0E0E0);
        drawString(fontRendererObj, ClientI18n.format("easyrollback.gui.auto.max_mb_label", Integer.valueOf(maxStorageMBPerDimension)), labelX, startY + rowStep * 3 + 5, 0xE0E0E0);
        drawString(fontRendererObj, ClientI18n.format("easyrollback.gui.auto.protect_label"), labelX, startY + rowStep * 4 + 5, 0xE0E0E0);
        drawString(fontRendererObj, ClientI18n.format("easyrollback.gui.auto.online_label"), labelX, startY + rowStep * 5 + 5, 0xE0E0E0);
        drawString(fontRendererObj, ClientI18n.format("easyrollback.gui.auto.notify_label"), labelX, startY + rowStep * 6 + 5, 0xE0E0E0);
        drawString(fontRendererObj, ClientI18n.format("easyrollback.gui.auto.notify_text_label"), labelX, startY + rowStep * 7 + 5, 0xE0E0E0);

        if (notifyPrefixField != null) {
            notifyPrefixField.drawTextBox();
        }
        if (notifyMessageField != null) {
            notifyMessageField.drawTextBox();
        }

        if (!loadedFromServer) {
            drawCenteredString(fontRendererObj, ClientI18n.format("easyrollback.gui.auto.syncing"), centerX, height - 38, 0xFFFFAA);
        }

        super.drawScreen(mouseX, mouseY, partialTicks);
    }

    @Override
    public boolean doesGuiPauseGame() {
        return false;
    }

    private static int clamp(int value, int min, int max) {
        if (value < min) {
            return min;
        }
        return Math.min(value, max);
    }
}
