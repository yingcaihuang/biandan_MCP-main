# Testing with a real account (read-only)

Nobody has logged in with a real account during development. This guide is for you to do it on the phone.

## Before you start
- Install the debug build (`BiandanAndroid/scripts/build.sh`, then `adb -s <phone> install -r app/build/outputs/apk/debug/app-debug.apk`) and open 便单.
- The first screen is the login page. The debug-only 演示模式 button uses fake data and never touches the network; do not use it for real-data checks.
- Writes to the cloud are off. Leave them off for the first runs.

## Login
1. Tap 使用华为账号登录. The Huawei page opens inside the app. Sign in yourself; the app never fills credentials.
2. When Huawei redirects to the registered page, the app catches the URL before the page loads and exchanges the one-time code. You land on the list and a 首次同步中 overlay shows per-kind progress.
3. If the page is blank, blocked or loops: tap 取消, then use 在浏览器中登录. Finish in the browser, copy the final address (it contains `code=` and `state=`), return to the app, choose 粘贴回调链接 / 授权码 and submit. A bare code also works. The pending attempt lives only in memory: do not kill the app between starting and pasting.
4. Messages: "回调内容无效" means wrong state or no code (start over); "网络不可用" means retry; "登录服务返回错误" means log in again.

## What you should see
- 全部待办 and the other tabs filled with your cloud data. Compare counts with the web or Mac app.
- 设置 (tap the avatar) shows 最近同步. Pull again with 立即同步. Returning to the app after 5 minutes pulls automatically; a background pull runs about every 15 minutes while online.
- Tapping a task action (complete, move, edit) shows 只读模式，未修改任何数据 and changes nothing. This is intended.

## Diagnostics (设置 → 诊断)
Shows sign-in state, nickname, version, last sync, estimated days until re-login, background sync state, cloud/local counts per kind (these should match after a sync), pending uploads, the last error (redacted) and the write switch. Counts that differ between 云端拉取 and 本机 mean the apply step failed: export the log.

## Export the log
诊断 → 导出脱敏诊断日志 opens the share sheet with a text file. It contains counts, times, versions and a redacted error, with no tokens, ids, titles or task content. Check it before sharing.

## Sign out
- 退出登录（保留缓存）: removes the credential, keeps the local copy.
- 退出并清除本机数据: also empties the local copy. The cloud is never touched.
- If renewal says the login is no longer valid, the app returns to the login page with a banner and keeps the cache.

## Testing writes safely (only if you want to)
1. Use a throwaway task on an account you can afford to edit. Back up first (export from the web or Mac app).
2. 诊断 → 允许写入云端 → confirm "将修改你的真实云端数据".
3. Make one small edit (for example complete one throwaway task), then 立即同步. Check on another device. Check 待上传修改 returns to 0.
4. Switch it off again afterwards. Conflicts are resolved with the cloud winning on fields another device changed.
Replay code is only covered by fake-server tests; the first real write is the first real run.

## Risks and unknowns
- The Huawei login page inside a WebView is untested; the browser/paste path is the fallback.
- The browser path reaches the app only if the redirect lands on the loopback address; the registered redirect is the web page, so expect to paste.
- Sync is a full pull each time; a large account may take a while on a slow network.
- Refresh tokens last about 180 days (estimate). The diagnostics page shows the estimated date.
- Edits in demo mode are overwritten by the next fake pull.

## 提醒与通知（华为 / 荣耀电池优化指引）

应用内入口：设置 › 通知与提醒（可申请通知权限、跳转精确闹钟设置、发送测试通知、打开电池优化设置）。

华为 / 荣耀（EMUI / MagicOS）会在锁屏后冻结后台应用，到点提醒可能延迟或不响。真机请这样设置：

1. 设置 › 电池 › 启动管理，找到「变单」，关闭「自动管理」，打开「自启动」「关联启动」「后台活动」。
2. 设置 › 电池 › 忽略电池优化（或应用启动管理），把「变单」设为不优化。
3. 在最近任务里给「变单」加锁，避免被一键清理。
4. Android 13 及以上需允许通知权限；Android 12 需在「闹钟和提醒」里允许精确闹钟（13+ 由 USE_EXACT_ALARM 自动授予）。

说明：提醒只在本机弹出，不向云端写任何数据。通知上的「完成 / 放弃」走与界面相同的写入保护：「允许写入云端」关闭时，真实账号会提示只读而不修改；「稍后」只在本机延后 10 分钟。
## 真机验收清单（M6）
开发者只安装了新包（`adb install -r`，不卸载、不清数据）。以下内容请你在手机上自己看，内容我这边看不到也不会读。
1. 启动与登录状态：打开便单，应直接进入列表而不是登录页（登录凭据在 Keystore 文件里，覆盖安装不会丢）。若回到登录页，请告诉我。
2. 数据：全部待办、日历、四象限、打卡的数量与云端/Mac 版一致；打卡页每个事项只出现一张卡。
3. 下拉刷新：在清单或打卡页向下拉，出现转圈并同步，设置里「最近同步」时间更新。
4. 通知：设置 › 通知与提醒，允许通知后点「发送测试通知」。
5. 闹钟：给一条明天的待办设提醒（注意：真实账号下写入默认关闭，会提示只读，无法改数据；要测到点提醒请先在演示模式或开启写入开关，见下）。Android 12 需在「闹钟和提醒」允许精确闹钟。
6. 前台服务：开始番茄钟，下拉通知栏应有倒计时通知；锁屏后仍在走；顶部胶囊点击可暂停/结束。
7. 小组件：桌面添加「今日待办」，应显示今日未完成事项（只读，点按打开应用）。
8. 导入：设置 › 导入日程，添加 URL 订阅或系统日历来源，选同步周期。导入会往待办库写入，真实账号下受写入开关限制，关闭时只会提示只读。
9. 写入开关警告：诊断页「允许写入云端」打开后，编辑、勾选、导入、通知上的「完成/放弃」都会修改真实云端数据。先备份，用一条测试待办试，试完关掉。
10. 华为电池优化：见上文「提醒与通知」，否则锁屏后提醒可能延迟。
