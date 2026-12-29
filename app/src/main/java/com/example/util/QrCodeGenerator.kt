package com.example.util

import android.graphics.Bitmap
import android.graphics.Color
import kotlin.math.abs

/**
 * Pure Kotlin ISO/IEC 18004 Byte-mode QR Code generator (Versions 1..10, ECC Level L).
 * Zero external library dependencies; produces genuinely scannable QR codes for
 * documents and Pago Móvil sharing.
 */
object QrCodeGenerator {

    private data class VersionSpec(
        val version: Int,
        val totalCodewords: Int,
        val ecCodewordsPerBlock: Int,
        val group1Blocks: Int,
        val group1DataCodewords: Int,
        val group2Blocks: Int,
        val group2DataCodewords: Int,
        val alignmentCenters: IntArray
    ) {
        val totalDataCodewords: Int
            get() = group1Blocks * group1DataCodewords + group2Blocks * group2DataCodewords
    }

    // Standard ISO/IEC 18004 Level-L specs for Versions 1..10
    private val VERSION_SPECS = listOf(
        VersionSpec(1, 26, 7, 1, 19, 0, 0, intArrayOf()),
        VersionSpec(2, 44, 10, 1, 34, 0, 0, intArrayOf(6, 18)),
        VersionSpec(3, 70, 15, 1, 55, 0, 0, intArrayOf(6, 22)),
        VersionSpec(4, 100, 20, 1, 80, 0, 0, intArrayOf(6, 26)),
        VersionSpec(5, 134, 26, 1, 108, 0, 0, intArrayOf(6, 30)),
        VersionSpec(6, 172, 18, 2, 68, 0, 0, intArrayOf(6, 34)),
        VersionSpec(7, 196, 20, 2, 78, 0, 0, intArrayOf(6, 22, 38)),
        VersionSpec(8, 242, 24, 2, 97, 0, 0, intArrayOf(6, 24, 42)),
        VersionSpec(9, 292, 30, 2, 116, 0, 0, intArrayOf(6, 26, 46)),
        VersionSpec(10, 346, 18, 2, 68, 2, 69, intArrayOf(6, 28, 50)),
    )

    // Precomputed GF(256) log/exp tables with primitive polynomial 0x11D
    private val gfExp = IntArray(512)
    private val gfLog = IntArray(256)

    init {
        var x = 1
        for (i in 0 until 255) {
            gfExp[i] = x
            gfLog[x] = i
            x = x shl 1
            if (x and 0x100 != 0) x = x xor 0x11D
        }
        for (i in 255 until 512) {
            gfExp[i] = gfExp[i - 255]
        }
    }

    private fun gfMul(a: Int, b: Int): Int {
        if (a == 0 || b == 0) return 0
        return gfExp[gfLog[a] + gfLog[b]]
    }

    private fun rsGeneratorPoly(degree: Int): IntArray {
        var poly = intArrayOf(1)
        for (i in 0 until degree) {
            val next = IntArray(poly.size + 1)
            val root = gfExp[i]
            for (j in poly.indices) {
                next[j] = next[j] xor poly[j]
                next[j + 1] = next[j + 1] xor gfMul(poly[j], root)
            }
            poly = next
        }
        return poly
    }

    private fun rsEncode(data: IntArray, ecLen: Int): IntArray {
        val gen = rsGeneratorPoly(ecLen)
        val rem = IntArray(ecLen)
        for (byte in data) {
            val factor = byte xor rem[0]
            System.arraycopy(rem, 1, rem, 0, ecLen - 1)
            rem[ecLen - 1] = 0
            if (factor != 0) {
                for (j in 0 until ecLen) {
                    rem[j] = rem[j] xor gfMul(gen[j + 1], factor)
                }
            }
        }
        return rem
    }

