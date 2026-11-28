# 调休 / 节假日更新 / 节气 / 农历标签
Swift 来源：`S/Core/LunarCalendar.swift`(ChinaMakeup)、`S/Sync/HolidayUpdater.swift`、`I/IOSHelpers.swift`(SolarTerm)、`I/IOSCalendarPage.swift`(lunarText)。
Kotlin：`Holidays.kt`(ChinaMakeup)、`HolidayUpdater.kt`(core，纯解析/合并)、`OkHttpHolidaySource.kt`(:network，HTTP)、`SolarTerms.kt`、`Lunar.kt`(lunarText / festival / cellLabel)。测试：`HolidayTest`、`SolarLunarTest`（core，无网络）、`OkHttpHolidaySourceTest`（:network，MockWebServer 回环）。

- **ChinaMakeup**：内置 2024–2027 年翻转日（工作日放假 / 周末补班）。远程年份只在紧接内置末年且逐年连续时生效，不允许覆盖内置年份；`install` 返回覆盖末年，`resetRemote` 供测试。`flipDays(year, entries)` 把官方放假安排换算成翻转日。`Recurrence` 的「只覆盖 X–Y 年」提示改用动态覆盖范围。
- **HolidayUpdater**：`parse(json, year, nowMillis)` 解析 holiday-cn 年度 JSON（年份必须相符、days 非空、日期有效、只保留 `https://www.gov.cn/` 的 papers、最大 256 KiB）。`checkForUpdates(source, currentYear, nowMillis, save)` 补到「今年 + 1」；`HolidaySource.fetch` 返回 null 表示 404（尚未发布，不算失败），其他错误返回 `Failed`。缓存读写由调用方做（`CachedHolidayYear` 可序列化为 `makeup-<年>.json`），启动时 `install(cached)`，不联网。24 小时检查节流留给 app 层（Swift 用 UserDefaults `biandan.holidayCheckedAt`）。
- **OkHttpHolidaySource**：不跟随重定向、不缓存，404→null，非 200 抛错，��过 256 KiB 抛错，错误信息不含 URL。
- **SolarTerms**：寿星公式，2001–2100 有效，2026 雨水特例 −1；`year(y)` 列出全年 24 节气。
- **农历标签**：`lunarText` = Swift 的格子文案（节气优先，其次农历日名，初一显示月名）；`festival` 返回传统节日（春节/元宵/端午/七夕/中秋/重阳/腊八/小年/除夕）和固定公历节日（元旦/劳动节/国庆节）；`cellLabel` = 节日 > 节气 > 农历日名。节日部分是 Android 新增（iOS 没有），用于日历格。
