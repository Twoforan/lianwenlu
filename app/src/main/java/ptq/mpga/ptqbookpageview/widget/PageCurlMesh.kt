package ptq.mpga.ptqbookpageview.widget

/** Keep a fixed pixel interval instead of multiplying mesh density by screen resolution twice. */
internal fun pageCurlMeshCount(width: Float, height: Float, distortionInterval: Int): Pair<Int, Int> {
    val interval = distortionInterval.coerceAtLeast(1)
    return (width / interval).toInt().coerceAtLeast(1) to
        (height / interval).toInt().coerceAtLeast(1)
}
