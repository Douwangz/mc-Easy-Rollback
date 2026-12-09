package com.easyrollback.forge1201.network.packet;

import com.easyrollback.core.model.RollbackResult;
import com.easyrollback.forge1201.client.ClientPacketHandlers;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

public class S2CRollbackResultPacket {

    private final RollbackResult result;

    public S2CRollbackResultPacket(RollbackResult result) {
        this.result = result;
    }

    public static void encode(S2CRollbackResultPacket msg, FriendlyByteBuf buf) {
        buf.writeBoolean(msg.result != null && msg.result.isSuccess());
        buf.writeUtf(msg.result != null ? msg.result.getMessage() : "", 32767);
        buf.writeInt(msg.result != null ? msg.result.getAffectedChunks() : 0);
    }

    public static S2CRollbackResultPacket decode(FriendlyByteBuf buf) {
        boolean success = buf.readBoolean();
        String message = buf.readUtf(32767);
        int chunks = buf.readInt();
        return new S2CRollbackResultPacket(success
                ? RollbackResult.ok(message, chunks)
                : RollbackResult.fail(message));
    }

    public static void handle(S2CRollbackResultPacket msg, Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context c = ctx.get();
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientPacketHandlers.handleRollbackResult(msg.result));
        c.setPacketHandled(true);
    }
}
