package app.wubz.player

import java.text.Normalizer

/**
 * Turns Devanagari and Gurmukhi lyrics into the Roman spelling people type
 * ("timro maya", "tum hi ho"). A port of the website's app/lib/romanize.ts;
 * RomanizeTest checks that both give the same result.
 */
object Romanize {
    private val CONS = words(
        "क k|ख kh|ग g|घ gh|ङ ng|च ch|छ chh|ज j|झ jh|ञ n|ट t|ठ th|ड d|ढ dh|ण n|त t|थ th|द d|ध dh|न n|" +
        "प p|फ ph|ब b|भ bh|म m|य y|र r|ऱ r|ल l|ळ l|व w|श sh|ष sh|स s|ह h",
    )
    private val NUKTA = words("क q|ख kh|ग gh|ज z|फ f|ड d|ढ dh|स sh|ल l|य y")
    private val VOWEL = words("अ a|आ A|इ i|ई I|उ u|ऊ U|ऋ ri|ए e|ऐ ai|ओ o|औ au|ऑ o|ऍ e")
    private val MATRA = words("ा A|ि i|ी I|ु u|ू U|ृ ri|े e|ै ai|ो o|ौ au|ॉ o|ॅ e")

    // Spellings everyone knows that the rules would get slightly wrong.
    private val HI = words(
        "है hai|हैं hain|में mein|मैं main|नहीं nahi|यह yeh|वह woh|ये ye|वो wo|यूँ yun|यूं yun|" +
        "क्यूँ kyun|क्यूं kyun|क्यों kyun|न na|कि ki|पे pe|हम hum|हमको humko|हमने humne|हमसे humse|" +
        "हमें humein|हमारा hamara|हमारे hamare|हमारी hamari|गई gayi|गयी gayi|नई nayi|हुई hui|" +
        "हुए hue|कोई koi|कई kai|जीवन jeevan|ओम om|ॐ om|बहुत bahut|इंतज़ार intezaar|इंतजार intezaar|" +
        "मेहरबाँ meherbaan|मेहरबान meherbaan|शहर sheher|ज़हर zeher|लहर leher|नहर neher|कहर keher|" +
        "ठहर theher|पहर pehar|सुबह subah|जगह jagah|तरह tarah|वजह wajah|बेवजह bewajah|जिस्म jism|" +
        "रूह rooh|अल्लाह allah|अल्लाहू allahu|मौला maula|पिया piya|जिया jiya|किया kiya|लिया liya|" +
        "दिया diya|सिया siya|मस्जिद masjid|वंदे vande|फाया faya|कुन kun|ए ae|ऐ ae|हाय haaye|" +
        "रब्ब rabb|मातरम् mataram|मातरम mataram",
    )
    private val NE = words(
        "छ cha|छु chu|छौ chau|छौं chau|छन् chan|छन chan|म ma|र ra|त ta|न na|नि ni|आज aaja|अब aba|" +
        "तर tara|किन kina|किनकि kinaki|गर gara|भन bhana|हेर hera|सुन suna|बस basa|नगर nagara|" +
        "नभन nabhana|नहेर nahera|नसोध nasodha|सोध sodha|राख rakha|देऊ deu|होइन hoina|हैन haina|" +
        "छैन chaina|छैनौ chainau|छैनन् chainan|सँग sanga|संग sanga|सङ्ग sanga|सँगै sangai|" +
        "संगै sangai|सङ्गै sangai|तिर tira|भित्र bhitra|बाहिर bahira|माझ majha|बीच bich|बिच bich|" +
        "एक ek|दुई dui|हामी hami|हाम्रो hamro|कहाँ kaha|यहाँ yaha|त्यहाँ tyaha|जहाँ jaha|हजुर hajur|" +
        "प्रिय priya|मीत meet|अरु aru|सब sab|सधैँ sadhai|सधैं sadhai|अझ ajha|बरु baru|पर para|" +
        "घर ghar|फूल phool|फुल phool|दिल dil|जून joon|जुन jun|उनको unko|उन un|यस yas|त्यस tyas|" +
        "लेउ leu|ओठ oth|ए ye|ओई oi|वन ban|वर्षा barsha|दुख dukha|भो bho|उफ् uff",
    )

    // Nepali endings that attach to a word; the silent "a" before them is dropped.
    private val NE_SUFFIX = Regex(
        "^(.{2,}?)(हरूलाई|हरुलाई|हरूको|हरुको|हरूले|हरुले|हरूमा|हरुमा|हरू|हरु|लाई|लाइ|को|का|की|कै|ले|लै|मा|मै|सँगै|सँग|संग|बाट|देखि|सम्म|बिना|भित्र|जस्तै|जस्तो)\$",
    )

