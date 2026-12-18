package dev.follow.music.lyrics

// 腾讯定制 DES，不可改用平台标准实现
// agents see: .agents/memories/codes/lyrics-QrcDecryptor.md#定制三重 DES 与 zlib 解压
/**
 * QQ 音乐 QRC 歌词解密。
 *
 * 接口返回十六进制密文，先按腾讯定制的 D-E-D 三重 DES（非标准 S 盒）解密，
 * 去掉尾部零字节后用 zlib 解压为 QRC XML。无逐字歌词时接口返回占位密文，
 * 解压失败即返回 null，由调用方按没有歌词处理。算法在 commonMain 实现，
 * zlib 解压通过 expect/actual 交由平台完成。
 */
internal object QrcDecryptor {

    /** 解密十六进制密文；失败返回 null。 */
    fun decrypt(hex: String): String? {
        val encrypted = hexToBytes(hex.trim()) ?: return null
        if (encrypted.isEmpty() || encrypted.size % 8 != 0) return null

        val stage1 = desRun(encrypted, SUBKEYS_K1_DEC)
        val stage2 = desRun(stage1, SUBKEYS_K2_ENC)
        val stage3 = desRun(stage2, SUBKEYS_K3_DEC)

        var end = stage3.size
        while (end > 0 && stage3[end - 1] == 0.toByte()) end--
        if (end <= 0) return null

        val inflated = inflateZlibOrNull(stage3.copyOf(end)) ?: return null
        return inflated.decodeToString()
    }

    private fun desRun(data: ByteArray, roundKeys: Array<IntArray>): ByteArray {
        val out = ByteArray(data.size)
        var offset = 0
        while (offset < data.size) {
            val block = desBlock(data.copyOfRange(offset, offset + 8), roundKeys)
            block.copyInto(out, offset)
            offset += 8
        }
        return out
    }

    private fun desBlock(block: ByteArray, roundKeys: Array<IntArray>): ByteArray {
        val bits = permute(bytesToBits(block), IP)
        var left = bits.copyOfRange(0, 32)
        var right = bits.copyOfRange(32, 64)
        for (round in 0 until 16) {
            val f = feistel(right, roundKeys[round])
            val nextRight = IntArray(32) { left[it] xor f[it] }
            left = right
            right = nextRight
        }
        return bitsToBytes(permute(right + left, FP))
    }

    private fun feistel(rightBits: IntArray, keyBits: IntArray): IntArray {
        val x = IntArray(48) { rightBits[E[it]] xor keyBits[it] }
        val out = IntArray(32)
        for (block in 0 until 8) {
            val base = block * 6
            val row = (x[base] shl 1) or x[base + 5]
            val col = (x[base + 1] shl 3) or (x[base + 2] shl 2) or (x[base + 3] shl 1) or x[base + 4]
            val value = SBOX[block][row * 16 + col]
            val perm = OUTPUT_PERMS[block]
            val positions = BLOCK_P_POS[block]
            for (k in 0 until 4) {
                out[positions[k]] = (value shr (3 - perm[k])) and 1
            }
        }
        return out
    }

    private fun bytesToBits(bytes: ByteArray): IntArray {
        val bits = IntArray(bytes.size * 8)
        for (i in bytes.indices) {
            val value = bytes[i].toInt() and 0xFF
            for (j in 0 until 8) {
                bits[i * 8 + j] = (value shr (7 - j)) and 1
            }
        }
        return bits
    }

    private fun bitsToBytes(bits: IntArray): ByteArray {
        val out = ByteArray(bits.size / 8)
        for (i in out.indices) {
            var value = 0
            for (j in 0 until 8) {
                value = (value shl 1) or bits[i * 8 + j]
            }
            out[i] = value.toByte()
        }
        return out
    }

    private fun permute(bits: IntArray, table: IntArray): IntArray =
        IntArray(table.size) { bits[table[it]] }

    private fun hexToBytes(hex: String): ByteArray? {
        if (hex.isEmpty() || hex.length % 2 != 0) return null
        val out = ByteArray(hex.length / 2)
        for (i in out.indices) {
            val high = hex[i * 2].digitToIntOrNull(16) ?: return null
            val low = hex[i * 2 + 1].digitToIntOrNull(16) ?: return null
            out[i] = ((high shl 4) or low).toByte()
        }
        return out
    }