    fun generateMatrix(content: String): Array<BooleanArray> {
        val rawBytes = content.toByteArray(Charsets.UTF_8)
        // Truncate safely if content exceeds Version 10 capacity (271 bytes)
        val maxBytes = 271
        val dataBytes = if (rawBytes.size > maxBytes) rawBytes.copyOf(maxBytes) else rawBytes

        val spec = VERSION_SPECS.firstOrNull { s ->
            val charCountBits = if (s.version <= 9) 8 else 16
            val neededBits = 4 + charCountBits + dataBytes.size * 8
            neededBits <= s.totalDataCodewords * 8
        } ?: VERSION_SPECS.last()

        val charCountBits = if (spec.version <= 9) 8 else 16
        val bitBuffer = ArrayList<Int>(spec.totalDataCodewords * 8)

        fun appendBits(value: Int, count: Int) {
            for (i in count - 1 downTo 0) {
                bitBuffer.add((value ushr i) and 1)
            }
        }

        // Byte mode indicator = 0100
        appendBits(0b0100, 4)
        appendBits(dataBytes.size, charCountBits)
        for (b in dataBytes) appendBits(b.toInt() and 0xFF, 8)

        val capacityBits = spec.totalDataCodewords * 8
        val terminatorLen = minOf(4, capacityBits - bitBuffer.size)
        appendBits(0, terminatorLen)
        while (bitBuffer.size % 8 != 0) bitBuffer.add(0)

        val codewords = IntArray(spec.totalDataCodewords)
        val filledBytes = bitBuffer.size / 8
        for (i in 0 until filledBytes) {
            var v = 0
            for (bit in 0 until 8) {
                v = (v shl 1) or bitBuffer[i * 8 + bit]
            }
            codewords[i] = v
        }
        val padBytes = intArrayOf(0xEC, 0x11)
        var padIdx = 0
        for (i in filledBytes until spec.totalDataCodewords) {
            codewords[i] = padBytes[padIdx % 2]
            padIdx++
        }

        // Split into blocks & compute RS EC codewords
        val dataBlocks = ArrayList<IntArray>()
        val ecBlocks = ArrayList<IntArray>()
        var offset = 0
        repeat(spec.group1Blocks) {
            val block = codewords.copyOfRange(offset, offset + spec.group1DataCodewords)
            offset += spec.group1DataCodewords
            dataBlocks.add(block)
            ecBlocks.add(rsEncode(block, spec.ecCodewordsPerBlock))
        }
        repeat(spec.group2Blocks) {
            val block = codewords.copyOfRange(offset, offset + spec.group2DataCodewords)
            offset += spec.group2DataCodewords
            dataBlocks.add(block)
            ecBlocks.add(rsEncode(block, spec.ecCodewordsPerBlock))
        }

        // Interleave codewords
        val finalStream = ArrayList<Int>(spec.totalCodewords)
        val maxDataBlockLen = maxOf(spec.group1DataCodewords, spec.group2DataCodewords)
        for (i in 0 until maxDataBlockLen) {
            for (block in dataBlocks) {
                if (i < block.size) finalStream.add(block[i])
            }
        }
        for (i in 0 until spec.ecCodewordsPerBlock) {
            for (ec in ecBlocks) {
                finalStream.add(ec[i])
            }
        }

        val size = 17 + spec.version * 4
        val modules = Array(size) { BooleanArray(size) }
        val isFunction = Array(size) { BooleanArray(size) }

        fun setFunctionModule(r: Int, c: Int, dark: Boolean) {
            modules[r][c] = dark
            isFunction[r][c] = true
        }

        fun drawFinder(top: Int, left: Int) {
            for (dr in -1..7) {
                for (dc in -1..7) {
                    val r = top + dr
                    val c = left + dc
                    if (r !in 0 until size || c !in 0 until size) continue
                    val dark = dr in 0..6 && dc in 0..6 && (
                        dr == 0 || dr == 6 || dc == 0 || dc == 6 ||
                            (dr in 2..4 && dc in 2..4)
                        )
                    setFunctionModule(r, c, dark)
                }
            }
        }

        drawFinder(0, 0)
        drawFinder(0, size - 7)
        drawFinder(size - 7, 0)

        // Timing patterns
        for (i in 8 until size - 8) {
            setFunctionModule(6, i, i % 2 == 0)
            setFunctionModule(i, 6, i % 2 == 0)
        }

        // Alignment patterns
        val centers = spec.alignmentCenters
        for (cy in centers) {
            for (cx in centers) {
                val overlapsFinder =
                    (cy <= 8 && cx <= 8) ||
                        (cy <= 8 && cx >= size - 9) ||
                        (cy >= size - 9 && cx <= 8)
                if (overlapsFinder) continue
                for (dr in -2..2) {
                    for (dc in -2..2) {
                        val dark = maxOf(abs(dr), abs(dc)) != 1
                        setFunctionModule(cy + dr, cx + dc, dark)
                    }
                }
            }
        }

        // Reserve format info + dark module
        for (i in 0..8) {
            if (!isFunction[8][i]) setFunctionModule(8, i, false)
            if (!isFunction[i][8]) setFunctionModule(i, 8, false)
        }
        for (i in size - 8 until size) {
            setFunctionModule(8, i, false)
            setFunctionModule(i, 8, false)
        }
        setFunctionModule(size - 8, 8, true)

        // Reserve version info for v >= 7
        if (spec.version >= 7) {
            for (r in 0..5) {
                for (c in 0..2) {
                    setFunctionModule(r, size - 11 + c, false)
                    setFunctionModule(size - 11 + c, r, false)
                }
            }
        }

        // Place data bits in zig-zag order
        val allBits = IntArray(finalStream.size * 8)
        for (i in finalStream.indices) {
            val b = finalStream[i]
            for (bit in 0..7) {
                allBits[i * 8 + bit] = (b ushr (7 - bit)) and 1
            }
        }

        var bitIdx = 0
        var col = size - 1
        var upward = true
        while (col > 0) {
            if (col == 6) col--
            val rows = if (upward) (size - 1 downTo 0) else (0 until size)
            for (r in rows) {
                for (c in col downTo col - 1) {
                    if (!isFunction[r][c]) {
                        modules[r][c] = bitIdx < allBits.size && allBits[bitIdx] == 1
                        bitIdx++
                    }
                }
            }
            upward = !upward
            col -= 2
        }

        // Choose mask with lowest penalty (evaluate masks 0..7)
        var bestMask = 0
        var bestPenalty = Int.MAX_VALUE
        var bestGrid = modules

        for (mask in 0..7) {
            val candidate = Array(size) { r -> modules[r].clone() }
            for (r in 0 until size) {
                for (c in 0 until size) {
                    if (isFunction[r][c]) continue
                    val invert = when (mask) {
                        0 -> (r + c) % 2 == 0
                        1 -> r % 2 == 0
                        2 -> c % 3 == 0
                        3 -> (r + c) % 3 == 0
                        4 -> ((r / 2) + (c / 3)) % 2 == 0
                        5 -> ((r * c) % 2) + ((r * c) % 3) == 0
                        6 -> (((r * c) % 2) + ((r * c) % 3)) % 2 == 0
                        else -> (((r + c) % 2) + ((r * c) % 3)) % 2 == 0
                    }
                    if (invert) candidate[r][c] = !candidate[r][c]
                }
            }
            applyFormatBits(candidate, mask)
            if (spec.version >= 7) applyVersionBits(candidate, spec.version)
            val penalty = computePenalty(candidate)
            if (penalty < bestPenalty) {
                bestPenalty = penalty
                bestMask = mask
                bestGrid = candidate
            }
        }
        return bestGrid
    }

