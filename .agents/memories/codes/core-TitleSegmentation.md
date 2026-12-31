# 回退与词典

- `segmentTitleWords` 先调用平台实现：Android 用 `android.icu.text.BreakIterator` 按标题脚本选择中文、日文或韩文词典分词，
  桌面端与测试环境返回 null，回落到通用回退分词。
- 回退分词按字符类别切分：拉丁字母与数字连续段保持整词，中日韩连续段做最大长度 4 的词典匹配；
  功能字与虚词单字成词，未命中词典的连续文本按双字切分。词典只覆盖常见词，不要为实现分词引入重依赖。
- 标点、括号与空白统一作为分隔符丢弃；纯符号不会成为候选项。
- `MetadataMatchSheet` 分词阶段按艺人词、标题词分组展示，只有用户点选的词按原顺序拼成检索词；
  修改分词策略时同步检查 `TitleSegmentationTest` 的词组顺序断言。

## 涉及文件

- `shared/src/commonMain/kotlin/dev/follow/music/core/TitleSegmentation.kt`
- `shared/src/androidMain/kotlin/dev/follow/music/core/TitleSegmentation.android.kt`
- `shared/src/desktopMain/kotlin/dev/follow/music/core/TitleSegmentation.desktop.kt`
- `shared/src/commonMain/kotlin/dev/follow/music/ui/player/MetadataMatchSheet.kt`
