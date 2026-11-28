# 地点选择（Android）

待办的地点由 `core` 的 `LocationInput`（名称、纬度、经度、是否地点提醒）写入，规则与 Swift `locationChanges` 相同：纬度和经度必须成对出现，范围分别为 ±90 和 ±180。

## 接口
`app/.../ui/LocationPicker.kt`

- `Place(name, latitude?, longitude?)`：选点结果。
- `LocationPicker`：`title` 加一个 `@Composable Content(initial, onPick)`。编辑页和新建页通过 `LocationPickers.default` 调用。
- `ManualLocationPicker`（默认，随包提供）：地点名称加可选的纬度、经度输入框，`PlaceInput.parse` 校验。无 SDK、无密钥、无网络。
- `AMapLocationPicker`：高德地图选点的扩展点，**未实现**（`Content` 直接 `TODO`），也没有加入 `LocationPickers.all`。

## 方案评估
| 方案 | 结论 |
|---|---|
| 手动填写 | 采用。零依赖、可测试，足够保存名称与坐标。 |
| 系统（`Geocoder` / `ACTION_PICK` 地图应用） | `Geocoder` 在华为等无 Google 服务的设备上常返回空，没有可靠的地图选点界面，不采用。 |
| OpenStreetMap（osmdroid / MapLibre） | 不需要密钥，但瓦片服务有使用政策限制，坐标系为 WGS84，而云端待办按 GCJ-02 保存，需要额外转换，暂不引入。 |
| 高德 SDK | 与 iOS/macOS 一致（GCJ-02），但需要 Key、隐私合规声明和 SDK 依赖。Key 不进仓库，留作扩展点。 |

## 接入高德的步骤
1. 在高德开放平台为包名 `ai.racore.biandan` 申请 Key，放入未提交的 `local.properties`（或 CI 机密），通过 `manifestPlaceholders` 注入，不写入仓库。
2. 添加 SDK 依赖，补全 `AMapLocationPicker.Content`：显示地图，选点后调用 `onPick(Place(name, lat, lng))`。
3. 把实例加入 `LocationPickers.all`，并在 UI 里提供切换入口。
