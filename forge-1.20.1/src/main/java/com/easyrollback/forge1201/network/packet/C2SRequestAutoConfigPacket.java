package com.easyrollback.forge1201.network.packet;

import com.easyrollback.forge1201.config.EasyRollbackConfig;
import com.easyrollback.forge1201.network.NetworkHandler;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

public class C2SRequestAutoConfigPacket {

    public C2SRequestAutoConfigPacket() {
    }

    public static void encode(C2SRequestAutoConfigPacket msg, FriendlyByteBuf buf) {
    }

    public static C2SRequestAutoConfigPacket decode(FriendlyByteBuf buf) {
        return new C2SRequestAutoConfigPacket();
    }

    public static void handle(C2SRequestAutoConfigPacket msg, Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context c = ctx.get();
        ServerPlayer player = c.getSender();
        if (player != null) {
            NetworkHandler.sendToPlayer(new S2CAutoConfigPacket(EasyRollbackConfig.get()), player);
        }
        c.setPacketHandled(true);
    }
}