    private fun subkeyRounds(hex: String): Array<IntArray> {
        val raw = hexToBytes(hex) ?: return emptyArray()
        return Array(16) { round ->
            bytesToBits(raw.copyOfRange(round * 6, round * 6 + 6))
        }
    }

    // 三组固定密钥的轮密钥，K1 与 K3 按解密顺序生成，K2 按加密顺序生成。
    private val SUBKEYS_K1_DEC = subkeyRounds(
        "f03a0018caa23082024b5020d0808e1914194984a0408e98532401c28864042d" +
            "8504106101691007508a1048496a001f13109032b0412502890462c9a90113dc" +
            "008602c12330060664c140a1e2004054568b205000b640144c1120182600682c",
    )
    private val SUBKEYS_K2_ENC = subkeyRounds(
        "30a04440a0c9c03c5464a45944e6402b944a42d5220cd422e881430c4c6421c2" +
            "0bc8c8d021119281c6193408d19b160008595019123604694d1548a403650100" +
            "28d5490da1a3a095d1a0892306831186821e00077018864640c4003e2044a8c2",
    )
    private val SUBKEYS_K3_DEC = subkeyRounds(
        "d02c0400ca8210a40443422050288c981011190c80000e88132089c2c0240d09" +
            "890810410b41110544880641494a8016075110721040244251046209a01152c8" +
            "008220d222320404e0824200e201c094268b00c040a620140415400c26102808",
    )

