# Auth / OAuth spec (Android)

Status (M5): implemented. Pure parts in `core/.../Cloud.kt`; HTTP and renewal in `:network` (`OAuthTokenClient`, `TokenRenewer`, `RenewingAuthProvider`); Keystore store, WebView interception, loopback receiver and `AuthController` in `:app`. Verified only against MockWebServer and fakes. The real Huawei endpoints and the real WebView page have not been exercised by automated tests; see `REAL_DATA_TESTING.md`. The in-app WebView is the main path, a system-browser path (ACTION_VIEW + foreground 127.0.0.1:42681 listener) and paste of a callback link or code are alternatives.

Swift sources (authority): `Auth/OAuthFlow.swift`, `Auth/TokenProvider.swift`, `Auth/RenewalStatus.swift`; Python reference described in `docs/developers/cloud-access.md` section 2.

## Fixed configuration (`OAuthConfig`)
| Item | Value |
| --- | --- |
| authorize | `https://oauth-login.cloud.huawei.com/oauth2/v3/authorize` |
| token | `https://oauth-login.cloud.huawei.com/oauth2/v3/token` |
| client_id | `5765880207852987515` (public client, no secret in the app) |
| redirect_uri | `https://www.biandangroup.com/#/biandan_online` (the only registered callback; also used in the code exchange) |
| scope | `openid profile`, `access_type=offline` |
| state | `biandan-local-v1.` + 32 random bytes as unpadded Base64URL |
| PKCE | verifier = 48 random bytes as unpadded Base64URL; challenge = Base64URL(SHA-256(verifier)), method `S256` |
| renewal | `POST https://auth.biandangroup.com/v1/device` (first time) then `/v1/refresh` with `Authorization: Bearer <device_grant>`; body `{"refresh_token": ...}` |

PKCE challenge is covered by the 3 golden cases (`GoldenPkceTest`). `OAuthRequest.authorizationUrl`, `tokenForm(code)` and `codeFromCallback(text)` are tested in `OAuthRequestTest`.

## Flow
1. Create `OAuthRequest` (verifier + state, memory only).
2. Open `authorizationUrl` in a browser surface.
3. The registered redirect is a web page on biandangroup.com. The macOS app listens on `127.0.0.1:42681/biandan/callback`, where the website forwards `code` and `state`. The iOS app uses `ASWebAuthenticationSession`, with "paste the callback link" as fallback (`code(fromCallback:)`).
4. Check `state` (constant-time compare in Swift), reject duplicates or `error`.
5. POST the token form (grant_type, client_id, redirect_uri, code, code_verifier). Response: `access_token`, `refresh_token`, `expires_in`, optional `id_token`.
6. Store `refresh_token` and `device_grant` together (Swift: Keychain; Android: Keystore-encrypted storage). Keep the access token in memory only; treat it as expired `min(60, 10%)` seconds early.
7. Renewal: no device grant -> `/v1/device`; else `/v1/refresh`. Merge concurrent refreshes into one. After a 401 from the sync API retry only that request with a fresh token (`accessToken(rejected = old)`).

Renewal error handling: `401 reauthorization_required` clears local credentials and asks for a new login; 403/429/503/network keep the credentials and retry later. Refresh token lifetime is about 180 days (estimate, not readable); device grant may be a JWT whose `exp` is exact. Re-login date = earlier of the two (`RenewalStatus`, not ported yet).

Profile: nickname and avatar are read from the `id_token` payload (`display_name`, `nickname`, `name`, `email`, `picture`), display only, signature not verified.

## Kotlin interfaces
`AuthProvider { isSignedIn, accessToken(rejected), signOut() }`, `FakeAuthProvider`, `AccountProfile`, `AuthException` (NotSignedIn, Denied, InvalidResponse, ReauthorizationRequired, RenewalUnavailable). Not ported: `StoredCredential`, `CredentialStore` (Keystore), `RenewalStatus`, id_token parsing, loopback listener (not usable on Android).
