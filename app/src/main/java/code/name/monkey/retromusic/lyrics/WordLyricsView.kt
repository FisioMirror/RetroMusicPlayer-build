/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.lyrics

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.View
import code.name.monkey.retromusic.lyrics.LyricsFormats.TimedLine
import code.name.monkey.retromusic.lyrics.LyricsFormats.TimedWord

/**
 * B2 — Vista de letras con sincronización palabra a palabra.
 *
 * Renderiza líneas de letras donde cada palabra tiene su propio timestamp.
 * Las palabras se resaltan progresivamente a medida que avanza la reproducción.
 *
 * Uso:
 *  - [setLines] para cargar las líneas con words
 *  - [updateTime] para actualizar la posición de reproducción (ms)
 */
class WordLyricsView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF888888.toInt() // gris para texto no activo
        textSize = 48f
        typeface = Typeface.DEFAULT
    }

    private val activePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFFFFFF.toInt() // blanco para texto activo
        textSize = 48f
        typeface = Typeface.DEFAULT_BOLD
    }

    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFAAAAAA.toInt()
        textSize = 48f
    }

    private var lines: List<TimedLine> = emptyList()
    private var currentTimeMs: Long = 0L
    private var lineHeight: Float = 80f
    private var wordSpacing: Float = 8f

    init {
        isFocusable = true
        isClickable = true
    }

    /** Carga las líneas de letras con words. */
    fun setLines(newLines: List<TimedLine>) {
        lines = newLines
        currentTimeMs = 0L
        requestLayout()
        invalidate()
    }

    /** Actualiza la posición de reproducción actual (en ms). */
    fun updateTime(timeMs: Long) {
        if (timeMs == currentTimeMs) return
        currentTimeMs = timeMs
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val desiredHeight = (lines.size * lineHeight + paddingTop + paddingBottom).toInt()
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val height = when (MeasureSpec.getMode(heightMeasureSpec)) {
            MeasureSpec.EXACTLY -> MeasureSpec.getSize(heightMeasureSpec)
            else -> desiredHeight.coerceAtLeast(MeasureSpec.getSize(heightMeasureSpec))
        }
        setMeasuredDimension(width, height)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (lines.isEmpty()) return

        var y = paddingTop + lineHeight
        for ((lineIndex, line) in lines.withIndex()) {
            val isCurrentLine = isLineActive(line, currentTimeMs)
            val paint = if (isCurrentLine) activePaint else linePaint

            // Dibujar cada palabra de la línea
            var x = paddingLeft.toFloat()
            for ((wordIndex, word) in line.words.withIndex()) {
                val isWordActive = isWordActive(word, currentTimeMs, line)
                val wordPaint = if (isWordActive) activePaint else textPaint
                canvas.drawText(word.text, x, y, wordPaint)
                x += wordPaint.measureText(word.text) + wordSpacing
            }
            y += lineHeight
        }
    }

    private fun isLineActive(line: TimedLine, timeMs: Long): Boolean {
        if (line.words.isEmpty()) return false
        val firstWord = line.words.first()
        val lastWord = line.words.last()
        val lineEnd = lastWord.startMs + 5000L // estimar 5s por palabra
        return timeMs >= firstWord.startMs && timeMs < lineEnd
    }

    private fun isWordActive(word: TimedWord, timeMs: Long, line: TimedLine): Boolean {
        val wordIndex = line.words.indexOf(word)
        if (wordIndex < 0) return false
        val nextWord = line.words.getOrNull(wordIndex + 1)
        val wordEnd = nextWord?.startMs ?: (word.startMs + 3000L)
        return timeMs >= word.startMs && timeMs < wordEnd
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
    }
}
