// Turns Devanagari and Gurmukhi lyrics into the Roman spelling people type
// ("timro maya", "tum hi ho"), not an academic transliteration. The main job
// is knowing which written-but-silent "a" to drop, which differs between
// Nepali (garcha, sapana) and Hindi (karta, sapna).

const CONS: Record<string, string> = {
  क: "k", ख: "kh", ग: "g", घ: "gh", ङ: "ng", च: "ch", छ: "chh", ज: "j", झ: "jh", ञ: "n",
  ट: "t", ठ: "th", ड: "d", ढ: "dh", ण: "n", त: "t", थ: "th", द: "d", ध: "dh", न: "n",
  प: "p", फ: "ph", ब: "b", भ: "bh", म: "m", य: "y", र: "r", ऱ: "r", ल: "l", ळ: "l", व: "w",
  श: "sh", ष: "sh", स: "s", ह: "h",
};
const NUKTA: Record<string, string> = { क: "q", ख: "kh", ग: "gh", ज: "z", फ: "f", ड: "d", ढ: "dh", स: "sh", ल: "l", य: "y" };
const VOWEL: Record<string, string> = {
  अ: "a", आ: "A", इ: "i", ई: "I", उ: "u", ऊ: "U", ऋ: "ri", ए: "e", ऐ: "ai", ओ: "o", औ: "au", ऑ: "o", ऍ: "e",
};
const MATRA: Record<string, string> = {
  "ा": "A", "ि": "i", "ी": "I", "ु": "u", "ू": "U", "ृ": "ri", "े": "e", "ै": "ai", "ो": "o", "ौ": "au", "ॉ": "o", "ॅ": "e",
};

// Spellings everyone knows that the rules would get slightly wrong.
const HI = words(`है hai|हैं hain|में mein|मैं main|नहीं nahi|यह yeh|वह woh|ये ye|वो wo|यूँ yun|यूं yun|क्यूँ kyun|क्यूं kyun|क्यों kyun|न na|कि ki|पे pe|हम hum|हमको humko|हमने humne|हमसे humse|हमें humein|हमारा hamara|हमारे hamare|हमारी hamari|गई gayi|गयी gayi|नई nayi|हुई hui|हुए hue|कोई koi|कई kai|जीवन jeevan|ओम om|ॐ om|बहुत bahut|इंतज़ार intezaar|इंतजार intezaar|मेहरबाँ meherbaan|मेहरबान meherbaan|शहर sheher|ज़हर zeher|लहर leher|नहर neher|कहर keher|ठहर theher|पहर pehar|सुबह subah|जगह jagah|तरह tarah|वजह wajah|बेवजह bewajah|जिस्म jism|रूह rooh|अल्लाह allah|अल्लाहू allahu|मौला maula|पिया piya|जिया jiya|किया kiya|लिया liya|दिया diya|सिया siya|मस्जिद masjid|वंदे vande|फाया faya|कुन kun|ए ae|ऐ ae|हाय haaye|रब्ब rabb|मातरम् mataram|मातरम mataram`);
const NE = words(`छ cha|छु chu|छौ chau|छौं chau|छन् chan|छन chan|म ma|र ra|त ta|न na|नि ni|आज aaja|अब aba|तर tara|किन kina|किनकि kinaki|गर gara|भन bhana|हेर hera|सुन suna|बस basa|नगर nagara|नभन nabhana|नहेर nahera|नसोध nasodha|सोध sodha|राख rakha|देऊ deu|होइन hoina|हैन haina|छैन chaina|छैनौ chainau|छैनन् chainan|सँग sanga|संग sanga|सङ्ग sanga|सँगै sangai|संगै sangai|सङ्गै sangai|तिर tira|भित्र bhitra|बाहिर bahira|माझ majha|बीच bich|बिच bich|एक ek|दुई dui|हामी hami|हाम्रो hamro|कहाँ kaha|यहाँ yaha|त्यहाँ tyaha|जहाँ jaha|हजुर hajur|प्रिय priya|मीत meet|अरु aru|सब sab|सधैँ sadhai|सधैं sadhai|अझ ajha|बरु baru|पर para|घर ghar|फूल phool|फुल phool|दिल dil|जून joon|जुन jun|उनको unko|उन un|यस yas|त्यस tyas|लेउ leu|ओठ oth|ए ye|ओई oi|वन ban|वर्षा barsha|दुख dukha|भो bho|उफ् uff`);
// Nepali endings that attach to a word; the silent "a" before them is dropped.
const NE_SUFFIX = /^(.{2,}?)(हरूलाई|हरुलाई|हरूको|हरुको|हरूले|हरुले|हरूमा|हरुमा|हरू|हरु|लाई|लाइ|को|का|की|कै|ले|लै|मा|मै|सँगै|सँग|संग|बाट|देखि|सम्म|बिना|भित्र|जस्तै|जस्तो)$/;