    private fun words(s: String) = s.split("|").associate {
        val (from, to) = Normalizer.normalize(it, Normalizer.Form.NFC).split(" ")
        from to to
    }

    private class Syllable(val c: List<String>, var v: String, val implicit: Boolean) {
        /** "n", "~" or empty. */
        var nasal = ""
    }

    private fun syllables(word: String): List<Syllable> {
        val out = mutableListOf<Syllable>()
        var pending = mutableListOf<String>()
        fun push(v: String, implicit: Boolean = false) {
            out += Syllable(pending, v, implicit)
            pending = mutableListOf()
        }
        var i = 0
        while (i < word.length) {
            val c = word[i].toString()
            val cons = CONS[c]
            if (cons != null) {
                var r = cons
                if (word.getOrNull(i + 1) == '\u093c') {
                    r = NUKTA[c] ?: r
                    i++
                }
                pending += r
                val next = word.getOrNull(i + 1)?.toString()
                val sign = MATRA[next]
                if (next == "\u094d") {
                    i++
                    if (i == word.length - 1) push("")
                } else if (sign != null) {
                    push(sign)
                    i++
                } else {
                    push("a", implicit = true)
                }
            } else if (c in VOWEL) {
                push(VOWEL.getValue(c))
            } else if (out.isNotEmpty() && (c == "\u0902" || c == "\u0901")) {
                out.last().nasal = if (c == "\u0902") "n" else "~"
            }
            i++
        }
        if (pending.isNotEmpty()) push("")
        return out
    }

    private fun spell(word: String, nepali: Boolean): String {
        (if (nepali) NE else HI)[word]?.let { return it }
        if (nepali) {
            val m = NE_SUFFIX.find(word)
            // A virama right before the cut means it isn't a real ending.
            if (m != null && !m.groupValues[1].endsWith('\u094d')) {
                val (stem, ending) = m.destructured
                val tail = NE[ending] ?: join(syllables(ending), true)
                return (NE[stem] ?: join(dropSilent(syllables(stem), true, stem), true, inner = true)) + tail
            }
        }
        return join(dropSilent(syllables(word), nepali, word), nepali)
    }

    // Nepali verbs keep their last "a": garena, gardaina, bhanera.
    private val KEEPS_A = Regex("(ैन|ेन|ेर|एर|ाएर|ाइन|[^ि]{2,}िन)\$")

    private fun dropSilent(s: List<Syllable>, nepali: Boolean, word: String): List<Syllable> {
        val last = s.size - 1
        if (last < 1) return s
        val end = s[last]
        if (end.implicit && end.nasal.isEmpty()) {
            val keep = if (nepali) {
                end.c.size > 1 || end.c[0] == "chh" || KEEPS_A.containsMatchIn(word)
            } else {
                end.c.size > 1 && end.c.last() in setOf("y", "r", "w")
            }
            if (!keep) end.v = ""
        }
        if (nepali) return s
        for (i in last - 1 downTo 1) {
            val (prev, cur, next) = Triple(s[i - 1], s[i], s[i + 1])
            if (cur.implicit && cur.c.size == 1 && cur.nasal.isEmpty() && prev.v.isNotEmpty() &&
                prev.nasal != "n" && next.v.isNotEmpty() && next.c.size == 1
            ) {
                cur.v = ""
            }
        }
        return s
    }

