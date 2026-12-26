package com.balgram.pure.ui.fonts

import android.graphics.Paint
import android.graphics.Typeface
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Normalizes custom TTF/OTF font metrics and scale so bloated Google Fonts
 * (excessive ascent/descent/lineGap or wide glyphs) don't inflate buttons, cells, or clip labels.
 *
 * Strategy:
 * 1. Measures a reference Latin + Cyrillic + digits string at 100px against built-in Roboto
 *    to calculate a safe auto-compensation scale factor in [0.80, 1.05].
 * 2. Writes a cached SFNT copy into filesDir/fonts/.norm/ with:
 *    - Clamped hhea & OS/2 vertical line metrics (safe for both TTF and OTF).
 *    - Scaled head.unitsPerEm for TrueType fonts (native HarfBuzz/FreeType scaling app-wide,
 *      zero draw-time overhead).
 *    - Recomputed table checksums and head.checkSumAdjustment.
 */
object PureFontNormalizer {

    private const val NORM_DIR_NAME = ".norm"
    private const val CONTROL_SAMPLE = "AaBbCcDdEeFfGgHh АаБбВвГгДд 0123456789"
    private const val MEASURE_SIZE_PX = 100f

    // Safe vertical bounds relative to original unitsPerEm (Roboto is +0.928 / -0.244 / lineGap 0).
    // Generous enough to avoid clipping Й/Ё/p/y/g while clamping bloated 1.5-1.9em fonts.
    private const val MAX_ASCENT_RATIO = 1.05f
    private const val MIN_DESCENT_RATIO = -0.28f
    private const val MAX_WIN_ASCENT_RATIO = 1.08f
    private const val MAX_WIN_DESCENT_RATIO = 0.30f

    private const val TAG_HEAD = 0x68656164 // 'head'
    private const val TAG_HHEA = 0x68686561 // 'hhea'
    private const val TAG_OS2  = 0x4F532F32 // 'OS/2'
    private const val TAG_CBDT = 0x43424454 // 'CBDT'
    private const val TAG_CBLC = 0x43424C43 // 'CBLC'
    private const val TAG_SBIX = 0x73626978 // 'sbix'
    private const val SFNT_OTTO = 0x4F54544F // 'OTTO'
    private const val SFNT_TTF1 = 0x00010000
    private const val SFNT_TRUE = 0x74727565 // 'true'
    private const val CHECKSUM_MAGIC = 0xB1B0AFBAL

    private val autoScaleCache = ConcurrentHashMap<String, Float>()
    private val fontSupportsUpmScaling = ConcurrentHashMap<String, Boolean>()

    data class NormalizedResult(
        val file: File,
        val appliedScaleInFont: Boolean
    )

    fun clearCache(fontsRootDir: File) {
        autoScaleCache.clear()
        fontSupportsUpmScaling.clear()
        try {
            val normDir = File(fontsRootDir, NORM_DIR_NAME)
            if (normDir.exists()) {
                normDir.deleteRecursively()
            }
        } catch (_: Throwable) {
        }
    }

    fun clearFamilyCache(fontsRootDir: File, familyId: String) {
        autoScaleCache.remove(familyId)
        try {
            val normDir = File(fontsRootDir, NORM_DIR_NAME)
            val prefix = "${familyId}_"
            normDir.listFiles { f -> f.name.startsWith(prefix) }?.forEach { it.delete() }
        } catch (_: Throwable) {
        }
    }

    /**
     * Computes automatic compensation factor in [0.80f, 1.05f] comparing real advance width
     * and vertical ascent/descent height of the raw custom font against built-in Roboto.
     */
    fun getAutoScaleFactor(family: InstalledFontFamily, robotoRef: Typeface): Float {
        autoScaleCache[family.id]?.let { return it }
        val refFile = family.variants[FontWeight.REGULAR] ?: family.bestFileFor(FontWeight.REGULAR)
            ?: return 1.0f
        if (!refFile.exists() || !refFile.isFile) return 1.0f

        val computed = try {
            val customRaw = Typeface.createFromFile(refFile) ?: return 1.0f
            val basePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                textSize = MEASURE_SIZE_PX
                typeface = robotoRef
            }
            val customPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                textSize = MEASURE_SIZE_PX
                typeface = customRaw
            }
            val baseWidth = basePaint.measureText(CONTROL_SAMPLE).coerceAtLeast(1f)
            val customWidth = customPaint.measureText(CONTROL_SAMPLE).coerceAtLeast(1f)
            val widthRatio = customWidth / baseWidth

