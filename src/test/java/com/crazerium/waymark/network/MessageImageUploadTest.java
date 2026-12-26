package com.crazerium.waymark.network;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;

import org.junit.jupiter.api.Test;

import cpw.mods.fml.common.network.ByteBufUtils;
import cpw.mods.fml.common.network.simpleimpl.IMessage;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;

class MessageImageUploadTest {

    private static ByteBuf roundTrip(IMessage message, IMessage decoded) {
        ByteBuf buffer = Unpooled.buffer();
        message.toBytes(buffer);
        decoded.fromBytes(buffer);
        assertEquals(0, buffer.readableBytes());
        buffer.clear();
        decoded.toBytes(buffer);
        return buffer;
    }

    @Test
    void onlyFinalPartRequestsAnUploadReceipt() {
        List<MessageImageUpload> parts = MessageImageUpload.split("sky.png", new byte[MessageBlob.PART_SIZE + 5], 37);
        assertEquals(2, parts.size());
        for (int i = 0; i < parts.size(); i++) {
            ByteBuf buffer = roundTrip(parts.get(i), new MessageImageUpload());
            try {
                assertEquals("sky.png", ByteBufUtils.readUTF8String(buffer));
                assertEquals(i, buffer.readInt());
                assertEquals(2, buffer.readInt());
                int size = buffer.readInt();
                assertEquals(i == 0 ? MessageBlob.PART_SIZE : 5, size);
                buffer.skipBytes(size);
                if (i == 1) assertEquals(37, buffer.readInt());
                assertEquals(0, buffer.readableBytes());
            } finally {
                buffer.release();
            }
        }
    }

    @Test
    void receiptReturnsExactAssignedNameOrFailure() {
        for (String saved : new String[] { "sky_2.png", null }) {
            ByteBuf buffer = roundTrip(new MessageImageUpload.Result(37, saved), new MessageImageUpload.Result());
            try {
                assertEquals(37, buffer.readInt());
                assertEquals(saved == null ? "" : saved, ByteBufUtils.readUTF8String(buffer));
                assertEquals(0, buffer.readableBytes());
            } finally {
                buffer.release();
            }
        }
    }
}
