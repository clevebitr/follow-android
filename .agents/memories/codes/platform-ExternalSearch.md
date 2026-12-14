# 唤起对方应用的边界

- 只把关键词交给哔哩哔哩客户端或网页搜索页，由用户自己挑视频再分享回来。
  应用内不调用搜索接口、不解析搜索结果页：那等于替站点抓取内容，风险与收益不对等。
- 唤起顺序固定为「客户端 scheme → 官方网页」，两步都要能吃住
  `ActivityNotFoundException` 与 `SecurityException`：目标可能未安装、被停用或被策略拦下。
- 外跳的 Intent 必须带 `FLAG_ACTIVITY_NEW_TASK`：调用方可能来自没有 Activity 的上下文。
