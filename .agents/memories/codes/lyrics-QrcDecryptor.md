# 定制三重 DES 与 zlib 解压

- QRC 密文用腾讯定制的 D-E-D 三重 DES，S 盒（S2[23]=15、S4[53]=10）与 IP/FP/E/P 置换
  都与标准 DES 不同，不能换成平台的 DESede；轮密钥按 K1 解密序、K2 加密序、K3 解密序内置。
- 解密后先去掉尾部零字节再交给 `inflateZlibOrNull` 解压成 UTF-8；解压失败或十六进制
  非法一律返回 null，调用方按「无逐字歌词」处理。
- zlib 解压在平台侧用 `java.util.zip.Inflater` 实现（`QrcInflate.android.kt`），
  失败时返回 null；共享层不引 Java 类。
- 算法为纯 Kotlin 位运算，数据量不大但会占用 CPU；调用方在 `Dispatchers.Default` 上执行，
  并用固定密文单测验证定制 S 盒与解压链路（`QrcDecryptorTest`）。
