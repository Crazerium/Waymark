package com.crazerium.waymark.network;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Collections;
import java.util.Map;

import org.junit.jupiter.api.Test;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;

class MessageHudTest {

    @Test
    void subscriptionRoundTripsFullWidthIdsAndUnsubscribe() {
        ByteBuf buffer = Unpooled.buffer();
        try {
            for (long[] ids : new long[][] { { -1, Long.MIN_VALUE, Long.MAX_VALUE }, {} }) {
                new MessageTrackedQuests(ids).toBytes(buffer);
                MessageTrackedQuests message = new MessageTrackedQuests();
                message.fromBytes(buffer);
                assertArrayEquals(ids, message.ids());
                assertEquals(0, buffer.readableBytes());
            }
        } finally {
            buffer.release();
        }
    }

    @Test
    void stockPreservesLargeQuantitiesAndCannotBeModified() {
        ByteBuf buffer = Unpooled.buffer();
        try {
            Map<Long, Long> stock = Collections.singletonMap(-83L, Long.MAX_VALUE);
            new MessageHudStock(stock).toBytes(buffer);
            MessageHudStock decoded = new MessageHudStock();
            decoded.fromBytes(buffer);
            assertEquals(stock, decoded.stock());
            assertEquals(0, buffer.readableBytes());
            assertThrows(
                UnsupportedOperationException.class,
                () -> decoded.stock()
                    .clear());
        } finally {
            buffer.release();
        }
    }

    @Test
    void rejectsOversizedOrTruncatedPackets() {
        ByteBuf buffer = Unpooled.buffer();
        try {
            int count = MessageTrackedQuests.LIMIT + 1;
            buffer.writeByte(count)
                .writeZero(count * 8);
            assertThrows(IllegalArgumentException.class, () -> new MessageTrackedQuests().fromBytes(buffer));
            buffer.clear()
                .writeByte(2)
                .writeLong(1);
            assertThrows(IllegalArgumentException.class, () -> new MessageTrackedQuests().fromBytes(buffer));
            buffer.clear()
                .writeShort(MessageHudStock.LIMIT + 1)
                .writeZero((MessageHudStock.LIMIT + 1) * 16);
            assertThrows(IllegalArgumentException.class, () -> new MessageHudStock().fromBytes(buffer));
            buffer.clear()
                .writeShort(1)
                .writeLong(1);
            assertThrows(IllegalArgumentException.class, () -> new MessageHudStock().fromBytes(buffer));
        } finally {
            buffer.release();
        }
    }
}