    private val IP = intArrayOf(
        33, 41, 49, 57, 1, 9, 17, 25, 35, 43, 51, 59, 3, 11, 19, 27,
        37, 45, 53, 61, 5, 13, 21, 29, 39, 47, 55, 63, 7, 15, 23, 31,
        32, 40, 48, 56, 0, 8, 16, 24, 34, 42, 50, 58, 2, 10, 18, 26,
        36, 44, 52, 60, 4, 12, 20, 28, 38, 46, 54, 62, 6, 14, 22, 30,
    )
    private val FP = intArrayOf(
        36, 4, 44, 12, 52, 20, 60, 28, 37, 5, 45, 13, 53, 21, 61, 29,
        38, 6, 46, 14, 54, 22, 62, 30, 39, 7, 47, 15, 55, 23, 63, 31,
        32, 0, 40, 8, 48, 16, 56, 24, 33, 1, 41, 9, 49, 17, 57, 25,
        34, 2, 42, 10, 50, 18, 58, 26, 35, 3, 43, 11, 51, 19, 59, 27,
    )
    private val E = intArrayOf(
        31, 0, 1, 2, 3, 4, 3, 4, 5, 6, 7, 8,
        7, 8, 9, 10, 11, 12, 11, 12, 13, 14, 15, 16,
        15, 16, 17, 18, 19, 20, 19, 20, 21, 22, 23, 24,
        23, 24, 25, 26, 27, 28, 27, 28, 29, 30, 31, 0,
    )
    private val SBOX = arrayOf(
        intArrayOf(
            14, 4, 13, 1, 2, 15, 11, 8, 3, 10, 6, 12, 5, 9, 0, 7,
            0, 15, 7, 4, 14, 2, 13, 1, 10, 6, 12, 11, 9, 5, 3, 8,
            4, 1, 14, 8, 13, 6, 2, 11, 15, 12, 9, 7, 3, 10, 5, 0,
            15, 12, 8, 2, 4, 9, 1, 7, 5, 11, 3, 14, 10, 0, 6, 13,
        ),
        intArrayOf(
            15, 1, 8, 14, 6, 11, 3, 4, 9, 7, 2, 13, 12, 0, 5, 10,
            3, 13, 4, 7, 15, 2, 8, 15, 12, 0, 1, 10, 6, 9, 11, 5,
            0, 14, 7, 11, 10, 4, 13, 1, 5, 8, 12, 6, 9, 3, 2, 15,
            13, 8, 10, 1, 3, 15, 4, 2, 11, 6, 7, 12, 0, 5, 14, 9,
        ),
        intArrayOf(
            10, 0, 9, 14, 6, 3, 15, 5, 1, 13, 12, 7, 11, 4, 2, 8,
            13, 7, 0, 9, 3, 4, 6, 10, 2, 8, 5, 14, 12, 11, 15, 1,
            13, 6, 4, 9, 8, 15, 3, 0, 11, 1, 2, 12, 5, 10, 14, 7,
            1, 10, 13, 0, 6, 9, 8, 7, 4, 15, 14, 3, 11, 5, 2, 12,
        ),
        intArrayOf(
            7, 13, 14, 3, 0, 6, 9, 10, 1, 2, 8, 5, 11, 12, 4, 15,
            13, 8, 11, 5, 6, 15, 0, 3, 4, 7, 2, 12, 1, 10, 14, 9,
            10, 6, 9, 0, 12, 11, 7, 13, 15, 1, 3, 14, 5, 2, 8, 4,
            3, 15, 0, 6, 10, 10, 13, 8, 9, 4, 5, 11, 12, 7, 2, 14,
        ),
        intArrayOf(
            2, 12, 4, 1, 7, 10, 11, 6, 8, 5, 3, 15, 13, 0, 14, 9,
            14, 11, 2, 12, 4, 7, 13, 1, 5, 0, 15, 10, 3, 9, 8, 6,
            4, 2, 1, 11, 10, 13, 7, 8, 15, 9, 12, 5, 6, 3, 0, 14,
            11, 8, 12, 7, 1, 14, 2, 13, 6, 15, 0, 9, 10, 4, 5, 3,
        ),
        intArrayOf(
            12, 1, 10, 15, 9, 2, 6, 8, 0, 13, 3, 4, 14, 7, 5, 11,
            10, 15, 4, 2, 7, 12, 9, 5, 6, 1, 13, 14, 0, 11, 3, 8,
            9, 14, 15, 5, 2, 8, 12, 3, 7, 0, 4, 10, 1, 13, 11, 6,
            4, 3, 2, 12, 9, 5, 15, 10, 11, 14, 1, 7, 6, 0, 8, 13,
        ),
        intArrayOf(
            4, 11, 2, 14, 15, 0, 8, 13, 3, 12, 9, 7, 5, 10, 6, 1,
            13, 0, 11, 7, 4, 9, 1, 10, 14, 3, 5, 12, 2, 15, 8, 6,
            1, 4, 11, 13, 12, 3, 7, 14, 10, 15, 6, 8, 0, 5, 9, 2,
            6, 11, 13, 8, 1, 4, 10, 7, 9, 5, 0, 15, 14, 2, 3, 12,
        ),
        intArrayOf(
            13, 2, 8, 4, 6, 15, 11, 1, 10, 9, 3, 14, 5, 0, 12, 7,
            1, 15, 13, 8, 10, 3, 7, 4, 12, 5, 6, 11, 0, 14, 9, 2,
            7, 11, 4, 1, 9, 12, 14, 2, 0, 6, 10, 13, 15, 3, 5, 8,
            2, 1, 14, 7, 4, 10, 8, 13, 15, 12, 9, 0, 3, 5, 6, 11,
        ),
    )
    private val OUTPUT_PERMS = arrayOf(
        intArrayOf(
            0, 1, 2, 3,
        ),
        intArrayOf(
            2, 0, 3, 1,
        ),
        intArrayOf(
            3, 1, 0, 2,
        ),
        intArrayOf(
            3, 2, 1, 0,
        ),
        intArrayOf(
            3, 0, 1, 2,
        ),
        intArrayOf(
            0, 2, 3, 1,
        ),
        intArrayOf(
            3, 1, 2, 0,
        ),
        intArrayOf(
            0, 2, 3, 1,
        ),
    )
    private val BLOCK_P_POS = arrayOf(
        intArrayOf(
            8, 16, 22, 30,
        ),
        intArrayOf(
            1, 12, 17, 27,
        ),
        intArrayOf(
            5, 15, 23, 29,
        ),
        intArrayOf(
            0, 9, 19, 25,
        ),
        intArrayOf(
            2, 7, 13, 24,
        ),
        intArrayOf(
            3, 10, 18, 28,
        ),
        intArrayOf(
            6, 11, 21, 31,
        ),
        intArrayOf(
            4, 14, 20, 26,
        ),
    )
}
