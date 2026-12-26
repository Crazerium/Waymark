package com.crazerium.waymark.network;

import com.crazerium.waymark.server.ServerProgress;

import cpw.mods.fml.common.network.simpleimpl.IMessage;
import cpw.mods.fml.common.network.simpleimpl.IMessageHandler;
import cpw.mods.fml.common.network.simpleimpl.MessageContext;
import io.netty.buffer.ByteBuf;

/** Subscribe to stock numbers for personal pins. Never forces a network scan. */
public final class MessageTrackedQuests implements IMessage {

    public static final int LIMIT = 6;
    private long[] ids;

    public MessageTrackedQuests() {}

    public MessageTrackedQuests(long[] ids) {
        if (ids.length > LIMIT) throw new IllegalArgumentException("Too many tracked quests");
        this.ids = ids.clone();
    }

    public long[] ids() {
        return ids.clone();
    }

    @Override
    public void toBytes(ByteBuf buf) {
        buf.writeByte(ids.length);
        for (long id : ids) buf.writeLong(id);
    }

    @Override
    public void fromBytes(ByteBuf buf) {
        int count = buf.readUnsignedByte();
        if (count > LIMIT || buf.readableBytes() != count * 8) throw new IllegalArgumentException("Bad tracking list");
        ids = new long[count];
        for (int i = 0; i < count; i++) ids[i] = buf.readLong();
    }

    public static class Handler implements IMessageHandler<MessageTrackedQuests, IMessage> {

        @Override
        public IMessage onMessage(MessageTrackedQuests message, MessageContext ctx) {
            ServerProgress.watch(ctx.getServerHandler().playerEntity.getUniqueID(), message.ids());
            return null;
        }
    }
}
