package org.cqutosp.hydros

import java.time.LocalDateTime
import kotlinx.serialization.json.Json
import org.cqutosp.hydros.data.storage.FeedbackSettings
import org.cqutosp.hydros.ui.state.*
import org.junit.Assert.*
import org.junit.Test

class WaterReceiptTest {
    private val device = DeviceUi("1", "热水", "一楼", DeviceCategory.SHOWER, depositMilli = 7000)
    private val session = SessionUi(device, "owner", startedAt = 1000L, endedAt = 62000L, orderNo = "A")
    private val bill = BillUi("1", "热水", "一楼", device.category, 420, LocalDateTime.now(), "",
        orderNo = "A", waterMilliLiters = 1200)
    @Test fun exactMatch() {
        val receipt = requireNotNull(WaterReceipt.from(bill, session))
        assertEquals(61L, receipt.seconds)
        assertEquals(700L, receipt.deposit)
        assertNull(WaterReceipt.from(bill, session.copy(endedAt = 0))?.end)
    }
    @Test fun mismatchedOrdersCannotShareTimes() {
        assertNull(WaterReceipt.from(bill, session.copy(orderNo = "B")))
        assertNull(WaterReceipt.from(bill, session.copy(orderNo = "")))
        assertNull(WaterReceipt.from(bill.copy(recharge = true), session))
    }
    @Test fun perLiterUsesMilliUnits() {
        assertEquals("¥0.350", bill.averageCostPerLiter())
        assertNull(bill.copy(waterMilliLiters = null).averageCostPerLiter())
        assertNull(bill.copy(waterMilliLiters = 0).averageCostPerLiter())
        assertNull(bill.copy(amountMilli = null).averageCostPerLiter())
    }
    @Test fun defaultOnForOldSettings() {
        assertTrue(Json.decodeFromString<FeedbackSettings>("{}").keepWaterScreenOn)
        assertFalse(Json.decodeFromString<FeedbackSettings>("""{"keepWaterScreenOn":false}""").keepWaterScreenOn)
    }
}
