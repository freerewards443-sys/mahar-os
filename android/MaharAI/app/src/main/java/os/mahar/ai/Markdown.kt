package os.mahar.ai

import android.graphics.Typeface
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.BackgroundColorSpan
import android.text.style.StyleSpan
import android.text.style.TypefaceSpan
import android.text.style.URLSpan

/** Halki markdown rendering: **bold**, `code`, ```blocks```, - lists, # headings. */
object Markdown {
    fun render(raw: String, codeBg: Int): CharSequence {
        val out = SpannableStringBuilder()
        val lines = raw.split("\n")
        var inCode = false
        for ((idx, line) in lines.withIndex()) {
            if (line.trim().startsWith("```")) { inCode = !inCode; continue }
            if (idx > 0 && out.isNotEmpty() && !out.endsWith("\n")) out.append("\n")
            when {
                inCode -> {
                    val start = out.length
                    out.append(line)
                    out.setSpan(TypefaceSpan("monospace"), start, out.length,
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    out.setSpan(BackgroundColorSpan(codeBg), start, out.length,
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
                line.startsWith("#") -> {
                    val start = out.length
                    out.append(line.trimStart('#').trim())
                    out.setSpan(StyleSpan(Typeface.BOLD), start, out.length,
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
                line.trimStart().startsWith("- ") || line.trimStart().startsWith("* ") -> {
                    out.append("•  ")
                    appendInline(out, line.trimStart().substring(2), codeBg)
                }
                else -> appendInline(out, line, codeBg)
            }
        }
        return out
    }

    private fun appendInline(out: SpannableStringBuilder, line: String, codeBg: Int) {
        var i = 0
        while (i < line.length) {
            when {
                line.startsWith("**", i) -> {
                    val end = line.indexOf("**", i + 2)
                    if (end > i) {
                        val start = out.length
                        out.append(line.substring(i + 2, end))
                        out.setSpan(StyleSpan(Typeface.BOLD), start, out.length,
                            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                        i = end + 2
                    } else { out.append(line[i]); i++ }
                }
                line.startsWith("http://", i) || line.startsWith("https://", i) -> {
                    var end = i
                    while (end < line.length && !line[end].isWhitespace() &&
                        line[end] != ')' && line[end] != ']') end++
                    val url = line.substring(i, end).trimEnd('.', ',', ';')
                    val start = out.length
                    out.append(url)
                    out.setSpan(URLSpan(url), start, out.length,
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    i += url.length
                }
                line[i] == '`' -> {
                    val end = line.indexOf('`', i + 1)
                    if (end > i) {
                        val start = out.length
                        out.append(line.substring(i + 1, end))
                        out.setSpan(TypefaceSpan("monospace"), start, out.length,
                            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                        out.setSpan(BackgroundColorSpan(codeBg), start, out.length,
                            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                        i = end + 1
                    } else { out.append(line[i]); i++ }
                }
                else -> { out.append(line[i]); i++ }
            }
        }
    }
}
