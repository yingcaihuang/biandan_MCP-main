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
