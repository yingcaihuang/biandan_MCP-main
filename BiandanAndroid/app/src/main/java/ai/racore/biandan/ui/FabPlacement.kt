package ai.racore.biandan.ui

import android.content.Context

/** 悬浮「+」的位置：吸附的边（左/右）加垂直比例（0 = 区域顶端，1 = 区域底端）。只存相对值，窗口缩放、旋转后仍落在合法位置。对应 iOS IOSFabPlacement。 */
data class FabPlacement(val left: Boolean, val ratio: Float) {
    fun serialize(): String = "${if (left) "left" else "right"}:$ratio"

    companion object {
        val Default = FabPlacement(left = false, ratio = 1f)

        /** 容错解析：格式不对、比例不是数字时回到默认位置，比例夹到 0..1。 */
        fun parse(text: String?): FabPlacement {
            val parts = text?.split(":") ?: return Default
            if (parts.size != 2) return Default
            val left = when (parts[0]) { "left" -> true; "right" -> false; else -> return Default }
            val r = parts[1].toFloatOrNull()?.takeIf { it.isFinite() } ?: return Default
            return FabPlacement(left, r.coerceIn(0f, 1f))
        }
    }
}

/** 活动范围内的换算。所有数值单位一致（px 或 dp 均可）。 */
object FabArea {
    /** 圆心的横坐标。 */
    fun centerX(p: FabPlacement, width: Float, size: Float, margin: Float): Float =
        if (p.left) margin + size / 2 else width - margin - size / 2

    /** 圆心的纵坐标：在 [top, height - bottom] 之间按比例；空间不足时贴顶。 */
    fun centerY(p: FabPlacement, height: Float, size: Float, top: Float, bottom: Float): Float {
        val span = (height - top - bottom - size).coerceAtLeast(0f)
        return top + size / 2 + p.ratio * span
    }

    /** 松手时的吸附：取更近的左/右边，垂直位置按比例保留（夹在范围内）。 */
    fun snap(centerX: Float, centerY: Float, width: Float, height: Float, size: Float, top: Float, bottom: Float): FabPlacement {
        val span = (height - top - bottom - size).coerceAtLeast(0f)
        val ratio = if (span == 0f) 1f else ((centerY - top - size / 2) / span).coerceIn(0f, 1f)
        return FabPlacement(left = centerX < width / 2, ratio = ratio)
    }
}

/** 位置的本地存储。 */
object FabStore {
    private const val PREFS = "biandan_ui"
    private const val KEY = "fabPlacement"
    fun load(context: Context): FabPlacement = FabPlacement.parse(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null))
    fun save(context: Context, p: FabPlacement) { context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, p.serialize()).apply() }
    fun reset(context: Context) { context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(KEY).apply() }
}
