# BilibiliAuth 扫码登录与凭据注入

## 背景

匿名调用 `playurl` 只能拿到 64K/132K 档位，192K 与 Hi-Res FLAC 需要登录态。
全平台（Android 与桌面）共用同一套网页端扫码登录流程。

## 流程

1. `qrcode/generate` 取二维码链接与 `qrcode_key`，界面用 zxing 编码为点阵并绘制。
2. 每 2 秒轮询 `qrcode/poll`：86101 未扫码、86090 已扫码待确认、86038 已过期、0 成功。
3. 成功时从 `data.url` 的查询参数取出 SESSDATA、bili_jct、DedeUserID、DedeUserID__ckMd5 拼成 Cookie。
4. 用 Cookie 调 `x/web-interface/nav` 取昵称与头像；失败时仍保存 Cookie。
5. 凭据存入数据库键值表 `bilibili_account`，进程内通过 `BilibiliSession.cookie` 共享。

## 注入范围

- `BilibiliApi.biliGet` 附加 Cookie 头；`AudioCache.download` 对哔哩哔哩 CDN 请求同样附加。
- 不把 Cookie 加到全局 `FollowHttp` 默认头，避免泄露给其它域名接口；不写日志。
- 选音轨时优先 `mp4a` 与 `flac` 编码再取最大带宽，避免选中桌面端无法解码的杜比 `ec-3`。

## 涉及文件

- `shared/src/commonMain/kotlin/dev/follow/music/net/BilibiliAuth.kt`
- `shared/src/commonMain/kotlin/dev/follow/music/ui/settings/SettingsBilibiliGroup.kt`
- `shared/src/commonMain/kotlin/dev/follow/music/ui/state/FollowBilibiliActions.kt`
- `shared/src/commonMain/kotlin/dev/follow/music/data/BilibiliAccountStore.kt`
