package com.easyrollback.forge1122.network.packet;

import com.easyrollback.core.model.RollbackResult;
import com.easyrollback.forge1122.EasyRollbackMod;
import io.netty.buffer.ByteBuf;
import net.minecraftforge.fml.common.network.ByteBufUtils;
import net.minecraftforge.fml.common.network.simpleimpl.IMessage;
import net.minecraftforge.fml.common.network.simpleimpl.IMessageHandler;
import net.minecraftforge.fml.common.network.simpleimpl.MessageContext;

public class S2CRollbackResultPacket implements IMessage {

    private boolean success;
    private String message = "";
    private int affectedChunks;

    public S2CRollbackResultPacket() {
    }

    public S2CRollbackResultPacket(RollbackResult result) {
        if (result != null) {
            this.success = result.isSuccess();
            this.message = result.getMessage();
            this.affectedChunks = result.getAffectedChunks();
        }
    }

    @Override
    public void fromBytes(ByteBuf buf) {
        this.success = buf.readBoolean();
        this.message = ByteBufUtils.readUTF8String(buf);
        this.affectedChunks = buf.readInt();
    }

    @Override
    public void toBytes(ByteBuf buf) {
        buf.writeBoolean(success);
        ByteBufUtils.writeUTF8String(buf, message);
        buf.writeInt(affectedChunks);
    }

    public static class Handler implements IMessageHandler<S2CRollbackResultPacket, IMessage> {

        @Override
        public IMessage onMessage(S2CRollbackResultPacket msg, MessageContext ctx) {
            RollbackResult res = msg.success
                    ? RollbackResult.ok(msg.message, msg.affectedChunks)
                    : RollbackResult.fail(msg.message);
            EasyRollbackMod.proxy.handleRollbackResultOnClient(res);
            return null;
        }
    }
}
