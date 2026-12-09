package com.easyrollback.forge1165.network.packet;

import com.easyrollback.core.config.AutoBackupConfig;
import com.easyrollback.forge1165.client.ClientPacketHandlers;
import java.util.function.Supplier;
import net.minecraft.network.PacketBuffer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.fml.network.NetworkEvent;

public class S2CAutoConfigPacket {

    private final AutoBackupConfig config;

    public S2CAutoConfigPacket(AutoBackupConfig config) {
        this.config = config != null ? config : AutoBackupConfig.defaults();
    }

    public static void encode(S2CAutoConfigPacket msg, PacketBuffer buf) {
        AutoBackupConfig cfg = msg.config;
        buf.writeBoolean(cfg.isEnabled());
        buf.writeInt(cfg.getIntervalMinutes());
        buf.writeInt(cfg.getMaxBackupsPerDimension());
        buf.writeInt(cfg.getMaxStorageMBPerDimension());
        buf.writeBoolean(cfg.isProtectManualBackups());
        buf.writeBoolean(cfg.isBackupOnlyWhenPlayersOnline());
        buf.writeBoolean(cfg.isNotifyInChat());
        buf.writeUtf(cfg.getNotifyPrefix(), 32767);
        buf.writeUtf(cfg.getNotifyMessage(), 32767);
    }

    public static S2CAutoConfigPacket decode(PacketBuffer buf) {
        return new S2CAutoConfigPacket(new AutoBackupConfig(
                buf.readBoolean(), buf.readInt(), buf.readInt(), buf.readInt(),
                buf.readBoolean(), buf.readBoolean(), buf.readBoolean(),
                buf.readUtf(32767), buf.readUtf(32767)));
    }

    public static void handle(S2CAutoConfigPacket msg, Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context c = ctx.get();
        c.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(
                Dist.CLIENT,
                () -> () -> ClientPacketHandlers.handleAutoConfig(msg.config)));
        c.setPacketHandled(true);
    }
}
