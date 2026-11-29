# Cloud sync spec (Android)

Status (M5): read-only full pull implemented (`OkHttpCloudApi` in `:network`, `SyncEngine` in `:data`, resume sync after 5 min, WorkManager every 15 min). Outbox replay exists behind the `allowCloudWrites` flag (default off, confirm dialog) and is covered by fake/MockWebServer tests only; it has never been run against the real cloud. While the flag is off the real mirror refuses edits (只读模式，未修改任何数据).

Swift sources: `Cloud/{SyncAPIClient,HTTPTransport,RetryPolicy}.swift`, `Sync/{SyncEngine,Outbox,ConflictMerge}.swift`; reference doc `docs/developers/cloud-access.md` section 3.

## Endpoint
Base `https://driveapis.cloud.huawei.com.cn/sync/v1/rongqi`. Kinds: `Task`, `showTask`, `favorites`, `tomato` (`RecordKind.wire`).
Headers: `Authorization: Bearer <access>`, `Accept: application/json`, `x-hw-sync-env: dataSync2DP`, `x-hw-app-version: 16.3.0.001` (value from the Swift client), `x-hw-trace-id: 07200_02_<epoch ms>_<8 digits>`, `Content-Type: application/json` on bodies.

| Operation | Request |
| --- | --- |
| check | `GET /about` |
| list | `GET /kinds/{kind}/record?fields=nextCursor,records(kind,id,attributes,createdTime,editedTime,version)&pageSize=1..100[&cursor=]` |
| get | `GET /kinds/{kind}/record/{id}?fields=...` (needs id, integer version, attributes) |
| create | `POST /kinds/{kind}/record`, body `{"attributes":{...}}`, non-empty |
| update | read latest, check version, `PATCH ...?baseversion=N` with merged full attributes; `id1`/`id2` immutable (`id2` may change for showTask reparent), `id3` of favorites and `time` of tomato immutable |
| delete | read latest, check version, `DELETE ...?baseversion=N`; the default list ("未分类") cannot be deleted |

Record ids are path-escaped (unreserved kept, everything else `%XX`; empty, `.` and `..` rejected). List response may use `records` or `recordList`; rows are normalized (`RawRecord.normalize`, not ported yet).

## Pull (read-only sync, `SyncEngine`)
Order: favorites, Task, showTask, tomato. Pull all four tables completely, then apply in one DB transaction. Any failure (repeated cursor, more than 200 pages, network, auth) leaves local data untouched. Concurrent syncs merge into one. `CloudApi.listAll` implements the paging guard.

## Retry (`RetryPolicy`)
At most 3 attempts. 429 retried for every method; 503 only for GET (avoid duplicate writes). Wait = `Retry-After` capped at 10 s, else 0.5, 1, 2 s.

## Outbox and conflicts
Outbox holds replayable business commands (complete, progress, subtask, update, move, reschedule, reminder, location, list update, focus). New task, delete and recurrence-rule edits need preview and confirmation, so they are not queued. Transient errors (network, 408, 429, 5xx, renewal unavailable) go to the queue; 409, 404, validation and reauthorization do not. Android Room already has `outbox` and `sync_meta` tables (M3); replay is not implemented.

409 handling (`ConflictMerge.resolve(base, latest, desired)`): same value remotely -> skip; remote unchanged since base -> keep ours and retry (max 3); remote changed to another value -> conflict, cloud wins. Known gap: Swift's `AttributeMatch` compares per key with type tolerance; the Kotlin port uses JSON equality only.

## Not implemented
HTTP client (OkHttp), 401 retry wrapper, `RawRecord.normalize`, outbox replay worker (WorkManager), diagnostics, throttling (`SyncThrottle`), batch concurrency, write-side services (`BiandanService+*`).
