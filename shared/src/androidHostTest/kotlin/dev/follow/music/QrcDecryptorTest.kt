package dev.follow.music

import dev.follow.music.lyrics.QrcDecryptor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** QRC 解密测试：使用固定密文验证定制三重 DES 与 zlib 解压流程。 */
class QrcDecryptorTest {

    @Test
    fun decryptsHexCiphertextToXml() {
        val hex = "0c8d67dd3e549974b64ed2680459f13881aa15d10db4cc8324b86311d0d741bd" +
            "6af5d8724f2b7571b2b2bf976be395e454a23ccb367e464b4d7ff99cb4210ef3" +
            "a1e2596b8a49ba74cab13f86bb894819ca6640b336d2ab180ac79756629108d43" +
            "be5de1f5e10114ee0ecc5a14c64fe1a5fac47512a350ef3"

        val xml = QrcDecryptor.decrypt(hex)
        val expected = "<?xml version=\"1.0\" encoding=\"utf-8\"?><QrcInfos><LyricInfo>" +
            "<Lyric_1 LyricContent=\"[0,1000]你(0,500)好(500,500)\"/></LyricInfo></QrcInfos>"

        assertEquals(expected, xml)
    }

    @Test
    fun rejectsMalformedOrPlaceholderCiphertext() {
        assertNull(QrcDecryptor.decrypt(""))
        assertNull(QrcDecryptor.decrypt("zz"))
        assertNull(QrcDecryptor.decrypt("00"))
        // 没有逐字歌词时返回的占位密文解压不出 zlib 数据，应按解密失败处理。
        assertNull(QrcDecryptor.decrypt("0011223344556677"))
    }
}
