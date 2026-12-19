package org.cqutosp.hydros

import org.cqutosp.hydros.ui.screens.homeDisplayName
import org.cqutosp.hydros.ui.tabPosition
import org.junit.Assert.assertEquals
import org.junit.Test

class InteractionTest {
    @Test fun csvKeepsQuotedFieldsAndTreatsFormulasAsText() {
        assertEquals("\"a,\"\"b\"", org.cqutosp.hydros.ui.screens.csvCell("a,\"b"))
        assertEquals("\"'=1+2\"", org.cqutosp.hydros.ui.screens.csvCell("=1+2"))
    }
    @Test fun categoriesIgnoreRechargeAndOtherMonths() {
        val month = java.time.YearMonth.of(2026, 5)
        val item = org.cqutosp.hydros.ui.state.BillUi("1","洗浴","楼层",
            org.cqutosp.hydros.ui.state.DeviceCategory.SHOWER, 1000, month.atDay(1).atStartOfDay(), "")
        val report = org.cqutosp.hydros.ui.state.WaterUsageReport.of(
            listOf(item, item.copy(recharge = true), item.copy(time = item.time.minusDays(1))), month, null)
        assertEquals(1, report.categories.values.sum())
    }

    @Test fun greetingOmitsMissingNames() {
        listOf("未提供姓名", " 未提供姓名同学 ", "—", "  ").forEach {
            assertEquals("", homeDisplayName(it))
        }
        assertEquals("小林", homeDisplayName(" 小林同学 "))
    }

    @Test fun lensTracksFingerAndStopsAtEdges() {
        assertEquals(0f, tabPosition(-20f, 400f, 4), 0.001f)
        assertEquals(1.5f, tabPosition(200f, 400f, 4), 0.001f)
        assertEquals(3f, tabPosition(480f, 400f, 4), 0.001f)
    }
}