    private fun applyFormatBits(grid: Array<BooleanArray>, mask: Int) {
        val size = grid.size
        // ECC Level L = 01
        val data = (0b01 shl 3) or mask
        var rem = data
        repeat(10) {
            rem = (rem shl 1) xor (((rem ushr 9) and 1) * 0x537)
        }
        val bits = ((data shl 10) or rem) xor 0x5412

        // Copy 1: around top-left
        for (i in 0..5) grid[8][i] = ((bits ushr (14 - i)) and 1) == 1
        grid[8][7] = ((bits ushr 8) and 1) == 1
        grid[8][8] = ((bits ushr 7) and 1) == 1
        grid[7][8] = ((bits ushr 6) and 1) == 1
        for (i in 0..5) grid[5 - i][8] = ((bits ushr (5 - i)) and 1) == 1

        // Copy 2: bottom-left & top-right
        for (i in 0..6) grid[size - 1 - i][8] = ((bits ushr (14 - i)) and 1) == 1
        for (i in 0..7) grid[8][size - 8 + i] = ((bits ushr (7 - i)) and 1) == 1
    }

    private fun applyVersionBits(grid: Array<BooleanArray>, version: Int) {
        val size = grid.size
        var rem = version
        repeat(12) {
            rem = (rem shl 1) xor (((rem ushr 11) and 1) * 0x1F25)
        }
        val bits = (version shl 12) or rem
        for (i in 0..17) {
            val dark = ((bits ushr i) and 1) == 1
            val a = size - 11 + i % 3
            val b = i / 3
            grid[a][b] = dark
            grid[b][a] = dark
        }
    }

