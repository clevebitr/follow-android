# 遮罩与点击穿透

- 新手引导是盖在主界面上方的一层全屏 Box，必须拦住点击，否则空处会点到后面的
  迷你胶囊与底部导航。不要用 `pointerInput` 循环 `awaitPointerEvent().consume()`
  来挡：父节点在 Main 阶段消费 up 事件后，子 `clickable` 在 Final 阶段的自检会看到
  「抬手已被消费」，把点击判为取消，表现为「下一步」按钮按了没反应。
- 正确做法是在根 Box 上挂一个无涟漪的 `clickable(indication = null, onClick = {})`：
  它占住最上层命中路径、消费空白处手势；子按钮的 down 先被子 clickable 消费，
  父 clickable 自动退出，不会抢子按钮的点击；`HorizontalPager` 的拖动也不会被吃掉。
- 引导页自己的系统返回键处理由页内 `PlatformBackHandler` 负责；根层 App 的返回处理
  在 `onboardingVisible` 时禁用，避免重看引导时返回键先触发设置页后退。