function words(s: string): Map<string, string> {
  return new Map(s.split("|").map((p) => p.normalize("NFC").split(" ") as [string, string]));
}

type Syl = { c: string[]; v: string; nasal: "" | "n" | "~"; implicit: boolean };

function syllables(word: string): Syl[] {
  const out: Syl[] = [];
  const pending: string[] = [];
  const ch = [...word];
  for (let i = 0; i < ch.length; i++) {
    const c = ch[i];
    if (CONS[c]) {
      let r = CONS[c];
      if (ch[i + 1] === "़") {
        r = NUKTA[c] ?? r;
        i++;
      }
      pending.push(r);
      const next = ch[i + 1];
      if (next === "्") {
        i++;
        if (i === ch.length - 1) out.push({ c: pending.splice(0), v: "", nasal: "", implicit: false });
      } else if (next && MATRA[next]) {
        out.push({ c: pending.splice(0), v: MATRA[next], nasal: "", implicit: false });
        i++;
      } else out.push({ c: pending.splice(0), v: "a", nasal: "", implicit: true });
    } else if (VOWEL[c]) out.push({ c: pending.splice(0), v: VOWEL[c], nasal: "", implicit: false });
    else if (out.length && (c === "ं" || c === "ँ")) out[out.length - 1].nasal = c === "ं" ? "n" : "~";
  }
  if (pending.length) out.push({ c: pending, v: "", nasal: "", implicit: false });
  return out;
}

function spell(word: string, nepali: boolean): string {
  const known = (nepali ? NE : HI).get(word);
  if (known) return known;
  if (nepali) {
    const m = word.match(NE_SUFFIX);
    // A vowel sign or virama right after the cut means it isn't a real ending.
    if (m && !/्$/.test(m[1])) {
      const tail = NE.get(m[2]) ?? join(syllables(m[2]), true);
      return (NE.get(m[1]) ?? join(dropSilent(syllables(m[1]), true, m[1]), true, true)) + tail;
    }
  }
  return join(dropSilent(syllables(word), nepali, word), nepali);
}

function dropSilent(s: Syl[], nepali: boolean, word: string): Syl[] {
  const last = s.length - 1;
  if (last < 1) return s;
  const end = s[last];
  if (end.implicit && !end.nasal) {
    const keep = nepali
      ? // Verbs: huncha, garena, gardaina, bhanera. Conjuncts: basna, masta.
        end.c.length > 1 || end.c[0] === "chh" || /(ैन|ेन|ेर|एर|ाएर|ाइन|[^ि]{2,}िन)$/.test(word)
      : end.c.length > 1 && /^[yrw]$/.test(end.c[end.c.length - 1]);
    if (!keep) end.v = "";
  }
  if (nepali) return s;
  for (let i = last - 1; i > 0; i--) {
    const [prev, cur, next] = [s[i - 1], s[i], s[i + 1]];
    if (cur.implicit && cur.c.length === 1 && !cur.nasal && prev.v && prev.nasal !== "n" && next.v && next.c.length === 1) cur.v = "";
  }
  return s;
}

