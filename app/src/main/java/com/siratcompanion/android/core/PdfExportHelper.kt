package com.siratcompanion.android.core

import android.content.ContentResolver
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import java.io.IOException

data class PrayerPdfRow(
    val hijriDate: String,
    val gregorianDate: String,
    val fajr: String,
    val dhuhr: String,
    val asr: String,
    val maghrib: String,
    val isha: String
)

data class PrayerPdfModel(
    val title: String,
    val subtitle: String,
    val generatedBy: String,
    val dateHeader: String,
    val prayerHeaders: List<String>,
    val rows: List<PrayerPdfRow>,
    val isRtl: Boolean
)

data class RamadanPdfRow(
    val day: Int,
    val gregorianDate: String,
    val imsak: String,
    val fajr: String,
    val maghrib: String
)

data class RamadanPdfModel(
    val title: String,
    val subtitle: String,
    val generatedBy: String,
    val dayHeader: String,
    val dateHeader: String,
    val imsakHeader: String,
    val fajrHeader: String,
    val maghribHeader: String,
    val rows: List<RamadanPdfRow>,
    val isRtl: Boolean
)


data class HijriCalendarPdfDay(
    val hijriDay: Int,
    val gregorianDay: Int,
    val weekdayIndex: Int,
    val eventKeys: List<String>
)
data class HijriCalendarPdfEvent(
    val day: Int,
    val title: String
)
data class HijriCalendarPdfModel(
    val title: String,
    val subtitle: String,
    val generatedBy: String,
    val weekdayHeaders: List<String>,
    val days: List<HijriCalendarPdfDay>,
    val events: List<HijriCalendarPdfEvent>,
    val importantEventsTitle: String,
    val noEventsText: String,
    val isRtl: Boolean
)

/** Android-native A4 prayer, Ramadan, and Hijri calendar renderer. */
object PdfExportHelper {
    private const val PAGE_WIDTH = 595
    private const val PAGE_HEIGHT = 842

    @Throws(IOException::class)
    fun writePrayerTimetable(
        resolver: ContentResolver,
        destination: Uri,
        model: PrayerPdfModel
    ) {
        require(model.prayerHeaders.size == 5) { "Five prayer headers are required" }
        val document = PdfDocument()
        try {
            val page = document.startPage(
                PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, 1).create()
            )
            val canvas = page.canvas
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)

            canvas.drawColor(Color.rgb(247, 248, 245))
            paint.color = Color.rgb(19, 52, 45)
            canvas.drawRect(0f, 0f, PAGE_WIDTH.toFloat(), 76f, paint)
            paint.color = Color.rgb(212, 175, 55)
            canvas.drawRect(0f, 76f, PAGE_WIDTH.toFloat(), 79f, paint)

            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            paint.textSize = 18f
            paint.color = Color.WHITE
            drawAligned(canvas, model.title, 24f, 31f, paint, model.isRtl)
            paint.typeface = Typeface.DEFAULT
            paint.textSize = 10f
            paint.color = Color.rgb(235, 210, 125)
            drawAligned(canvas, model.subtitle, 24f, 52f, paint, model.isRtl)
            paint.textSize = 8f
            paint.color = Color.LTGRAY
            drawOpposite(canvas, model.generatedBy, 24f, 25f, paint, model.isRtl)

            val left = 20f
            val right = PAGE_WIDTH - 20f
            val tableWidth = right - left
            val dateWidth = tableWidth * 0.265f
            val prayerWidth = (tableWidth - dateWidth) / 5f
            var y = 98f

            paint.color = Color.rgb(225, 232, 226)
            canvas.drawRect(left, y - 15f, right, y + 10f, paint)
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            paint.textSize = 9f
            paint.color = Color.rgb(125, 98, 18)
            drawCell(canvas, model.dateHeader, left, dateWidth, y, paint, model.isRtl)
            model.prayerHeaders.forEachIndexed { index, text ->
                drawCentered(canvas, text, left + dateWidth + index * prayerWidth, prayerWidth, y, paint)
            }
            y += 24f

            paint.typeface = Typeface.DEFAULT
            model.rows.take(31).forEachIndexed { index, row ->
                if (index % 2 == 1) {
                    paint.color = Color.rgb(237, 241, 237)
                    canvas.drawRect(left, y - 14f, right, y + 10f, paint)
                }
                paint.color = Color.rgb(28, 42, 38)
                paint.textSize = 8.5f
                drawCell(canvas, row.hijriDate, left, dateWidth, y - 2f, paint, model.isRtl)
                paint.color = Color.GRAY
                paint.textSize = 7f
                drawCell(canvas, row.gregorianDate, left, dateWidth, y + 8f, paint, model.isRtl)
                paint.color = Color.rgb(28, 42, 38)
                paint.textSize = 8f
                listOf(row.fajr, row.dhuhr, row.asr, row.maghrib, row.isha)
                    .forEachIndexed { prayerIndex, text ->
                        drawCentered(canvas, text, left + dateWidth + prayerIndex * prayerWidth, prayerWidth, y + 3f, paint)
                    }
                y += 23f
            }