    private fun join(s: List<Syllable>, nepali: Boolean, inner: Boolean = false): String {
        val voiced = s.count { it.v.isNotEmpty() }
        val out = StringBuilder()
        var nth = 0
        for ((i, syl) in s.withIndex()) {
            val (c, v, nasal) = Triple(syl.c, syl.v, syl.nasal)
            val next = s.getOrNull(i + 1)
            val final = i == s.size - 1 && !inner
            // Closed: the word ends on a consonant right after this vowel (raat, geet).
            val closed = next != null && next.v.isEmpty() && i == s.size - 2
            if (v.isNotEmpty()) nth++
            val first = nth == 1
            var cons = c.joinToString("")
            if (nepali) cons = cons.replace("chh", "ch").replace("ph", "f")
            if (nepali && i == 0 && cons == "w" && v == "i") cons = "b" // bishwas, bichar
            if (cons.startsWith("jn")) cons = "gy" + cons.drop(2)
            if (cons.endsWith("w") && v.firstOrNull() in setOf('i', 'e', 'I') && c.size == 1) cons = cons.dropLast(1) + "v"
            if (c.isEmpty() && i > 0) {
                val before = s[i - 1].v
                if ((v == "e" && before in setOf("a", "A", "i", "I")) || (v == "A" && before in setOf("i", "I"))) cons = "y"
            }
            val opens = !nepali && first && next != null
            var vowel = v
            if (v == "A") {
                val open = opens && voiced == 2 && next!!.v.isNotEmpty() && s.last().v.isNotEmpty()
                val long = (c.isEmpty() && i == 0) || closed || open || (final && nasal.isNotEmpty() && !nepali) ||
                    (i == 0 && next?.v == "e" && next.c.isEmpty())
                vowel = if (long) "aa" else "a"
            } else if (v == "I") {
                vowel = if (!final && (closed || opens)) "ee" else "i"
            } else if (v == "U") {
                vowel = if ((!final && (closed || opens)) || (final && nasal.isNotEmpty() && !nepali)) "oo" else "u"
            } else if (v == "a" && !nepali && c.isNotEmpty() && next != null && next.v.isEmpty() && next.c == listOf("h")) {
                vowel = "e" // kehna, rehta, pehla
            }
            var nose = ""
            if (nasal.isNotEmpty() && v.isNotEmpty()) {
                if (final) {
                    nose = if (nepali) "" else "n"
                    if (!nepali && v == "e") vowel = "ei"
                } else {
                    nose = when {
                        next?.c?.firstOrNull()?.firstOrNull() in setOf('p', 'b', 'm') -> "m"
                        next != null && next.c.isEmpty() -> ""
                        else -> "n"
                    }
                }
            }
            out.append(cons).append(vowel).append(nose)
        }
        return out.toString()
            .replace("chchh", "chh")
            .replace("chch", "cch")
            .replace(Regex("([kgtdpbj])h\\1h"), "$1$1h")
            .replace(Regex("ng(?=g)"), "n")
            .replace(Regex("ng(?=k)"), "n")
            .replace(Regex("chh\$"), "ch")
            .replace(Regex("f(?=oo?l)"), "ph")
            .replace(Regex("a{3,}"), "aa")
    }

    private fun shift(s: String, block: CharRange, by: Int) =
        s.map { if (it in block) it - by else it }.joinToString("")

    // Gurmukhi sits in the same order as Devanagari, 0x100 higher.
    private fun fromGurmukhi(s: String) = shift(
        s.replace(Regex("\u0a71(.\u0a3c?)"), "$1\u0a4d$1")
            .replace("\u0a70", "\u0a02")
            .replace("\u0a5c", "\u0a21\u0a3c"),
        '\u0a00'..'\u0a6f', 0x100,
    )

    // Bengali also shares the order, 0x80 higher; its silent vowel sounds like "o".
    private fun fromBengali(s: String): String {
        val dev = shift(Normalizer.normalize(s, Normalizer.Form.NFD), '\u0980'..'\u09ff', 0x80)
        val syl = dropSilent(syllables(dev), false, dev)
        for (x in syl) if (x.implicit && x.v.isNotEmpty()) x.v = "o"
        return join(syl, true)
    }

    private val INDIC = Regex("[\u0900-\u0a7f]")
    private val ACCENTS = Regex("[\u0300-\u036f]")
    private val BENGALI = Regex("[\u0980-\u09ff]+")
    private val GURMUKHI = Regex("[\u0a00-\u0a7f]+")
    private val DOTTED = Regex("[\u0958-\u095f]")
    private val HIDDEN = Regex("[\u200b-\u200d\ufeff]")
    private val WORD = Regex("[\u0900-\u0963\u0970-\u097f]+")
    private val START = Regex("^([^\\p{L}]*)(\\p{Ll})")

    /** Roman spelling of one lyric line; Latin text passes through. */
    fun line(text: String, lang: String): String {
        if (!INDIC.containsMatchIn(text)) {
            // Some files are already Roman but with scholarly accents.
            return if (lang == "en") text else Normalizer.normalize(text, Normalizer.Form.NFD).replace(ACCENTS, "")
        }
        val gurmukhi = text.replace(BENGALI) { fromBengali(it.value) }.replace(GURMUKHI) { fromGurmukhi(it.value) }
        val roman = Normalizer.normalize(gurmukhi, Normalizer.Form.NFC)
            // Split the combined nukta letters, so each is a letter plus a dot.
            .replace(DOTTED) { Normalizer.normalize(it.value, Normalizer.Form.NFD) }
            .replace(HIDDEN, "")
            .map { if (it in '\u0966'..'\u096f') '0' + (it - '\u0966') else it }.joinToString("")
            .replace(Regex("[\u0964\u0965]"), ".")
            .replace(Regex("\u0903(?=[\u0900-\u0963])"), "")
            .replace("\u0903", "\u0939")
            .replace("\u093d", "")
            .replace(WORD) { spell(it.value, lang == "ne") }
        return START.replace(roman) { it.groupValues[1] + it.groupValues[2].uppercase() }
    }
}
