package com.easyrollback.forge1165.network.packet;

import com.easyrollback.forge1165.config.EasyRollbackConfig;
import com.easyrollback.forge1165.network.NetworkHandler;
import java.util.function.Supplier;
import net.minecraft.entity.player.ServerPlayerEntity;
import net.minecraft.network.PacketBuffer;
import net.minecraftforge.fml.network.NetworkEvent;

public class C2SRequestAutoConfigPacket {

    public C2SRequestAutoConfigPacket() {
    }

    public static void encode(C2SRequestAutoConfigPacket msg, PacketBuffer buf) {
    }

    public static C2SRequestAutoConfigPacket decode(PacketBuffer buf) {
        return new C2SRequestAutoConfigPacket();
    }

    public static void handle(C2SRequestAutoConfigPacket msg, Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context c = ctx.get();
        c.enqueueWork(() -> {
            ServerPlayerEntity player = c.getSender();
            if (player != null) {
                NetworkHandler.sendToPlayer(new S2CAutoConfigPacket(EasyRollbackConfig.get()), player);
            }
        });
        c.setPacketHandled(true);
    }
}
