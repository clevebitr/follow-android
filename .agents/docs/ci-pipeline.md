# 持续集成与发布流程

## 综述

仓库的持续集成拆分为四个流程：单元测试、正式版发布、调试版发布与 AI 代码评审，
另有每周一次的缓存滚动清理。发布只由标签驱动，且同一标签已有 Release 时直接跳过，
避免每次推送都跑构建。所有流程共享同一套 Gradle 缓存策略，由独立流程按组滚动回收。

## 目录

- 工作流分工
- 标签与产物约定
- 发布说明与贡献者统计
- 缓存策略与滚动清理
- AI 代码评审
- 所需 Secrets

## 细节

### 工作流分工

| 文件 | 触发 | 职责 |
| --- | --- | --- |
| `.github/workflows/test.yml` | PR、push main、手动 | 运行 `:shared:testAndroidHostTest` |
| `.github/workflows/release.yml` | 推送标签 `v*` | 仅处理正式标签，出 release 包（APK / MSI / DEB）并在 Discussions 发公告 |
| `.github/workflows/debug.yml` | 推送标签 `v*-d` | 仅处理调试标签，出 debug 包（APK / MSI / DEB）并发布为 prerelease |
| `.github/workflows/ai-review.yml` | PR 与 PR 评论命令 | PR-Agent 自动评审与摘要 |
| `.github/workflows/cache-maintenance.yml` | 每周定时与手动 | 滚动清理 Actions 缓存 |

标签发布流程先执行 `preflight` 判断标签类型与 `gh release view` 结果，
类型不符或 Release 已存在时后续构建任务全部跳过。`preflight` 同时解析版本号与
`versionCode`（`major*10000 + minor*100 + patch`）。

### 标签与产物约定

- 正式标签：`vX.Y.Z` 或 `vX.Y.Z-r`，三个构建任务并行：
  Android 任务运行 `:androidApp:assembleRelease` 与 `:tvApp:assembleRelease`，产物
  `follow-<version>-<short>-r.apk`、`follow-tv-<version>-<short>-<abi>-r.apk`；
  Windows 运行 `:desktopApp:packageMsi`，产物 `follow-<version>-<short>-r.msi`；
  Linux 运行 `:desktopApp:packageDeb`，产物 `follow-<version>-<short>-r.deb`。
  三个任务的产物由 `publish` 汇总后发布到同一个正式 Release。
- 调试标签：`vX.Y.Z-d`，三个构建任务并行：
  Android 任务运行 `:androidApp:assembleDebug` 与 `:tvApp:assembleDebug`，产物
  `follow-<version>-<short>-d.apk`、`follow-tv-<version>-<short>-<abi>-d.apk`；
  Windows 运行 `:desktopApp:packageMsi`，产物 `follow-<version>-<short>-d.msi`；
  Linux 运行 `:desktopApp:packageDeb`，产物 `follow-<version>-<short>-d.deb`。
  桌面端不传 `-PfollowRelease=true`，保留调试工具；三类产物由 `publish` 汇总后发布为 prerelease。
- 其它 `v*` 标签（如旧格式）会被两个发布流程跳过，不产生构建。

### 发布说明与贡献者统计

`.github/scripts/release_notes.py` 读取当前标签与最近的同类型历史标签之间的提交，
按 conventional commits 类型归档为「新功能、修复、性能、重构、文档、测试、
构建与持续集成、维护与其他」，并输出每位开发者的提交次数、占比、增删行数、
涉及文件数与逐条变更列表。
上一版本按版本号比较选出低于当前标签的最近同类型标签，不按提交祖先关系筛选：
合并提交或分支合流后旧版本标签不在当前标签的祖先链上，按 `--merged` 会误取更早版本。

存在 `docs/releases/<tag>.md` 时，该文件作为「版本说明」并入自动生成的说明。
说明中的 GitHub 账号以 `@` 形式列出，同时 `@` 仓库所有者。

正式版发布 Release 后，`release.yml` 调用 `.github/scripts/create_discussion.py`
在 Discussions 发布同名公告，正文附带 Release 链接、变更说明与 `@贡献者`；
同一标题已存在时跳过。优先使用 `Announcements` 分类，若自动化账号权限不足，
回退到开放式 `General` 分类。调试版流程不自动发公告，避免测试版本产生噪音。

Release 正文里的 `@` 不会触发通知，只有 Issue、PR、Discussion 等会话中的
`@mention` 才会进入 GitHub participating 通知（并受个人邮件设置控制）。

### 缓存策略与滚动清理

- 所有 Gradle 流程使用 `gradle/actions/setup-gradle` 缓存 Gradle User Home
  （依赖、wrapper 分发与本地构建缓存），并在保存前清理陈旧文件。
- 只有 `test` 流程的 main 分支写入缓存；PR 与标签流程只读复用，避免并发写入
  产生重复条目，标签构建也不会分叉出独立缓存。
- `cache-maintenance.yml` 调用 `.github/scripts/prune_caches.py` 滚动回收：
  按缓存键前缀分组、每组保留最近使用的 3 个条目、删除超过 30 天未使用的条目，
  并把总量压到 8 GiB 以内；超预算时从最久未使用的条目开始删除。
- 手动触发 `cache-maintenance` 时可勾选 `dry_run` 只查看待清理列表。

### AI 代码评审

`ai-review.yml` 通过 `the-pr-agent/pr-agent` 调用 OpenRouter 免费模型路由，
配置位于仓库根目录 `.pr_agent.toml`：

- PR 打开、重新打开或转为可评审时自动执行 review 与 describe，
  improve 保持手动，避免评论过多。
- 评论命令仅允许 `OWNER`、`MEMBER`、`COLLABORATOR` 触发，防止外部用户消耗额度。
- 使用 `pull_request_target` 但不检出 PR 代码，监听事件与读取 PR 数据均通过 GitHub API。
- 未配置 `OPENROUTER_API_KEY` 时打印提示并跳过，不使 PR 检查失败。

### 所需 Secrets

| 名称 | 用途 | 是否必需 |
| --- | --- | --- |
| `GITHUB_TOKEN` | 发布 Release、清理缓存 | 自动提供 |
| `FOLLOW_KEYSTORE_BASE64` | 正式版发布签名 keystore | 正式版签名需要 |
| `FOLLOW_KEYSTORE_PASSWORD` | 发布签名口令 | 正式版签名需要 |
| `OPENROUTER_API_KEY` | AI 代码评审 | 可选，未配置时跳过 |

`release.yml` 还需要 `discussions: write` 权限，该权限已写入工作流配置。

`FOLLOW_KEY_ALIAS` 在正式版流程中固定为 `follow`，如需修改口令相关行为，
同步调整 `androidApp/build.gradle.kts`、`desktopApp/build.gradle.kts` 与 `release.yml`。
桌面端的版本号由 `desktopApp/build.gradle.kts` 生成 `DesktopBuildInfo` 常量，入口启动时写入 `DesktopBuildConfig`；
安装包版本使用纯数字的 `baseVersionName`，本地构建的显示版本另加提交短哈希与构建时间后缀。
正式包传入 `-PfollowRelease=true` 关闭调试标记。
