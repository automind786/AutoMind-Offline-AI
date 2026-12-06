package com.automind.offlineai.data

/** Hides <think>...</think> reasoning blocks that some models print before their answer. */
object ThinkFilter {
    private const val OPEN = "<think>"
    private const val CLOSE = "</think>"

    data class Result(val visible: String, val reasoning: Boolean)

    fun filter(raw: String, final: Boolean): Result {
        val out = StringBuilder()
        var i = 0
        var inThink = false
        while (i < raw.length) {
            if (!inThink && raw.startsWith(OPEN, i)) { inThink = true; i += OPEN.length; continue }
            if (inThink && raw.startsWith(CLOSE, i)) { inThink = false; i += CLOSE.length; continue }
            if (!inThink) out.append(raw[i])
            i++
        }
        if (!final && !inThink) {
            // Do not flash half of an opening tag ("<thi") while it is still streaming in.
            for (k in minOf(OPEN.length - 1, out.length) downTo 1) {
                if (OPEN.startsWith(out.substring(out.length - k))) { out.setLength(out.length - k); break }
            }
        }
        return Result(out.toString(), inThink)
    }
}
