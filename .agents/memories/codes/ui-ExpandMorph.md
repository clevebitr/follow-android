# 与胶囊展开动效的关系

- 条目展开动效与播放页从胶囊展开是同一套插值：进度 0 时容器与条目重合，进度 1 时铺满整屏，
  圆角随进度收窄到 0。公式只有一份，放在 `ui/components/ExpandMorph.kt`，
  `PlayerExpandTransition` 的 `playerContainerRect` / `playerContainerRadius` 直接委托给它。

# 两拍节奏与透明背景

- 展开分两拍：进度前段先让源页面（下层列表）渐隐（`expandMorphSourceAlpha`，0→0.28），
  之后容器才从条目矩形放大展开（`expandMorphContainerProgress`，0.18 起），
  目标页内容在放大过程中淡入（0.32 起）。收起时同一套曲线反向播放：页面缩回、内容淡出、
  最后列表淡回。不要退回「用一个背景色块放大」的做法，那样只是色块盖住页面，没有页面之间的过渡。
- 容器不做底色填充（`containerColor` 为空）：歌单页背景是透明的，容器区域直接透出整窗环境色场，
  铺满后与页面本身完全一致，不存在交接时的颜色跳变。不透明背景的页面才传 `containerColor`。
- 源页面的渐隐靠分页容器上的 `graphicsLayer { alpha = ... }`，进度在绘制阶段读取，
  逐帧不重组；只在动效期间（两三百毫秒）开启，结束后立即回到 1。
- 衔接感主要来自封面变形：`ExpandCoverMorph`（`ui/components/CoverMorph.kt`）在条目封面矩形与
  详情页大封面矩形之间插值，内部按目标矩形布局再平移缩放，避免圆角被拉扁；
  播放页的封面变形也改成调用它。变形期间详情页自己的封面要隐藏（`hideHeaderCover`）。
- 起点由列表条目在 `onGloballyPositioned` 里上报（根坐标矩形 + 圆角 + 封面矩形），终点由详情页
  上报封面矩形；`ExpandOrigins` 内部用快照状态存这两份数据，终点上报晚一两帧也能补上变形。
- 条目矩形是根坐标，而绘制层以内容区（去掉状态栏与限宽留白后的 Box）为原点，
  取用时必须减去内容区的 `positionInRoot`，否则竖屏会整体偏移一个状态栏高度。
- 是否播放动效要在组合期判定（`hasPending`），动效协程启动前的那一帧按起点绘制
  （`entryPending`），否则首帧会先闪一下整屏再跳回条目大小。
- 展开用 `FollowMotion.slowSpatial`，收起用 `CloseViewportSpec`（与播放页缩回胶囊一致）。
- 返回时页面与列表都不能在动画开始前消失：离开详情页后 `shownId` 保留到收起动画结束，
  组合期用 `playlistCollapsing` 判断「已切回分区、收起动画未开始」，这一帧继续画详情页
  并把列表 alpha 压到 0。早期版本靠 `LaunchedEffect` 里记 `leavingId`，返回后会先掉一帧
  再回来，表现为收起时闪两下。
- 目前接入的是歌单详情（歌单页的行与首页歌单格两处入口）；直接从别处跳进歌单不播动效。