    private fun computePenalty(grid: Array<BooleanArray>): Int {
        val n = grid.size
        var penalty = 0
        // Horizontal and vertical runs
        for (r in 0 until n) {
            var runLen = 1
            for (c in 1 until n) {
                if (grid[r][c] == grid[r][c - 1]) {
                    runLen++
                } else {
                    if (runLen >= 5) penalty += 3 + (runLen - 5)
                    runLen = 1
                }
            }
            if (runLen >= 5) penalty += 3 + (runLen - 5)
        }
        for (c in 0 until n) {
            var runLen = 1
            for (r in 1 until n) {
                if (grid[r][c] == grid[r - 1][c]) {
                    runLen++
                } else {
                    if (runLen >= 5) penalty += 3 + (runLen - 5)
                    runLen = 1
                }
            }
            if (runLen >= 5) penalty += 3 + (runLen - 5)
        }
        // 2x2 blocks
        for (r in 0 until n - 1) {
            for (c in 0 until n - 1) {
                val color = grid[r][c]
                if (grid[r][c + 1] == color && grid[r + 1][c] == color && grid[r + 1][c + 1] == color) {
                    penalty += 3
                }
            }
        }
        return penalty
    }

    fun renderBitmap(
        content: String,
        sizePx: Int = 512,
        darkColor: Int = Color.rgb(10, 22, 46), // #0A162E Idgital Navy
        lightColor: Int = Color.WHITE,
        quietZoneModules: Int = 3
    ): Bitmap {
        val matrix = generateMatrix(content)
        val totalModules = matrix.size + quietZoneModules * 2
        val scale = maxOf(1, sizePx / totalModules)
        val actualSize = totalModules * scale
        val pixels = IntArray(actualSize * actualSize) { lightColor }

        for (r in matrix.indices) {
            for (c in matrix.indices) {
                if (!matrix[r][c]) continue
                val startY = (r + quietZoneModules) * scale
                val startX = (c + quietZoneModules) * scale
                for (dy in 0 until scale) {
                    val rowOffset = (startY + dy) * actualSize + startX
                    for (dx in 0 until scale) {
                        pixels[rowOffset + dx] = darkColor
                    }
                }
            }
        }

        return Bitmap.createBitmap(actualSize, actualSize, Bitmap.Config.ARGB_8888).apply {
            setPixels(pixels, 0, actualSize, 0, 0, actualSize, actualSize)
        }
    }
}
