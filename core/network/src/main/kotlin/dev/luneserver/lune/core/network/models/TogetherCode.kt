package dev.luneserver.lune.core.network.models

/** Watch Together room codes: six A–Z / 0–9 characters, shown as `ABC-DEF`. */
object TogetherCode {
    const val LENGTH = 6

    /** Uppercases and strips everything but A–Z / 0–9, like the server's `NormalizeCode`. */
    fun normalize(raw: String): String =
        raw.uppercase().filter { it in 'A'..'Z' || it in '0'..'9' }

    /** Normalises typed input and caps it at [LENGTH] characters. */
    fun sanitizeInput(raw: String): String = normalize(raw).take(LENGTH)

    /** `ABCDEF` → `ABC-DEF`; anything that isn't exactly 6 characters is returned as is. */
    fun format(code: String): String {
        val n = normalize(code)
        return if (n.length == LENGTH) "${n.take(3)}-${n.takeLast(3)}" else code
    }

    fun isComplete(raw: String): Boolean = normalize(raw).length == LENGTH
}
