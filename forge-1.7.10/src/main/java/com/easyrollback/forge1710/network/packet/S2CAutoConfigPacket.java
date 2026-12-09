package com.easyrollback.forge1710.network.packet;

import com.easyrollback.core.config.AutoBackupConfig;
import com.easyrollback.forge1710.EasyRollbackMod;
import cpw.mods.fml.common.network.ByteBufUtils;
import cpw.mods.fml.common.network.simpleimpl.IMessage;
import cpw.mods.fml.common.network.simpleimpl.IMessageHandler;
import cpw.mods.fml.common.network.simpleimpl.MessageContext;
import io.netty.buffer.ByteBuf;

/**
 * Server -> Client response carrying current {@link AutoBackupConfig}.
 */
public class S2CAutoConfigPacket implements IMessage {

    private AutoBackupConfig config = AutoBackupConfig.defaults();

    public S2CAutoConfigPacket() {
    }

    public S2CAutoConfigPacket(AutoBackupConfig config) {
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

    public static class Handler implements IMessageHandler<S2CAutoConfigPacket, IMessage> {

        @Override
        public IMessage onMessage(S2CAutoConfigPacket message, MessageContext ctx) {
            EasyRollbackMod.proxy.handleAutoConfigOnClient(message.config);
            return null;
        }
    }
}