function join(s: Syl[], nepali: boolean, inner = false): string {
  const voiced = s.filter((x) => x.v).length;
  let out = "";
  let nth = 0;
  for (let i = 0; i < s.length; i++) {
    const { c, v, nasal } = s[i];
    const next = s[i + 1];
    const final = i === s.length - 1 && !inner;
    // Closed: the word ends on a consonant right after this vowel (raat, geet).
    const closed = !!next && !next.v && i === s.length - 2;
    if (v) nth++;
    const first = nth === 1;
    let cons = c.join("");
    if (nepali) cons = cons.replace(/chh/g, "ch").replace(/ph/g, "f");
    if (nepali && i === 0 && cons === "w" && v === "i") cons = "b"; // bishwas, bichar
    if (cons.startsWith("jn")) cons = "gy" + cons.slice(2);
    if (/w$/.test(cons) && /^[ieI]/.test(v) && c.length === 1) cons = cons.replace(/w$/, "v");
    if (!c.length && i > 0) {
      const before = s[i - 1].v;
      if ((v === "e" && /^(a|A|i|I)$/.test(before)) || (v === "A" && /^(i|I)$/.test(before))) cons = "y";
    }
    let vowel = v;
    if (v === "A") {
      const open = !nepali && first && voiced === 2 && !!next?.v && !!s[s.length - 1].v;
      const long = (!c.length && i === 0) || closed || open || (final && nasal && !nepali) || (i === 0 && next?.v === "e" && !next.c.length);
      vowel = long ? "aa" : "a";
    } else if (v === "I") {
      vowel = !final && (closed || (!nepali && first && next)) ? "ee" : "i";
    } else if (v === "U") {
      vowel = (!final && (closed || (!nepali && first && next))) || (final && nasal && !nepali) ? "oo" : "u";
    } else if (v === "a" && !nepali && c.length && next && !next.v && next.c.length === 1 && next.c[0] === "h") {
      vowel = "e"; // kehna, rehta, pehla
    }
    let nose = "";
    if (nasal && v) {
      if (final) {
        nose = nepali ? "" : "n";
        if (!nepali && v === "e") vowel = "ei";
      } else nose = /^(p|b|m)/.test(next?.c[0] ?? "") ? "m" : next && !next.c.length ? "" : "n";
    }
    out += cons + vowel + nose;
  }
  return out
    .replace(/chchh/g, "chh")
    .replace(/chch/g, "cch")
    .replace(/([kgtdpbj])h\1h/g, "$1$1h")
    .replace(/ng(?=g)/g, "n")
    .replace(/ng(?=k)/g, "n")
    .replace(/chh$/, "ch")
    .replace(/f(?=oo?l)/g, "ph")
    .replace(/a{3,}/g, "aa");
}

// Gurmukhi sits in the same order as Devanagari, 0x100 higher.
function fromGurmukhi(s: string): string {
  return s
    .replace(/ੱ(.਼?)/g, "$1੍$1")
    .replace(/ੰ/g, "ਂ")
    .replace(/ੜ/g, "ਡ਼")
    .replace(/[\u0a00-\u0a6f]/g, (c) => String.fromCharCode(c.charCodeAt(0) - 0x100));
}

// Bengali also shares the order, 0x80 higher; its silent vowel sounds like "o".
function fromBengali(s: string): string {
  const dev = s.normalize("NFD").replace(/[\u0980-\u09ff]/g, (c) => String.fromCharCode(c.charCodeAt(0) - 0x80));
  const syl = dropSilent(syllables(dev), false, dev);
  for (const x of syl) if (x.implicit && x.v) x.v = "o";
  return join(syl, true);
}

/** Roman spelling of one lyric line; Latin text passes through. */
export function romanize(text: string, lang: string): string {
  if (!/[\u0900-\u0a7f]/.test(text)) {
    // Some files are already Roman but with scholarly accents (pyār, nahīṁ).
    return lang === "en" ? text : text.normalize("NFD").replace(/[\u0300-\u036f]/g, "");
  }
  const line = text
    .replace(/[\u0980-\u09ff]+/g, fromBengali)
    .replace(/[\u0a00-\u0a7f]+/g, fromGurmukhi)
    .normalize("NFC")
    // Split the combined nukta letters, so each is a letter plus a dot.
    .replace(/[\u0958-\u095f]/g, (c) => c.normalize("NFD"))
    .replace(/[\u200b-\u200d\ufeff]/g, "")
    .replace(/[०-९]/g, (d) => String(d.charCodeAt(0) - 0x966))
    .replace(/[।॥]/g, ".")
    .replace(/ः(?=[\u0900-\u0963])/g, "")
    .replace(/ः/g, "ह")
    .replace(/ऽ/g, "")
    .replace(/[\u0900-\u0963\u0970-\u097f]+/g, (w) => spell(w, lang === "ne"));
  return line.replace(/^([^\p{L}]*)(\p{Ll})/u, (_, a: string, b: string) => a + b.toUpperCase());
}
