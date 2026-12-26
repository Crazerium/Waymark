package com.crazerium.waymark.client.gui;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;

import org.junit.jupiter.api.Test;

class QuestItemPanelTest {

    @Test
    void clearingFocusIsSafeBeforeFirstLayoutAndDuringEarlyClose() {
        QuestItemPanel panel = new QuestItemPanel();
        assertDoesNotThrow(panel::blur);
        assertDoesNotThrow(panel::blur);
    }
}
