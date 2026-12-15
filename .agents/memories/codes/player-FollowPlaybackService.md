# 哔哩哔哩音轨的请求约束

- 音轨地址绑定来源页，缺少 `Referer: https://www.bilibili.com/` 一律 403；
  必须在数据源层统一注入，播放器本身无需感知。
- 直链带时效，不能落盘；重启后按 bvid 重新解析，因此曲库只存元数据。
- `playurl` 的 `dash.audio` 有多条码率，取 `bandwidth` 最大的一条；
  不要加 `platform=html5`，那样接口只返回含画面的 durl，拿不到纯音轨。
- `MediaSessionService` 的 `onTaskRemoved` 要在「没有播放内容」时主动停止，
  否则后台常驻通知会一直挂着。

# 双播放器交叉淡化与交接

- 单 ExoPlayer 不能同时播两路音频，真交叉淡化需要第二个 ExoPlayer（影子播放器）：
  主播放器距结尾 `时长 + 2 秒` 时创建影子实例、只 `prepare()` 预载下一首且音量为 0；
  剩余时长进入淡化窗口且影子 `READY` 后才开始按等功率曲线（`LoudnessMath.crossfadeGains`）
  同步写两个 `volume`。
- 影子播放器只放「下一首」一个媒体项，不复制主播放器队列与 shuffle 顺序：
  本应用的播放列表本来就只保当前 + 预排的一首，交接后 App 监听到曲目变化会重新
  `prepareNext` 追加下一首；复制整条队列反而会与旧的 shuffle 状态打架。
- 交接用 `MediaSession.setPlayer(shadow)` 把会话切到已经接着播的影子实例，
  再把旧播放器结算响度并 `release()`；交接必须在主播放器自动切歌（`AUTO`）
  那一下之前完成，否则新旧两路会各播一遍。距结尾 150ms 时就提前交接。
- 影子播放器绝不能挂主播放器的 `Player.Listener`：`onMediaItemTransition` 等回调不带
  播放器参数，误挂会把影子的事件当成主播放器事件，导致刚准备好的淡化被自己取消。
- 只在自然播完自动切歌时淡化：暂停、拖动进度、上下首、改队列、切到单曲循环都会取消过渡，
  取消时释放影子并恢复主播放器音量；重复模式为 `REPEAT_MODE_ONE` 时不启动。
- `PlaybackLiveUpdate` 在交接时要先摘掉旧播放器的监听再挂新播放器，否则旧播放器的
  残留事件会继续改实时活动通知。
