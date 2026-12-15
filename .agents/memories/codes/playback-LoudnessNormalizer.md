# 双模式增益与缓存

- 响度均衡挂在 Media3 的 `AudioProcessor` 链上（`DefaultAudioSink.Builder.setAudioProcessorChain`），
  不依赖 MediaCodec 效果器，因此 PCM16 与 PCM float 输出都能处理；其他编码直接返回
  `AudioFormat.NOT_SET` 绕过，不能抛异常把整条播放链打断。
- 未缓存曲目边播边累计：每块先按输入（未加增益）算 RMS 与峰值，再平滑逼近目标增益；
  降低快（0.25 秒）、提升慢（4 秒），整首播完后把 `rmsDb/peak/analyzedMs` 交给服务写进
  `loudness.json`，下次起按记录算固定增益（`LoudnessMath.gainForRecord`）。
- 静音块不计入响度（否则长间奏会把整体 RMS 拉低、增益被推高），但计入「已处理时长」；
  已处理时长不足 15 秒或曲目一半时不落盘，避免只播了一小段就写坏缓存。
- 峰值保护分两处：算目标增益时先用峰值上限（约 -2 dBFS）压住，再对每块做 look-ahead 限幅，
  两个限制都取最小值，防的是增益叠加后的削波。
- 统计用锁保护（主线程换曲/结算与音频线程累计有竞争），逐块增益与限幅器只在音频线程；
  每块带 generation 校验，切曲瞬间的旧缓冲不会被记到新曲目上。
- 曲目绑定由服务在换曲与 `STATE_ENDED` 时调用 `startTrack/finishTrack` 完成，
  处理器自己不持有播放器引用；缓存在服务里按曲目 id 存 `ConcurrentHashMap`，
  IO 线程串行写整份 `loudness.json`。
