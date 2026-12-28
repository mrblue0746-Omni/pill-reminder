package com.example.pillreminder.report

import java.io.ByteArrayOutputStream
import java.util.Locale

/**
 * Tiny dependency-free PDF 1.4 writer for text-only reports. It uses the built-in Helvetica
 * fonts and emits uncompressed content streams, which keeps report generation fast, offline and
 * unit-testable on the JVM without native graphics libraries.
 */
class SimplePdfWriter(
    private val pageWidth: Int = A4_WIDTH,
    private val pageHeight: Int = A4_HEIGHT
) {
    private val pages = mutableListOf<StringBuilder>()

    fun newPage(): PageCanvas {
        val builder = StringBuilder()
        pages += builder
        return PageCanvas(builder)
    }

    fun pageCount(): Int = pages.size

    /** Number of pages, used to draw "Page X of Y" footers after layout is finished. */
    fun appendFooter() {
        val total = pages.size
        pages.forEachIndexed { index, builder ->
            val canvas = PageCanvas(builder)
            canvas.line(40f, pageHeight - 34f, pageWidth - 40f, pageHeight - 34f, gray = 0.75f)
            canvas.text(
                x = 40f,
                y = pageHeight - 24f,
                text = "Pill Reminder adherence report",
                size = 8f,
                gray = 0.4f
            )
            canvas.text(
                x = pageWidth - 96f,
                y = pageHeight - 24f,
                text = "Page ${index + 1} of $total",
                size = 8f,
                gray = 0.4f
            )
        }
    }

    fun build(): ByteArray {
        val objects = mutableListOf<Any>()
        // Object numbers: 1 catalog, 2 pages, 3 regular font, 4 bold font.
        val pageObjectNumbers = pages.indices.map { 5 + it * 2 }
        val kids = pageObjectNumbers.joinToString(" ") { "$it 0 R" }
        objects += "<< /Type /Catalog /Pages 2 0 R >>"
        objects += "<< /Type /Pages /Kids [$kids] /Count ${pages.size} >>"
        objects += "<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica /Encoding /WinAnsiEncoding >>"
        objects += "<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica-Bold /Encoding /WinAnsiEncoding >>"

        pages.forEachIndexed { index, builder ->
            val pageObj = pageObjectNumbers[index]
            val contentObj = pageObj + 1
            objects += "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 $pageWidth $pageHeight] " +
                "/Resources << /Font << /F1 3 0 R /F2 4 0 R >> >> /Contents $contentObj 0 R >>"
            val stream = builder.toString().toByteArray(Charsets.ISO_8859_1)
            val header = "<< /Length ${stream.size} >>\nstream\n"
            val footer = "\nendstream"
            val contentBytes = header.toByteArray(Charsets.ISO_8859_1) + stream +
                footer.toByteArray(Charsets.ISO_8859_1)
            objects.add(contentBytes)
        }

        val out = ByteArrayOutputStream()
        fun write(text: String) = out.write(text.toByteArray(Charsets.ISO_8859_1))

        write("%PDF-1.4\n%\u00E2\u00E3\u00CF\u00D3\n")
        val offsets = IntArray(objects.size)
        objects.forEachIndexed { index, obj ->
            offsets[index] = out.size()
            write("${index + 1} 0 obj\n")
            if (obj is ByteArray) {
                out.write(obj)
            } else {
                write(obj as String)
            }
            write("\nendobj\n")
        }
        val xrefOffset = out.size()
        write("xref\n0 ${objects.size + 1}\n")
        write("0000000000 65535 f \n")
        offsets.forEach { offset ->
            write(String.format(Locale.US, "%010d 00000 n \n", offset))
        }
        write("trailer\n<< /Size ${objects.size + 1} /Root 1 0 R >>\n")
        write("startxref\n$xrefOffset\n%%EOF\n")
        return out.toByteArray()
    }

    companion object {
        const val A4_WIDTH = 595
        const val A4_HEIGHT = 842
    }

    /** Drawing helper using top-left origin coordinates. */
    class PageCanvas(private val ops: StringBuilder) {
        fun text(
            x: Float,
            y: Float,
            text: String,
            size: Float = 10f,
            bold: Boolean = false,
            gray: Float = 0f
        ) {
            val font = if (bold) "/F2" else "/F1"
            val encoded = encodePdfText(text)
            ops.append("BT ")
            ops.append(String.format(Locale.US, "%.2f g ", gray))
            ops.append("$font ${format(size)} Tf ")
            ops.append("1 0 0 1 ${format(x)} ${format(SimplePdfWriter.A4_HEIGHT - y)} Tm ")
            ops.append("($encoded) Tj ET\n")
        }

        fun line(x1: Float, y1: Float, x2: Float, y2: Float, gray: Float = 0.8f) {
            ops.append(String.format(Locale.US, "%.2f %.2f %.2f RG 0.6 w ", gray, gray, gray))
            ops.append(format(x1)).append(' ').append(format(SimplePdfWriter.A4_HEIGHT - y1)).append(" m ")
            ops.append(format(x2)).append(' ').append(format(SimplePdfWriter.A4_HEIGHT - y2)).append(" l S\n")
        }

        fun rect(x: Float, y: Float, width: Float, height: Float, gray: Float = 0.92f) {
            ops.append(String.format(Locale.US, "%.2f %.2f %.2f rg ", gray, gray, gray))
            val bottom = SimplePdfWriter.A4_HEIGHT - y - height
            ops.append(format(x)).append(' ').append(format(bottom)).append(' ')
                .append(format(width)).append(' ').append(format(height)).append(" re f\n")
        }

        private fun format(value: Float): String = String.format(Locale.US, "%.2f", value)

        private fun encodePdfText(text: String): String {
            val builder = StringBuilder(text.length)
            text.forEach { ch ->
                val mapped = when (ch) {
                    '\\' -> "\\\\"
                    '(' -> "\\("
                    ')' -> "\\)"
                    '\n', '\r' -> " "
                    '\u2022', '\u00B7', '\u2013', '\u2014' -> "-"
                    '\u2018', '\u2019' -> "'"
                    '\u201C', '\u201D' -> "\""
                    else -> if (ch.code in 32..126 || ch.code in 160..255) ch.toString() else "?"
                }
                builder.append(mapped)
            }
            return builder.toString()
        }
    }
}
