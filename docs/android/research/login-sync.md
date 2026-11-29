# Login and sync research (Android)

Scope: research and decisions only. No real login or network call was made. Code added: pure Kotlin interfaces and fakes in `BiandanAndroid/core`.

## Findings
1. The OAuth client is a registered Web client. Its only callback is `https://www.biandangroup.com/#/biandan_online`. A custom scheme (`ai.racore.biandan://`) or Android App Link is not registered, so a normal native redirect cannot receive the code.
2. macOS solves this with a loopback listener at `127.0.0.1:42681` that the website page forwards to. iOS uses `ASWebAuthenticationSession`, with pasting the callback link as fallback. Android has the same options below.
3. Tokens: refresh token (about 180 days) and device grant are stored together; access token stays in memory. Client secret never leaves the renewal service.
4. Sync is a direct client of `driveapis.cloud.huawei.com.cn`; reads use an access token from the renewal service. Pull is all-or-nothing; writes use `baseversion` and a three-way merge on 409.

## Login options for Android
| Option | How | Pros | Cons / risk |
| --- | --- | --- | --- |
| A. Paste callback link (as iOS fallback) | Open authorize URL in Chrome Custom Tabs; user copies the final URL or code back; `OAuthRequest.codeFromCallback` parses it | Works with today's registration; easy; testable offline | Poor UX; Custom Tab may drop the tab when the app is backgrounded (Android keeps app alive, low risk) |
| B. Loopback listener | App listens on `127.0.0.1:42681` (ServerSocket) while a Custom Tab is open; website forwards there | Same as macOS, no new registration | Android cleartext to loopback needs a network security config exception; the app may be suspended in background; Android 14+ restrictions on background network; Host header and state checks required |
| C. WebView interception (design only, untested) | In-app WebView loads authorize URL; `shouldOverrideUrlLoading` / `onPageStarted` watches for the redirect URI, reads `code` and `state` from query or fragment, cancels the navigation | No server, smooth UX | Huawei may block embedded WebViews or show captcha issues; redirect uses a `#/` fragment route so parsing must handle fragment; users type passwords in an app-controlled view (security expectation, Google-style policy); not verified against Huawei |
| D. Register an App Link / custom scheme redirect | Ask the owner to register a new redirect and extend the renewal service | Best UX and standard | Needs the Huawei console and server change; out of our hands |
| E. Huawei Account Kit (HMS) | SDK sign-in | Native | Requires HMS and a different client; token must still work with the sync API and renewal service; not verified |

WebView design (C), for later: `WebViewClient.shouldOverrideUrlLoading(request)`: if `request.url.toString().startsWith(REDIRECT_URI)` then extract params from `url.query` and from the part after `#?`, verify `state` equals the in-memory state, hand over `code`, return true (stop loading). Clear cookies and cache after login. Do not log URLs (they contain the code).

## Recommendation (not decided)
Ship A first because it is reachable with zero new infrastructure and testable; try B as an enhancement; request D from the owner for the long run. C only after a manual check on a real device that Huawei's page works in a WebView.

## Credential storage
Android Keystore AES-GCM key + `EncryptedFile`/DataStore blob holding `{refresh_token, device_grant, refresh_issued_at}`; disable backup of that file (`android:allowBackup=false` or exclude rule). Profile (nickname, avatar URL) may be stored plainly.

## Sync plan
1. Implement `OkHttpCloudApi : CloudApi` and `RenewingAuthProvider : AuthProvider` in a new module, after owner confirms option and test account.
2. Pull in WorkManager (foreground trigger first), apply into Room in one transaction, with `sync_meta` bookkeeping.
3. Outbox replay with `RetryPolicy` and `ConflictMerge`; port `AttributeMatch` and `RawRecord.normalize` first.
4. Test against a dedicated Huawei test account only; never real user data.

## Risks
- Huawei account lockout or captcha if automated; use a test account manually.
- Unofficial API: header values (`x-hw-app-version`), env flag and fields may change.
- Rate limits (429) and cursor repeats must abort cleanly.
- Tokens must never appear in logs, crash reports or screenshots (the authorize callback URL contains the code).
- Terms of use for third-party clients are not reviewed here.

## Decisions needed from the user
1. Login approach: A, B, C, D or E (recommended A then D).
2. Can the owner register a new redirect (custom scheme or App Link) and extend the renewal service?
3. Is a Huawei test account available for the first real sync test, and may a test build contact the sync host?
4. Is HMS/Huawei-device-specific work wanted at all?
5. Conflict policy: keep "cloud wins" as on iOS/macOS?
6. Should Android write to the cloud in the first release, or stay read-only (pull) first?
