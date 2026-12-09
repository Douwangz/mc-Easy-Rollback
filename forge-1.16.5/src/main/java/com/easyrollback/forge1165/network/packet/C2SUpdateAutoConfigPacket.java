package com.easyrollback.forge1165.network.packet;

import com.easyrollback.core.config.AutoBackupConfig;
import com.easyrollback.core.i18n.LangText;
import com.easyrollback.core.model.RollbackResult;
import com.easyrollback.forge1165.config.EasyRollbackConfig;
import com.easyrollback.forge1165.network.NetworkHandler;
import com.easyrollback.forge1165.rollback.PermissionManager;
import java.util.function.Supplier;
import net.minecraft.entity.player.ServerPlayerEntity;
import net.minecraft.network.PacketBuffer;
import net.minecraftforge.fml.network.NetworkEvent;

public class C2SUpdateAutoConfigPacket {

    private final AutoBackupConfig config;

    public C2SUpdateAutoConfigPacket(AutoBackupConfig config) {
        this.config = config != null ? config : AutoBackupConfig.defaults();
    }

    public static void encode(C2SUpdateAutoConfigPacket msg, PacketBuffer buf) {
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

    public static C2SUpdateAutoConfigPacket decode(PacketBuffer buf) {
        return new C2SUpdateAutoConfigPacket(new AutoBackupConfig(
                buf.readBoolean(), buf.readInt(), buf.readInt(), buf.readInt(),
                buf.readBoolean(), buf.readBoolean(), buf.readBoolean(),
                buf.readUtf(32767), buf.readUtf(32767)));
    }

    public static void handle(C2SUpdateAutoConfigPacket msg, Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context c = ctx.get();
        c.enqueueWork(() -> {
            ServerPlayerEntity player = c.getSender();
            if (player == null) {
                return;
            }
            if (!PermissionManager.hasBackupPermission(player)) {
                NetworkHandler.sendToPlayer(
                        new S2CRollbackResultPacket(RollbackResult.fail(
                                LangText.of("easyrollback.err.no_permission"))),
                        player);
                return;
            }
            AutoBackupConfig saved = EasyRollbackConfig.updateAndSave(msg.config);
            NetworkHandler.sendToPlayer(new S2CAutoConfigPacket(saved), player);
            String stateMsg = LangText.of(saved.isEnabled()
                    ? "easyrollback.ok.config_state_on"
                    : "easyrollback.ok.config_state_off");
            NetworkHandler.sendToPlayer(
                    new S2CRollbackResultPacket(RollbackResult.ok(
                            LangText.of(
                                    "easyrollback.ok.config_saved",
                                    stateMsg,
                                    Integer.valueOf(saved.getIntervalMinutes()),
                                    Integer.valueOf(saved.getMaxBackupsPerDimension()),
                                    Integer.valueOf(saved.getMaxStorageMBPerDimension())),
                            0)),
                    player);
        });
        c.setPacketHandled(true);
    }
}
