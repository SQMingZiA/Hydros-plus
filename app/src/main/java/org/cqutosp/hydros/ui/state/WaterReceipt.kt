package org.cqutosp.hydros.ui.state

import java.math.BigDecimal
import java.math.RoundingMode

/** Only copy display fields from a positively matched session. */
data class WaterReceipt(
    val id: String, val device: String, val location: String, val start: Long,
    val end: Long?, val deposit: Long?, val category: DeviceCategory,
) {
    val seconds: Long? get() = end?.let { (it - start) / 1000 }?.takeIf { it > 0 }

    companion object {
        fun from(bill: BillUi, session: SessionUi): WaterReceipt? {
            if (bill.recharge || session.orderNo.isBlank() ||
                (bill.id != session.orderNo && bill.orderNo != session.orderNo)) return null
            val device = session.device
            return WaterReceipt(bill.id, device.name, device.location, session.startedAt,
                session.endedAt?.takeIf { it >= session.startedAt }, device.depositCents, device.category)
        }
    }
}

fun BillUi.averageCostPerLiter(): String? {
    val ml = effectiveWaterMilliLiters ?: return null
    val milli = amountMilli?.takeIf { it >= 0 } ?: return null
    val value = BigDecimal.valueOf(milli).divide(BigDecimal.valueOf(ml), 3, RoundingMode.HALF_UP)
    return if (milli > 0 && value.signum() == 0) "< ¥0.001" else "¥" + value.toPlainString()
}