            document.finishPage(page)
            resolver.openOutputStream(destination, "w")?.use { output ->
                document.writeTo(output)
            } ?: throw IOException("Unable to open the selected destination")
        } finally {
            document.close()
        }
    }

    @Throws(IOException::class)
    fun writeRamadanTimetable(
        resolver: ContentResolver,
        destination: Uri,
        model: RamadanPdfModel
    ) {
        val document = PdfDocument()
        try {
            val page = document.startPage(
                PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, 1).create()
            )
            val canvas = page.canvas
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            canvas.drawColor(Color.rgb(247, 248, 245))
            paint.color = Color.rgb(19, 52, 45)
            canvas.drawRect(0f, 0f, PAGE_WIDTH.toFloat(), 76f, paint)
            paint.color = Color.rgb(212, 175, 55)
            canvas.drawRect(0f, 76f, PAGE_WIDTH.toFloat(), 79f, paint)
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            paint.textSize = 18f
            paint.color = Color.WHITE
            drawAligned(canvas, model.title, 24f, 31f, paint, model.isRtl)
            paint.typeface = Typeface.DEFAULT
            paint.textSize = 10f
            paint.color = Color.rgb(235, 210, 125)
            drawAligned(canvas, model.subtitle, 24f, 52f, paint, model.isRtl)
            paint.textSize = 8f
            paint.color = Color.LTGRAY
            drawOpposite(canvas, model.generatedBy, 24f, 25f, paint, model.isRtl)

            val left = 20f
            val right = PAGE_WIDTH - 20f
            val widths = listOf(48f, 171f, 89f, 89f, 158f)
            val headers = listOf(model.dayHeader, model.dateHeader, "Sahur", model.fajrHeader, "Iftaar")
            var y = 98f
            paint.color = Color.rgb(225, 232, 226)
            canvas.drawRect(left, y - 15f, right, y + 10f, paint)
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            paint.textSize = 9f
            paint.color = Color.rgb(125, 98, 18)
            var x = left
            headers.forEachIndexed { index, text ->
                drawCentered(canvas, text, x, widths[index], y, paint)
                x += widths[index]
            }
            y += 24f
            paint.typeface = Typeface.DEFAULT
            model.rows.take(31).forEachIndexed { index, row ->
                if (index % 2 == 1) {
                    paint.color = Color.rgb(237, 241, 237)
                    canvas.drawRect(left, y - 14f, right, y + 10f, paint)
                }
                paint.color = Color.rgb(28, 42, 38)
                paint.textSize = 8f
                x = left
                listOf(row.day.toString(), row.gregorianDate, row.imsak, row.fajr, row.maghrib).forEachIndexed { column, text ->
                    drawCentered(canvas, text, x, widths[column], y + 3f, paint)
                    x += widths[column]
                }
                y += 23f
            }
            document.finishPage(page)
            resolver.openOutputStream(destination, "w")?.use { document.writeTo(it) }
                ?: throw IOException("Unable to open the selected destination")
        } finally {
            document.close()
        }
    }


    @Throws(IOException::class)
    fun writeHijriCalendar(
        resolver: ContentResolver,
        destination: Uri,
        model: HijriCalendarPdfModel
    ) {
        require(model.weekdayHeaders.size == 7) { "Seven weekday headers are required" }
        val document = PdfDocument()
        try {
            val page = document.startPage(
                PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, 1).create()
            )
            val canvas = page.canvas
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            canvas.drawColor(Color.rgb(247, 248, 245))
            paint.color = Color.rgb(19, 52, 45)
            canvas.drawRect(0f, 0f, PAGE_WIDTH.toFloat(), 76f, paint)
            paint.color = Color.rgb(212, 175, 55)
            canvas.drawRect(0f, 76f, PAGE_WIDTH.toFloat(), 79f, paint)
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            paint.textSize = 18f
            paint.color = Color.WHITE
            drawAligned(canvas, model.title, 24f, 31f, paint, model.isRtl)
            paint.typeface = Typeface.DEFAULT
            paint.textSize = 10f
            paint.color = Color.rgb(235, 210, 125)
            drawAligned(canvas, model.subtitle, 24f, 52f, paint, model.isRtl)
            paint.textSize = 8f
            paint.color = Color.LTGRAY
            drawOpposite(canvas, model.generatedBy, 24f, 25f, paint, model.isRtl)

            val left = 28f
            val top = 108f
            val gridWidth = PAGE_WIDTH - 56f
            val cellWidth = gridWidth / 7f
            val headerHeight = 28f
            val cellHeight = 64f
            paint.color = Color.rgb(225, 232, 226)
            canvas.drawRoundRect(left, top, left + gridWidth, top + headerHeight, 8f, 8f, paint)
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            paint.textSize = 9f
            paint.color = Color.rgb(125, 98, 18)
            model.weekdayHeaders.forEachIndexed { index, text ->
                drawCentered(canvas, text, left + index * cellWidth, cellWidth, top + 18f, paint)
            }

            val firstWeekday = model.days.firstOrNull()?.weekdayIndex ?: 0
            model.days.forEachIndexed { index, day ->
                val slot = firstWeekday + index
                val row = slot / 7
                val column = slot % 7
                val x = left + column * cellWidth
                val y = top + headerHeight + row * cellHeight
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = 1f
                paint.color = Color.rgb(218, 224, 219)
                canvas.drawRect(x, y, x + cellWidth, y + cellHeight, paint)
                paint.style = Paint.Style.FILL
                paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                paint.textSize = 15f
                paint.color = Color.rgb(28, 42, 38)
                drawCentered(canvas, day.hijriDay.toString(), x, cellWidth, y + 25f, paint)
                paint.typeface = Typeface.DEFAULT
                paint.textSize = 8f
                paint.color = Color.GRAY
                drawCentered(canvas, day.gregorianDay.toString(), x, cellWidth, y + 41f, paint)
                if (day.eventKeys.isNotEmpty()) {
                    paint.color = Color.rgb(212, 175, 55)
                    canvas.drawCircle(x + cellWidth / 2f, y + 52f, 2.5f, paint)
                }
            }

            val rows = ((firstWeekday + model.days.size + 6) / 7).coerceAtLeast(1)
            var y = top + headerHeight + rows * cellHeight + 34f
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            paint.textSize = 12f
            paint.color = Color.rgb(125, 98, 18)
            drawAligned(canvas, model.importantEventsTitle, left, y, paint, model.isRtl)
            y += 22f
            paint.typeface = Typeface.DEFAULT
            paint.textSize = 10f
            if (model.events.isEmpty()) {
                paint.color = Color.GRAY
                drawAligned(canvas, model.noEventsText, left, y, paint, model.isRtl)
            } else {
                model.events.forEach { event ->
                    paint.color = Color.rgb(212, 175, 55)
                    canvas.drawCircle(if (model.isRtl) PAGE_WIDTH - left - 4f else left + 4f, y - 3f, 3f, paint)
                    paint.color = Color.rgb(28, 42, 38)
                    val text = "${event.day}  ${event.title}"
                    drawAligned(canvas, text, left + 12f, y, paint, model.isRtl)
                    y += 18f
                }
            }
            document.finishPage(page)
            resolver.openOutputStream(destination, "w")?.use { document.writeTo(it) }
                ?: throw IOException("Unable to open the selected destination")
        } finally {
            document.close()
        }
    }

    private fun drawCell(canvas: android.graphics.Canvas, text: String, x: Float, width: Float, y: Float, paint: Paint, rtl: Boolean) {
        paint.textAlign = if (rtl) Paint.Align.RIGHT else Paint.Align.LEFT
        canvas.drawText(text, if (rtl) x + width - 5f else x + 5f, y, paint)
    }
    private fun drawCentered(canvas: android.graphics.Canvas, text: String, x: Float, width: Float, y: Float, paint: Paint) {
        paint.textAlign = Paint.Align.CENTER
        canvas.drawText(text, x + width / 2f, y, paint)
    }
    private fun drawAligned(canvas: android.graphics.Canvas, text: String, margin: Float, y: Float, paint: Paint, rtl: Boolean) {
        paint.textAlign = if (rtl) Paint.Align.RIGHT else Paint.Align.LEFT
        canvas.drawText(text, if (rtl) PAGE_WIDTH - margin else margin, y, paint)
    }
    private fun drawOpposite(canvas: android.graphics.Canvas, text: String, margin: Float, y: Float, paint: Paint, rtl: Boolean) {
        paint.textAlign = if (rtl) Paint.Align.LEFT else Paint.Align.RIGHT
        canvas.drawText(text, if (rtl) margin else PAGE_WIDTH - margin, y, paint)
    }
}
