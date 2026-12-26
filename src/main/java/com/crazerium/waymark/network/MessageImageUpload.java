package com.crazerium.waymark.network;

import java.util.ArrayList;
import java.util.List;

import com.crazerium.waymark.client.ClientImages;
import com.crazerium.waymark.server.ServerImages;

import cpw.mods.fml.common.network.ByteBufUtils;
import cpw.mods.fml.common.network.simpleimpl.IMessage;
import cpw.mods.fml.common.network.simpleimpl.IMessageHandler;
import cpw.mods.fml.common.network.simpleimpl.MessageContext;
import io.netty.buffer.ByteBuf;

/** One part of a PNG an operator uploads to the quest book gallery. */
public class MessageImageUpload implements IMessage {

    private String name;
    private int part, total, requestId;
    private byte[] data;

    public MessageImageUpload() {}

    private MessageImageUpload(String name, int part, int total, byte[] data) {
        this.name = name;
        this.part = part;
        this.total = total;
        this.data = data;
    }

    public static List<MessageImageUpload> split(String name, byte[] bytes) {
        return split(name, bytes, 0);
    }

    public static List<MessageImageUpload> split(String name, byte[] bytes, int requestId) {
        List<MessageImageUpload> parts = new ArrayList<>();
        int size = MessageBlob.PART_SIZE;
        int total = Math.max(1, (bytes.length + size - 1) / size);
        for (int i = 0; i < total; i++) {
            int from = i * size;
            byte[] chunk = new byte[Math.max(0, Math.min(size, bytes.length - from))];
            System.arraycopy(bytes, from, chunk, 0, chunk.length);
            parts.add(new MessageImageUpload(name, i, total, chunk));
        }
        parts.get(parts.size() - 1).requestId = requestId;
        return parts;
    }

    @Override
    public void toBytes(ByteBuf buf) {
        ByteBufUtils.writeUTF8String(buf, name);
        buf.writeInt(part);
        buf.writeInt(total);
        buf.writeInt(data.length);
        buf.writeBytes(data);
        if (requestId != 0) buf.writeInt(requestId);
    }

    @Override
    public void fromBytes(ByteBuf buf) {
        name = ByteBufUtils.readUTF8String(buf);
        part = buf.readInt();
        total = buf.readInt();
        int length = buf.readInt();
        // Never trust a length from the network more than one part can hold.
        data = new byte[Math.max(0, Math.min(length, MessageBlob.PART_SIZE))];
        buf.readBytes(data);
        requestId = buf.readableBytes() == 4 ? buf.readInt() : 0;
    }

    public static class Handler implements IMessageHandler<MessageImageUpload, IMessage> {

        @Override
        public IMessage onMessage(MessageImageUpload message, MessageContext ctx) {
            String saved = ServerImages.receiveUpload(
                ctx.getServerHandler().playerEntity,
                message.name,
                message.part,
                message.total,
                message.data);
            return message.requestId == 0 ? null : new Result(message.requestId, saved);
        }
    }

    /** A reply to the uploader only. The server may have renamed the file to avoid a collision. */
    public static class Result implements IMessage {

        private int requestId;
        private String name;

        public Result() {}

        Result(int requestId, String name) {
            this.requestId = requestId;
            this.name = name == null ? "" : name;
        }

        @Override
        public void toBytes(ByteBuf buf) {
            buf.writeInt(requestId);
            ByteBufUtils.writeUTF8String(buf, name);
        }

        @Override
        public void fromBytes(ByteBuf buf) {
            requestId = buf.readInt();
            name = ByteBufUtils.readUTF8String(buf);
        }
    }

    public static class ResultHandler implements IMessageHandler<Result, IMessage> {

        @Override
        public IMessage onMessage(Result message, MessageContext ctx) {
            ClientImages.uploadFinished(message.requestId, message.name);
            return null;
        }
    }
}
