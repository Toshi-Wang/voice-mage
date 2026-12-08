package app.saywrite.keyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Test
import java.io.File

class ZhuyinTest {
    companion object {
        lateinit var dict: ZhuyinDict

        @BeforeClass @JvmStatic
        fun load() {
            val learn = File.createTempFile("learned", ".tsv").apply { delete() }
            dict = ZhuyinDict.fromStream(File("src/main/assets/zhuyin.tsv.gz").inputStream(), learn)
        }
    }

    /** 模擬在鍵盤上一個鍵一個鍵打：空白＝一聲。 */
    private fun typeKeys(keys: String): List<String> {
        val syls = ArrayList<String>()
        val cur = ZhuyinSyllable()
        for (c in keys) {
            when {
                c == ' ' -> syls.add(cur.finish(ZhuyinSyllable.TONE1))
                ZhuyinSyllable.kindOf(c) == ZhuyinSyllable.Kind.TONE -> syls.add(cur.finish(c))
                else -> cur.type(c)
            }
        }
        return syls
    }

    private fun sentence(keys: String) = dict.convert(typeKeys(keys)).joinToString("") { it.text }

    @Test fun composesSyllables() {
        assertEquals(listOf("ㄋㄧˇ", "ㄏㄠˇ"), typeKeys("ㄋㄧˇㄏㄠˇ"))
        assertEquals(listOf("ㄊㄞˊ", "ㄨㄢ"), typeKeys("ㄊㄞˊㄨㄢ "))
        // 同一格再按一次會取代
        assertEquals(listOf("ㄇㄚ"), typeKeys("ㄅㄇㄚ "))
    }

    @Test fun convertsWords() {
        assertEquals("你好", sentence("ㄋㄧˇㄏㄠˇ"))
        assertEquals("台灣", sentence("ㄊㄞˊㄨㄢ "))
    }

    @Test fun convertsSentence() {
        val s = sentence("ㄨㄛˇㄇㄣ˙ㄇㄧㄥˊㄊㄧㄢ ㄑㄩˋㄎㄞ ㄏㄨㄟˋ")
        println("我們明天去開會 -> $s")
        assertEquals("我們明天去開會", s)
        val s2 = sentence("ㄐㄧㄣ ㄊㄧㄢ ㄊㄧㄢ ㄑㄧˋㄏㄣˇㄏㄠˇ")
        println("今天天氣很好 -> $s2")
        assertEquals("今天天氣很好", s2)
    }

    @Test fun candidatesStartWithSentenceThenPhrases() {
        val c = dict.candidates(typeKeys("ㄊㄞˊㄨㄢ "))
        assertEquals("台灣" to 2, c[0])
        assertTrue(c.any { it.first == "臺灣" && it.second == 2 })
        assertTrue(c.any { it.first == "台" && it.second == 1 })
    }

    @Test fun learnsUserChoice() {
        val syls = typeKeys("ㄊㄞˊㄨㄢ ")
        dict.learn(syls, "臺灣"); dict.learn(syls, "臺灣"); dict.learn(syls, "臺灣")
        assertEquals("臺灣", sentence("ㄊㄞˊㄨㄢ "))
    }

    @Test fun associatedWords() {
        val a = dict.associated('台')
        println("台 -> ${a.take(8)}")
        assertTrue(a.isNotEmpty())
    }
}
