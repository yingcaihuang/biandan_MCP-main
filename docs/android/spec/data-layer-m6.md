# 数据层 M6（Room v3、设置、密钥、番茄钟状态、新写操作）

Swift 对照：`Store/LocalStore.swift`、`Sync/BiandanService+Tasks.swift`（planDelete / editTaskGoal）、`BiandanService.createList`。
Kotlin：`data/AppDatabase.kt`（`MIGRATIONS` 1→2→3，无破坏性回退）、`Entities.kt`、`Daos.kt`、`WritePlans.kt`、`RoomDataSource.kt`、`AppSettings.kt`、`SecretStore.kt`、`PomodoroStateStore.kt`、`app/auth/KeystoreSecretStore.kt`。

- **Room v3**：新增 `import_source`（每个来源自己的同步周期 `syncIntervalMinutes`，0 = 一次性）、`import_item`（外部 uid → 本地任务 id，主键 sourceId+externalUid）、`import_log`。旧表不动。CalDAV 密码不进库，存在 `SecretStore`（名称 `caldav.<sourceId>`）。
- **不新增本地提醒表**：提醒仍是任务字段（`isRemind/remindDate/remindTime`），通知排程由后续 FEAT 在应用层读任务生成。
- **番茄钟状态**：用 DataStore（`PomodoroStateStore`，单条 JSON），不用 Room；会话基于墙钟，进程被杀后恢复即继续倒计时。读不出来按「没有计时」处理。
- **设置**：`SettingsStore`（DataStore Preferences）。AI Key、CalDAV 密码只走 `SecretStore`（Keystore AES-GCM，`noBackupFilesDir/secrets`）。
- **新写操作**（均在 `DataSource`，经 `SwitchingDataSource` 的写开关，真实库关开关时一律 `ReadOnlyModeException`）：`setSubtasks`、`setReminder`、`deleteTask(scope)`、`createList`。收藏、移到象限/分类、改期、放弃已有（`setCollected/setQuadrant/setList/reschedule/abandon`）。
  - 删除规则由 `WritePlans.planDelete` 移植：重复任务必须选范围；删除最后一个实例时连任务一起删；仍留实例时按剩余实例重算任务 `isFinish`。仅存在于本地、create 还在 outbox 的记录，删除时直接撤销 create，不发 delete。
  - 子任务：最多 20 项且不能为空；已有进度时不能在「子任务/目标次数」间切换，也不能调整或删除原有子任务。
