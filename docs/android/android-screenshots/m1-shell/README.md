# M1 shell screenshots

Captured on AVD `biandan_phone` (1080x2400) and `biandan_tablet` (pixel_tablet, 2560x1600), API 35.

| File | Compared with | Result |
|---|---|---|
| phone-default.png | ui-reference/02-list/iphone-list-default.png | Warm gradient, top bar (menu, title, rainbow ring, avatar) and floating 5-tab capsule match. Content ends above the bar, nothing shows beneath it. |
| phone-drawer.png | ui-reference/12-drawer-sidebar/iphone-drawer-default.png | 视图 group with count badges, red 逾期/日程冲突, selected row tinted. 分类 group is below the fold (scrollable). |
| tablet-default.png | ui-reference/14-ipad-tablet/* | 300dp sidebar + full-width content, bar centered (max 520dp), no detail pane. |

## Differences
- No search field, progress card or FAB yet (later milestones).
- Drawer sheet and page use `systemBarsPadding`, so the drawer does not extend under the status/nav bars (a strip of background shows at top and bottom).
- Material icons differ from SF Symbols; glass blur is not visible on a flat background.
- Tablet breakpoint uses `BoxWithConstraints` (>=600dp) instead of `currentWindowAdaptiveInfo`, to avoid the adaptive dependency.
- Counts are placeholders.
- Swiping from the very screen edge triggers system back; open the drawer via the menu button (or swipe from ~x=40).
