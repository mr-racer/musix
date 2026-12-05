package ru.musixai.app.core.data

/**
 * The answer so far, whole. A progress frame travels in a Postgres NOTIFY (≤ 8000 bytes), so
 * past 2800 characters the server sends only the tail of the answer (`text[-2800:]`): the tail is
 * joined onto what came before, and a long answer does not lose its beginning while it streams.
 */
class StreamTail {
    private var known = ""

    fun join(t: String): String { known = merge(known, t); return known }

    companion object {
        const val TAIL = 2800
        private const val PROBE = 48

        fun merge(known: String, t: String): String {
            // a short frame is the whole answer (or "" — a withdrawn draft)
            if (t.length < TAIL || known.isEmpty() || t.startsWith(known)) return t
            // the tail starts where the rest of what we have is exactly its beginning
            val probe = t.take(PROBE)
            var at = known.indexOf(probe, maxOf(0, known.length - TAIL))
            while (at >= 0) {
                val rest = known.length - at
                if (rest <= t.length && t.regionMatches(0, known, at, rest)) return known.substring(0, at) + t
                at = known.indexOf(probe, at + 1)
            }
            return t
        }
    }
}
