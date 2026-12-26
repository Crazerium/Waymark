package com.crazerium.waymark.network;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

import com.crazerium.waymark.client.QuestTracker;

import cpw.mods.fml.common.network.simpleimpl.IMessage;
import cpw.mods.fml.common.network.simpleimpl.IMessageHandler;
import cpw.mods.fml.common.network.simpleimpl.MessageContext;
import io.netty.buffer.ByteBuf;

/** A read-only ME snapshot, separate from actual task progress and amounts submitted. */
public final class MessageHudStock implements IMessage {

    public static final int LIMIT = 1024;
    private Map<Long, Long> stock;

    public MessageHudStock() {}

    public MessageHudStock(Map<Long, Long> stock) {
        if (stock.size() > LIMIT) throw new IllegalArgumentException("Too many stock entries");
        this.stock = new HashMap<>(stock);
    }

    public Map<Long, Long> stock() {
        return Collections.unmodifiableMap(stock);
    }

    @Override
    public void toBytes(ByteBuf buf) {
        buf.writeShort(stock.size());
        for (Map.Entry<Long, Long> entry : stock.entrySet()) {
            buf.writeLong(entry.getKey());
            buf.writeLong(entry.getValue());
        }
    }

    @Override
    public void fromBytes(ByteBuf buf) {
        int count = buf.readUnsignedShort();
        if (count > LIMIT || buf.readableBytes() != count * 16) throw new IllegalArgumentException("Bad HUD stock");
        stock = new HashMap<>();
        for (int i = 0; i < count; i++) stock.put(buf.readLong(), buf.readLong());
    }

    public static class Handler implements IMessageHandler<MessageHudStock, IMessage> {

        @Override
        public IMessage onMessage(MessageHudStock message, MessageContext ctx) {
            QuestTracker.receive(message.stock());
            return null;
        }
    }
}
