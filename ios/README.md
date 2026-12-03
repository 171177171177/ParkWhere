# iOS 版：为什么不能「转换」，以及现在就能用的那一个

## 先说结论

**Android 版不能转换成 iOS 版。** 这不是工作量问题，是三条硬约束：

| 约束 | 说明 |
| --- | --- |
| 语言与框架 | 现有代码是 Java + Android SDK（`LocationManager`、`AlarmManager`、`WebView`、`NotificationChannel`、前台服务）。iOS 上这些 API 不存在，对应的 `CoreLocation` / `UNUserNotificationCenter` / `WKWebView` 是另一套东西。没有自动转换工具能把 Java 编译成 Swift 并保持行为。 |
| 编译工具链 | iOS 应用只能用 Xcode（`xcodebuild`）编译，Xcode 只在 macOS 上运行。当前这台机器是 Windows，`xcodebuild` 不存在。 |
| 签名与分发 | 装到 iPhone 上的每个包都需要 Apple 开发者证书签名（个人账号 $99/年）。没有证书，即便编出 `.ipa` 也装不进去。企业证书或 TestFlight 同理。 |

所以「转化」这条路走不通，只能选下面三条之一。

## 三条路

| 方案 | 需要什么 | 能做 | 做不到 |
| --- | --- | --- | --- |
| **A. PWA（本目录，已完成）** | 一个 HTTPS 静态托管 | 记录车位、地图看车、距离/方位、罗盘指车、一键导航、历史、导出备份、前台提醒 | **后台离车提醒**、后台行程记录（iOS 不允许网页在后台持续定位） |
| **B. 原生 iOS（Swift）** | Mac + Xcode + 开发者账号 | 与 Android 版功能完全对等，含后台守护 | 需要重新实现一遍，约 2000–2500 行 Swift |
| **C. 跨平台（Flutter / RN）** | Mac + Xcode（iOS 侧）+ 相同账号 | 一套代码两端跑 | 需要重写现有 Android 代码；iOS 后台能力仍需原生插件 |

**如果你的核心需求是「走远了手机提醒我车停哪」，只有 B 能满足**——iOS 的后台定位要么靠原生 App 申请 Always 权限，要么做不到。PWA 在这件事上会被系统挂起。

## A：PWA，现在就能用

`index.html` 是一个**单文件应用**，不依赖构建工具，也不依赖后端。

### 部署（任选其一，都需要 HTTPS）

- **Vercel**：把 `ios/` 目录拖进 <https://vercel.com/new>，得到一个 `https://xxx.vercel.app`。
- **GitHub Pages**：新建仓库，上传这几个文件，Settings → Pages 选择分支根目录。
- **任意静态托管 / 自己的服务器**：把整个 `ios/` 目录放上去即可（Nginx/Apache 都行）。

`localhost` 也算安全上下文，本地测试可用 `python -m http.server`。

### 装到 iPhone 主屏

1. Safari 打开部署后的网址（**必须用 Safari**，微信/Chrome 内嵌浏览器不能安装 PWA）；
2. 点底部分享按钮 → **添加到主屏幕**；
3. 从主屏图标启动，全屏运行、没有地址栏，和原生 App 手感一致。

### 首次使用

- 打开会请求定位权限，允许「精确位置」；
- 点「停车在此 · 记住车位」记录当前车位；
- 走回去时：卡片显示距离和方位，罗盘（点「开启罗盘」授权方向传感器）直接指回车；
- 点「导航」→ iPhone 上打开 Apple 地图，国内也可打开高德；
- 「记录」查看历史并切换当前车位；「导出备份」下载 JSON。

### 与 Android 版的功能差异

