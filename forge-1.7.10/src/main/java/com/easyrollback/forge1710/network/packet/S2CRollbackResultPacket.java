package com.easyrollback.forge1710.network.packet;

import com.easyrollback.core.model.RollbackResult;
import com.easyrollback.forge1710.EasyRollbackMod;
import cpw.mods.fml.common.network.ByteBufUtils;
import cpw.mods.fml.common.network.simpleimpl.IMessage;
import cpw.mods.fml.common.network.simpleimpl.IMessageHandler;
import cpw.mods.fml.common.network.simpleimpl.MessageContext;
import io.netty.buffer.ByteBuf;

/**
 * Server -> Client notification carrying the outcome of a rollback request.
 */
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

    public RollbackResult toResult() {
        return new RollbackResult(success, message, affectedChunks);
    }

    public static class Handler implements IMessageHandler<S2CRollbackResultPacket, IMessage> {

        @Override
        public IMessage onMessage(S2CRollbackResultPacket message, MessageContext ctx) {
            EasyRollbackMod.proxy.handleRollbackResultOnClient(message.toResult());
            return null;
        }
    }
}
