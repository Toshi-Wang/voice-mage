package app.saywrite.keyboard

import android.content.Context
import java.io.File
import java.io.InputStream
import java.util.zip.GZIPInputStream
import kotlin.math.min

/**
 * 注音詞庫與選字引擎。
 *
 * 詞庫來自 jszhuyin（MIT）所附、由小麥注音（McBopomofo）整理的資料：
 * 每一行是「注音（音節以空白分隔）\t詞\t分數（log 機率）」。
 *
 * 選字用最基本的動態規劃：把整串音節切成詞，挑總分最高的組合。
 * 使用者選過的詞會加分，下次優先出現。
 */
class ZhuyinDict private constructor(
    private val map: HashMap<String, Array<Cand>>,
    private val assoc: HashMap<Char, Array<String>>,
    private val learnFile: File,
) {
    class Cand(val text: String, val score: Float)
    class Segment(val text: String, val start: Int, val end: Int)

    private val learned = HashMap<String, Float>()

    init {
        if (learnFile.exists()) {
            learnFile.readLines().forEach { line ->
                val p = line.split('\t')
                if (p.size == 3) learned[p[0] + "\t" + p[1]] = p[2].toFloatOrNull() ?: 0f
            }
        }
    }

    private fun bonus(key: String, text: String) = learned[key + "\t" + text] ?: 0f

    /** 某串注音的候選詞，分數由高到低（已含使用者習慣）。 */
    fun lookup(key: String): List<Cand> {
        val arr = map[key] ?: return emptyList()
        if (learned.isEmpty()) return arr.asList()
        return arr.sortedByDescending { it.score + bonus(key, it.text) }
    }

    private fun top(key: String): Cand? {
        val arr = map[key] ?: return null
        var best: Cand? = null
        var bestScore = Float.NEGATIVE_INFINITY
        for (c in arr) {
            val s = c.score + bonus(key, c.text)
            if (s > bestScore) { bestScore = s; best = Cand(c.text, s) }
        }
        return best
    }

    /** 把音節串轉成最可能的句子。 */
    fun convert(syls: List<String>): List<Segment> {
        val n = syls.size
        if (n == 0) return emptyList()
        val best = FloatArray(n + 1) { NEG }
        val back = IntArray(n + 1)
        val pick = arrayOfNulls<String>(n + 1)
        best[0] = 0f
        for (i in 1..n) {
            for (len in 1..min(MAX_PHRASE, i)) {
                val j = i - len
                if (best[j] <= NEG) continue
                val key = syls.subList(j, i).joinToString(" ")
                val c = top(key) ?: if (len == 1) Cand(syls[j], UNKNOWN) else null
                if (c == null) continue
                val s = best[j] + c.score
                if (s > best[i]) { best[i] = s; back[i] = j; pick[i] = c.text }
            }
        }
        val out = ArrayList<Segment>()
        var i = n
        while (i > 0) { val j = back[i]; out.add(Segment(pick[i]!!, j, i)); i = j }
        out.reverse()
        return out
    }

    /**
     * 候選列：先放整句最佳結果，再放「從第一個音節開始」的各種長度的詞，長的優先。
     * 回傳 (文字, 用掉幾個音節)。
     */
    fun candidates(syls: List<String>, limit: Int = 60): List<Pair<String, Int>> {
        if (syls.isEmpty()) return emptyList()
        val out = ArrayList<Pair<String, Int>>()
        val seen = HashSet<String>()
        if (syls.size > 1) {
            val sentence = convert(syls).joinToString("") { it.text }
            out.add(sentence to syls.size); seen.add(sentence)
        }
        for (len in min(MAX_PHRASE, syls.size) downTo 1) {
            for (c in lookup(syls.subList(0, len).joinToString(" "))) {
                if (seen.add(c.text)) out.add(c.text to len)
                if (out.size >= limit) return out
            }
        }
        if (out.isEmpty()) out.add(syls[0] to 1)
        return out
    }

    /** 使用者選了某個詞：記下來，下次加分。 */
    fun learn(syls: List<String>, text: String) {
        if (syls.isEmpty()) return
        val k = syls.joinToString(" ") + "\t" + text
        learned[k] = min((learned[k] ?: 0f) + 2f, 12f)
        try {
            learnFile.writeText(learned.entries.joinToString("\n") { "${it.key}\t${it.value}" })
        } catch (_: Exception) { }
    }

    /** 聯想詞：以某個字開頭的常用詞（不含那個字本身）。 */
    fun associated(ch: Char): List<String> = assoc[ch]?.asList() ?: emptyList()

    companion object {
        private const val NEG = -1e9f
        private const val UNKNOWN = -40f
        const val MAX_PHRASE = 8

        @Volatile private var instance: ZhuyinDict? = null
        private val lock = Any()

        fun peek(): ZhuyinDict? = instance

        fun get(ctx: Context): ZhuyinDict {
            instance?.let { return it }
            synchronized(lock) {
                instance?.let { return it }
                val d = load(ctx.applicationContext)
                instance = d
                return d
            }
        }

        private fun load(ctx: Context): ZhuyinDict =
            fromStream(ctx.assets.open("zhuyin.tsv.gz"), File(ctx.filesDir, "learned.tsv"))

        /** 從 gzip 過的詞庫檔建立（測試時也用這個）。 */
        fun fromStream(gz: InputStream, learnFile: File): ZhuyinDict {
            val raw = HashMap<String, ArrayList<Cand>>(160_000)
            val assocTmp = HashMap<Char, ArrayList<Cand>>()
            GZIPInputStream(gz).bufferedReader().useLines { lines ->
                for (line in lines) {
                    val a = line.indexOf('\t'); if (a < 0) continue
                    val b = line.indexOf('\t', a + 1); if (b < 0) continue
                    val key = line.substring(0, a)
                    val text = line.substring(a + 1, b)
                    val score = line.substring(b + 1).toFloatOrNull() ?: continue
                    val c = Cand(text, score)
                    raw.getOrPut(key) { ArrayList(2) }.add(c)
                    if (text.length >= 2) assocTmp.getOrPut(text[0]) { ArrayList() }.add(c)
                }
            }
            val map = HashMap<String, Array<Cand>>(raw.size * 2)
            for ((k, v) in raw) map[k] = v.sortedByDescending { it.score }.toTypedArray()
            val assoc = HashMap<Char, Array<String>>(assocTmp.size * 2)
            for ((k, v) in assocTmp) {
                assoc[k] = v.sortedByDescending { it.score }.asSequence()
                    .map { it.text.substring(1) }.distinct().take(24).toList().toTypedArray()
            }
            return ZhuyinDict(map, assoc, learnFile)
        }
    }
}
