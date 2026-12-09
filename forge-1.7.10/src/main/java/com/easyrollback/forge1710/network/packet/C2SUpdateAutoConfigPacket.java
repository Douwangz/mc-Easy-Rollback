package com.easyrollback.forge1710.network.packet;

import com.easyrollback.core.config.AutoBackupConfig;
import com.easyrollback.core.i18n.LangText;
import com.easyrollback.core.model.RollbackResult;
import com.easyrollback.forge1710.config.EasyRollbackConfig;
import com.easyrollback.forge1710.network.MainThreadScheduler;
import com.easyrollback.forge1710.network.NetworkHandler;
import com.easyrollback.forge1710.rollback.PermissionManager;
import cpw.mods.fml.common.network.ByteBufUtils;
import cpw.mods.fml.common.network.simpleimpl.IMessage;
import cpw.mods.fml.common.network.simpleimpl.IMessageHandler;
import cpw.mods.fml.common.network.simpleimpl.MessageContext;
import io.netty.buffer.ByteBuf;
import net.minecraft.entity.player.EntityPlayerMP;

/**
 * Client -> Server request to update and persist {@link AutoBackupConfig}.
 */
public class C2SUpdateAutoConfigPacket implements IMessage {

    private AutoBackupConfig config = AutoBackupConfig.defaults();

    public C2SUpdateAutoConfigPacket() {
    }

    public C2SUpdateAutoConfigPacket(AutoBackupConfig config) {
        this.config = config != null ? config : AutoBackupConfig.defaults();
    }

    @Override
    public void fromBytes(ByteBuf buf) {
        boolean enabled = buf.readBoolean();
        int intervalMinutes = buf.readInt();
        int maxBackups = buf.readInt();
        int maxStorageMB = buf.readInt();
        boolean protectManual = buf.readBoolean();
        boolean onlyOnline = buf.readBoolean();
        boolean notifyInChat = buf.readBoolean();
        String notifyPrefix = ByteBufUtils.readUTF8String(buf);
        String notifyMessage = ByteBufUtils.readUTF8String(buf);
        this.config = new AutoBackupConfig(
                enabled,
                intervalMinutes,
                maxBackups,
                maxStorageMB,
                protectManual,
                onlyOnline,
                notifyInChat,
                notifyPrefix,
                notifyMessage);
    }

    @Override
    public void toBytes(ByteBuf buf) {
        buf.writeBoolean(config.isEnabled());
        buf.writeInt(config.getIntervalMinutes());
        buf.writeInt(config.getMaxBackupsPerDimension());
        buf.writeInt(config.getMaxStorageMBPerDimension());
        buf.writeBoolean(config.isProtectManualBackups());
        buf.writeBoolean(config.isBackupOnlyWhenPlayersOnline());
        buf.writeBoolean(config.isNotifyInChat());
        ByteBufUtils.writeUTF8String(buf, config.getNotifyPrefix());
        ByteBufUtils.writeUTF8String(buf, config.getNotifyMessage());
    }

    public static class Handler implements IMessageHandler<C2SUpdateAutoConfigPacket, IMessage> {

        @Override
        public IMessage onMessage(final C2SUpdateAutoConfigPacket message, final MessageContext ctx) {
            final EntityPlayerMP player = ctx.getServerHandler().playerEntity;
            MainThreadScheduler.scheduleServer(new Runnable() {
                @Override
                public void run() {
                    if (player == null) {
                        return;
                    }
                    if (!PermissionManager.hasBackupPermission(player)) {
                        NetworkHandler.INSTANCE.sendTo(
                                new S2CRollbackResultPacket(RollbackResult.fail(
                                        LangText.of("easyrollback.err.no_permission"))),
                                player);
                        return;
                    }
                    AutoBackupConfig saved = EasyRollbackConfig.updateAndSave(message.config);
                    NetworkHandler.INSTANCE.sendTo(new S2CAutoConfigPacket(saved), player);
                    String stateMsg = LangText.of(saved.isEnabled()
                            ? "easyrollback.ok.config_state_on"
                            : "easyrollback.ok.config_state_off");
                    NetworkHandler.INSTANCE.sendTo(
                            new S2CRollbackResultPacket(RollbackResult.ok(
                                    LangText.of(
                                            "easyrollback.ok.config_saved",
                                            stateMsg,
                                            Integer.valueOf(saved.getIntervalMinutes()),
                                            Integer.valueOf(saved.getMaxBackupsPerDimension()),
                                            Integer.valueOf(saved.getMaxStorageMBPerDimension())),
                                    0)),
                            player);
                }
            });
            return null;
        }
    }
}