            val baseFm = basePaint.fontMetrics
            val customFm = customPaint.fontMetrics
            val baseHeight = (baseFm.descent - baseFm.ascent).coerceAtLeast(1f)
            val customHeight = (customFm.descent - customFm.ascent).coerceAtLeast(1f)
            val heightRatio = customHeight / baseHeight

            val widthComp = if (widthRatio > 1.03f) {
                1f / (1f + (widthRatio - 1f) * 0.85f)
            } else {
                1f
            }
            val heightComp = if (heightRatio > 1.08f) {
                1f / (1f + (heightRatio - 1f) * 0.75f)
            } else {
                1f
            }

            val rawFactor = minOf(widthComp, heightComp).coerceIn(0.80f, 1.05f)
            if (rawFactor in 0.985f..1.015f) 1.0f else rawFactor
        } catch (_: Throwable) {
            1.0f
        }
        autoScaleCache[family.id] = computed
        return computed
    }

    fun supportsNativeUpmScaling(file: File): Boolean {
        val key = "${file.absolutePath}:${file.length()}:${file.lastModified()}"
        fontSupportsUpmScaling[key]?.let { return it }
        val supported = try {
            if (!file.exists() || file.length() < 16L) return false
            val header = ByteArray(12)
            file.inputStream().use { if (it.read(header) < 12) return false }
            val sfnt = readInt32BE(header, 0)
            sfnt == SFNT_TTF1 || sfnt == SFNT_TRUE
        } catch (_: Throwable) {
            false
        }
        fontSupportsUpmScaling[key] = supported
        return supported
    }

    /**
     * Produces (or reuses cached) normalized SFNT copy with clamped vertical metrics
     * and (for TrueType fonts) scaled head.unitsPerEm. Falls back to [srcFile] on any issue.
     */
    fun normalizeFontFile(
        srcFile: File,
        fontsRootDir: File,
        familyId: String,
        weight: FontWeight,
        scaleFactor: Float
    ): NormalizedResult {
        if (!srcFile.exists() || !srcFile.isFile) return NormalizedResult(srcFile, false)
        val clampedScale = scaleFactor.coerceIn(0.80f, 1.15f)
        val scalePct = (clampedScale * 100f).roundToInt()
        val ext = srcFile.extension.lowercase().ifBlank { "ttf" }
        val normDir = File(fontsRootDir, NORM_DIR_NAME)
        if (!normDir.exists()) normDir.mkdirs()

        val stamp = "${srcFile.length()}_${srcFile.lastModified()}"
        val outFile = File(normDir, "${familyId}_${weight.fileStem}_s${scalePct}_${stamp}.$ext")
        val isTtf = supportsNativeUpmScaling(srcFile)

        if (outFile.exists() && outFile.length() > 1024L) {
            return NormalizedResult(outFile, isTtf)
        }

        // Remove stale normalized versions of this same family+weight so cache never grows.
        try {
            val stalePrefix = "${familyId}_${weight.fileStem}_"
            normDir.listFiles { f -> f.name.startsWith(stalePrefix) && f != outFile }?.forEach { it.delete() }
        } catch (_: Throwable) {
        }

        return try {
            val data = srcFile.readBytes()
            val result = patchSfntInPlace(data, clampedScale)
            if (!result.modified) {
                return NormalizedResult(srcFile, false)
            }
            val tmpFile = File(normDir, ".tmp_${System.nanoTime()}.$ext")
            tmpFile.writeBytes(data)
            val check = Typeface.createFromFile(tmpFile)
            if (check == null) {
                tmpFile.delete()
                return NormalizedResult(srcFile, false)
            }
            if (outFile.exists()) outFile.delete()
            if (!tmpFile.renameTo(outFile)) {
                tmpFile.copyTo(outFile, overwrite = true)
                tmpFile.delete()
            }
            NormalizedResult(outFile, result.scaledUpm)
        } catch (_: Throwable) {
            NormalizedResult(srcFile, false)
        }
    }

    private data class PatchOutcome(val modified: Boolean, val scaledUpm: Boolean)

    private data class TableEntry(
        val tag: Int,
        val dirOffset: Int,
        val offset: Int,
        val length: Int
    )

    private fun patchSfntInPlace(data: ByteArray, scaleFactor: Float): PatchOutcome {
        if (data.size < 12) return PatchOutcome(modified = false, scaledUpm = false)
        val sfntVersion = readInt32BE(data, 0)
        val isTtf = sfntVersion == SFNT_TTF1 || sfntVersion == SFNT_TRUE
        val isOtf = sfntVersion == SFNT_OTTO
        if (!isTtf && !isOtf) return PatchOutcome(modified = false, scaledUpm = false)

        val numTables = readUInt16BE(data, 4)
        if (numTables <= 0 || numTables > 256 || 12 + numTables * 16 > data.size) {
            return PatchOutcome(modified = false, scaledUpm = false)
        }

        var head: TableEntry? = null
        var hhea: TableEntry? = null
        var os2: TableEntry? = null

        for (i in 0 until numTables) {
            val dirOff = 12 + i * 16
            val tag = readInt32BE(data, dirOff)
            val offset = readInt32BE(data, dirOff + 8)
            val length = readInt32BE(data, dirOff + 12)
            if (offset < 0 || length < 0 || offset.toLong() + length.toLong() > data.size.toLong()) {
                continue
            }
            // Do not mutate bitmap color/emoji fonts.
            if (tag == TAG_CBDT || tag == TAG_CBLC || tag == TAG_SBIX) {
                return PatchOutcome(modified = false, scaledUpm = false)
            }
            when (tag) {
                TAG_HEAD -> head = TableEntry(tag, dirOff, offset, length)
                TAG_HHEA -> hhea = TableEntry(tag, dirOff, offset, length)
                TAG_OS2 -> os2 = TableEntry(tag, dirOff, offset, length)
            }
        }

        val headEntry = head ?: return PatchOutcome(modified = false, scaledUpm = false)
        if (headEntry.length < 54) return PatchOutcome(modified = false, scaledUpm = false)
        val origUpm = readUInt16BE(data, headEntry.offset + 18)
        if (origUpm < 16 || origUpm > 16384) return PatchOutcome(modified = false, scaledUpm = false)

        val maxAscent = (origUpm * MAX_ASCENT_RATIO).roundToInt().coerceAtMost(Short.MAX_VALUE.toInt())
        val minDescent = (origUpm * MIN_DESCENT_RATIO).roundToInt().coerceAtLeast(Short.MIN_VALUE.toInt())
        val maxWinAscent = (origUpm * MAX_WIN_ASCENT_RATIO).roundToInt().coerceAtMost(65535)
        val maxWinDescent = (origUpm * MAX_WIN_DESCENT_RATIO).roundToInt().coerceAtMost(65535)

        var modified = false
        var scaledUpm = false
        val touchedTables = ArrayList<TableEntry>(3)

        // 1. Clamp bloated vertical metrics in hhea table (safe for both TTF and OTF).
        if (hhea != null && hhea.length >= 10) {
            var hheaChanged = false
            val asc = readInt16BE(data, hhea.offset + 4)
            if (asc > maxAscent) {
                writeInt16BE(data, hhea.offset + 4, maxAscent)
                hheaChanged = true
            }
            val desc = readInt16BE(data, hhea.offset + 6)
            if (desc < minDescent) {
                writeInt16BE(data, hhea.offset + 6, minDescent)
                hheaChanged = true
            }
            val gap = readInt16BE(data, hhea.offset + 8)
            if (gap > 0) {
                writeInt16BE(data, hhea.offset + 8, 0)
                hheaChanged = true
            }
            if (hheaChanged) {
                modified = true
                touchedTables.add(hhea)
            }
        }

        // 2. Clamp bloated vertical metrics in OS/2 table (safe for both TTF and OTF).
        if (os2 != null && os2.length >= 78) {
            var os2Changed = false
            val typoAsc = readInt16BE(data, os2.offset + 68)
            if (typoAsc > maxAscent) {
                writeInt16BE(data, os2.offset + 68, maxAscent)
                os2Changed = true
            }
            val typoDesc = readInt16BE(data, os2.offset + 70)
            if (typoDesc < minDescent) {
                writeInt16BE(data, os2.offset + 70, minDescent)
                os2Changed = true
            }
            val typoGap = readInt16BE(data, os2.offset + 72)
            if (typoGap > 0) {
                writeInt16BE(data, os2.offset + 72, 0)
                os2Changed = true
            }
            val winAsc = readUInt16BE(data, os2.offset + 74)
            if (winAsc > maxWinAscent) {
                writeUInt16BE(data, os2.offset + 74, maxWinAscent)
                os2Changed = true
            }
            val winDesc = readUInt16BE(data, os2.offset + 76)
            if (winDesc > maxWinDescent) {
                writeUInt16BE(data, os2.offset + 76, maxWinDescent)
                os2Changed = true
            }
            if (os2Changed) {
                modified = true
                touchedTables.add(os2)
            }
        }

        // 3. Scale head.unitsPerEm natively for TrueType fonts when scale != 1.0.
        if (isTtf && abs(scaleFactor - 1.0f) >= 0.01f) {
            val newUpm = (origUpm / scaleFactor).roundToInt().coerceIn(16, 16384)
            if (newUpm != origUpm) {
                writeUInt16BE(data, headEntry.offset + 18, newUpm)
                modified = true
                scaledUpm = true
            }
        }

        if (!modified) {
            return PatchOutcome(modified = false, scaledUpm = false)
        }

        // Recompute checksums of touched non-head tables.
        for (tbl in touchedTables) {
            val sum = calcTableChecksum(data, tbl.offset, tbl.length)
            writeInt32BE(data, tbl.dirOffset + 4, sum.toInt())
        }

        // Zero head.checkSumAdjustment, recompute head checksum, then whole-file adjustment.
        writeInt32BE(data, headEntry.offset + 8, 0)
        val headSum = calcTableChecksum(data, headEntry.offset, headEntry.length)
        writeInt32BE(data, headEntry.dirOffset + 4, headSum.toInt())

        val totalSum = calcTableChecksum(data, 0, data.size)
        val adjustment = (CHECKSUM_MAGIC - totalSum) and 0xFFFFFFFFL
        writeInt32BE(data, headEntry.offset + 8, adjustment.toInt())

        return PatchOutcome(modified = true, scaledUpm = scaledUpm)
    }

    private fun calcTableChecksum(data: ByteArray, offset: Int, length: Int): Long {
        var sum = 0L
        val end = offset + length
        var i = offset
        while (i < end) {
            val b0 = (data[i].toLong() and 0xFFL) shl 24
            val b1 = if (i + 1 < end) (data[i + 1].toLong() and 0xFFL) shl 16 else 0L
            val b2 = if (i + 2 < end) (data[i + 2].toLong() and 0xFFL) shl 8 else 0L
            val b3 = if (i + 3 < end) (data[i + 3].toLong() and 0xFFL) else 0L
            sum = (sum + (b0 or b1 or b2 or b3)) and 0xFFFFFFFFL
            i += 4
        }
        return sum
    }

    private fun readUInt16BE(data: ByteArray, off: Int): Int =
        ((data[off].toInt() and 0xFF) shl 8) or (data[off + 1].toInt() and 0xFF)

    private fun readInt16BE(data: ByteArray, off: Int): Int =
        readUInt16BE(data, off).toShort().toInt()

    private fun writeUInt16BE(data: ByteArray, off: Int, value: Int) {
        data[off] = ((value shr 8) and 0xFF).toByte()
        data[off + 1] = (value and 0xFF).toByte()
    }

    private fun writeInt16BE(data: ByteArray, off: Int, value: Int) =
        writeUInt16BE(data, off, value and 0xFFFF)

    private fun readInt32BE(data: ByteArray, off: Int): Int =
        ((data[off].toInt() and 0xFF) shl 24) or
            ((data[off + 1].toInt() and 0xFF) shl 16) or
            ((data[off + 2].toInt() and 0xFF) shl 8) or
            (data[off + 3].toInt() and 0xFF)

    private fun writeInt32BE(data: ByteArray, off: Int, value: Int) {
        data[off] = ((value ushr 24) and 0xFF).toByte()
        data[off + 1] = ((value ushr 16) and 0xFF).toByte()
        data[off + 2] = ((value ushr 8) and 0xFF).toByte()
        data[off + 3] = (value and 0xFF).toByte()
    }
}
