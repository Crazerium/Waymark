package com.crazerium.waymark.client.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import com.crazerium.waymark.client.QuestState;
import com.crazerium.waymark.quest.QuestShape;

class QuestStyleMenuTest {

    @Test
    void acceptsSixDigitRgbWithoutTruncatingPastedValues() {
        assertEquals(0, QuestStyleMenu.parseColor("#000000"));
        assertEquals(0xFFFFFF, QuestStyleMenu.parseColor(" ffffff "));
        assertEquals(0x0033DD, QuestStyleMenu.parseColor("#0033dD"));
        for (String invalid : new String[] { "", "#123", "1234", "##123456", "#FF0055AA", "0x000000", "red" })
            assertEquals(-1, QuestStyleMenu.parseColor(invalid));
    }

    @Test
    void cornersAreFreeExceptForVisibleStatusBadges() {
        assertFalse(MapArt.hit(QuestShape.DIAMOND, QuestState.AVAILABLE, 11, 6, 6));
        assertTrue(MapArt.hit(QuestShape.DIAMOND, QuestState.CLAIMABLE, 11, 6, 6));
        assertFalse(MapArt.hit(QuestShape.DIAMOND, QuestState.CLAIMABLE, 11, -6, -6));
        assertFalse(MapArt.hit(QuestShape.DIAMOND, QuestState.COMPLETED, 35, 29, 29));
        assertTrue(MapArt.hit(QuestShape.DIAMOND, QuestState.COMPLETED, 35, 19, 19));
    }
}