| 功能 | Android 2.4 | iOS PWA |
| --- | --- | --- |
| 记录车位 / 地图看车 / 距离方位 | ✅ | ✅ |
| 罗盘指车 | ✅ 含 ±15° 轻震 | ✅ 仅高亮（Safari 无 `vibrate`） |
| 深浅模式 | ✅ | ✅ |
| 信息卡折叠 | ✅ | ✅ |
| 一键交给地图 App | ✅ 高德/百度/腾讯/Google | ✅ Apple 地图 / 高德 |
| 历史记录、切换当前车位 | ✅ | ✅ |
| 备份导出 / 导入 | ✅ | 导出 ✅ / 导入 ⬜ |
| 照片记车位 | ✅ | ⬜（`<input capture>` 可做，未做） |
| 计时提醒 | ✅ | ⬜（`setTimeout` + Notification 可做，未做） |
| 骑行行程记录 | ✅ 前台服务 | ❌ iOS 不允许网页后台定位 |
| **离车提醒（后台）** | ✅ 闹钟链穿透 Doze | ❌ 仅页面打开时前台提醒 |
| 常驻停车通知 | ✅ 原生实时计时 | ❌ 无对应通知 API |

图例：✅ 已实现　⬜ 技术可行但未实现　❌ 平台限制

更完整的说明（含技术原因、共用部分、如何选择）见 [../docs/platforms.md](../docs/platforms.md)。

## B：原生 iOS 重写清单

如果决定走这条路，需要在一台 Mac 上完成。已有的工程可以直接复用下面这些**与平台无关的部分**：

- `CoordUtil` 的 WGS-84 / GCJ-02 / BD-09 互转算法 → 直接译成 Swift（约 80 行，含 `gcj2wgs` 的迭代反解）；
- `GeoLabel.fit()` 的标签处理规则 → Swift（有 13 个测试用例可照搬）；
- `assets/map.html` 的瓦片引擎 → 用 `WKWebView` 原样加载，或改用 MapKit；
- `Trip.addPoint()` 的去抖/瞬移过滤规则。

需要重写的部分与对应的 iOS API：

| Android | iOS |
| --- | --- |
| `LocationManager` + `LocFilter` | `CLLocationManager` + 自定义滤波（`desiredAccuracy = kCLLocationAccuracyBest`） |
| `ACCESS_BACKGROUND_LOCATION` | `requestAlwaysAuthorization()` + `allowsBackgroundLocationUpdates` |
| `AlarmManager` 守护链 | `UNUserNotificationCenter` + `CLCircularRegion` 区域监听（更省电，系统级触发） |
| 前台服务（行程） | `CLLocationManager` 后台模式 + Live Activity |
| `NotificationChannel` | `UNNotificationCategory` + Action |
| `WebView` + `addJavascriptInterface` | `WKWebView` + `WKScriptMessageHandler` |
| `SharedPreferences` | `UserDefaults` / `Codable` + 文件 |
| 方向传感器 | `CMMotionManager` / `CLHeading`（真北） |

App 需要在 `Info.plist` 声明 `NSLocationWhenInUseUsageDescription`、`NSLocationAlwaysAndWhenInUseUsageDescription`、`UIBackgroundModes: location`。

一个值得注意的点：**iOS 的区域监听（`CLCircularRegion`）比 Android 的轮询闹钟更省电也更可靠**——系统在地理围栏穿越时才唤醒 App，不需要每两分钟唤醒一次 CPU。换句话说，原生 iOS 版的「离车提醒」可以做得比 Android 版更优雅。

## 文件说明

```
ios/
  index.html            单文件 PWA（地图引擎 + 全部逻辑，1332 行）
  manifest.webmanifest  PWA 清单（名称、图标、全屏模式）
  apple-touch-icon.png  180×180，iOS 主屏图标
  icon-192.png          192×192
  icon-512.png          512×512
```

`index.html` 里的地图引擎与 Android 版 `assets/map.html` 同源：高德 256px 栅格瓦片、连续缩放、按屏幕中心优先加载、父级瓦片兜底、高 DPR 超采样。定位用 `navigator.geolocation.watchPosition`，存入 `localStorage`，坐标系与 Android 版一致（地图用 GCJ-02，分享/导航用 WGS-84）。
