<div align="center">

# 泊位 · ParkWhere

**停好车点一下。回来时它告诉你车在哪、朝哪个方向、还有多远。**

[![License: MIT](https://img.shields.io/badge/License-MIT-3DDC97.svg)](LICENSE)
[![Platform](https://img.shields.io/badge/Android-5.0%2B-1F3864.svg)]()
[![Version](https://img.shields.io/badge/version-2.4-success.svg)](CHANGELOG.md)
[![APK](https://img.shields.io/badge/APK-164%20KB-orange.svg)]()
[![No SDK](https://img.shields.io/badge/third--party%20SDK-0-blue.svg)]()

一个 164 KB 的安卓停车位置记录应用。零第三方 SDK、无账号、无广告、无埋点。

</div>

![主界面](docs/screenshots/main.png)

---

> 📄 [关于这个项目（详细说明、技术取舍、能力边界）](ABOUT.md)　·　📱 [Android 与 iOS 版差异](docs/platforms.md)

## 它解决什么问题

地下车库没有卫星信号，墙面和立柱长得一模一样；大型综合体的「B2 层 A 区 137 号」在步行几百米后基本想不起来。市面上的找车应用通常只给一个坐标或一张截图，不给方向，实际用起来还是要边走边试。

所以这个应用的目标不是「存一个坐标」，而是**在没有任何参照物的环境里，把人准确指引回车旁**。这个定义决定了三件事：必须有能实时指示方向的罗盘，必须有能看清建筑轮廓与出入口的地图，必须有不用打开应用就能看到的提醒。

## 特性

| | 功能 | 说明 |
| --- | --- | --- |
| 核心 | 一键记录 | 采样后按精度加权平均，实测误差 5–15 m |
| 核心 | 深色地图 | 自绘瓦片引擎：分数级连续缩放、高 DPI 超采样、父级兜底 |
| 核心 | 距离与方位 | 大号数字 + 「车在你的西南偏西方向」 |
| 核心 | 罗盘引导 | 融合旋转矢量传感器，±15° 对准高亮并轻震 *(2.4)* |
| 核心 | 外部导航 | 高德 / 百度 / 腾讯 / Google，按各自坐标系传参 |
| 核心 | 离车提醒 | 走开 300 m 触发，可调 100 m–1.5 km |
| 核心 | 回程提示 | 回到车旁提示，通知栏与主按钮均可「我找到了」 |
| 加分 | POI 标签 | 自动识别怡园 / 食堂 / 体育馆，可手动改 |
| 加分 | 车位照片 | 系统相机 + 私有目录 |
| 加分 | 计时提醒 | 30 分钟至 3 小时 |
| 加分 | 骑行行程 | 前台服务记录轨迹，全屏回放与全览 |
| 加分 | 备份恢复 | 导出/导入，按标识合并 |
| 加分 | 深浅模式 | 跟随系统 / 深色 / 浅色，深色地图滤镜 *(2.4)* |
| 加分 | 常驻通知 | 原生实时计时，兼容 Android 16 Live Updates，默认关 *(2.4)* |
| 加分 | 卡片折叠 | 整张信息卡可收成一行，缩放地图时自动动画收起 *(2.1 / 2.4)* |

## 截图

| 主界面 | 收起态 | 行程轨迹 |
| --- | --- | --- |
| ![主界面](docs/screenshots/main.png) | ![收起态](docs/screenshots/collapsed.png) | ![轨迹](docs/screenshots/trip.png) |

> 以上均为应用真实渲染输出，非设计稿。

## 下载安装

**Android** — 从 [Releases](../../releases) 下载 `ParkWhere-x.y.apk`（Android 5.0 及以上）。

首次打开按提示授权：

- **位置信息** —— 必须；
- **始终允许位置信息** —— 只有「后台也能提醒」需要它，不给也能用，界面会明确显示守护已降级；
- **通知** —— 离车提醒和计时提醒需要。

覆盖安装不会丢数据（数据存在应用私有目录的 SharedPreferences 里）。

**iOS** — APK 装不了，`ios/` 是一个 PWA：部署到任意 HTTPS 静态托管（`index.html` 需在根目录），用 Safari 打开后「分享 → 添加到主屏幕」。

`ios/` 是**功能子集，不是同款**。记录、地图、距离方位、罗盘、深浅模式、折叠、导航跳转都有；但**没有后台离车提醒、没有骑行行程与轨迹、没有车位照片与计时提醒**。其中前两项受 iOS 限制（网页切到后台即被挂起），后两项是尚未实现。

逐项对比见 [Android 与 iOS 版差异](docs/platforms.md)。

<img src="docs/screenshots/ios-web.png" width="250" alt="iOS Web 版">

## 使用说明

**记录车位**　停好车打开应用，点绿色主按钮「停车在此 · 记住车位」。标签会自动生成，不需要输入任何东西；之后随时可以改。

**找回车**　主界面的大数字是人与车的直线距离，下面一行是「车在你的西南偏西方向 · 定位精度 ±5 m」。点「找车导航」把车位交给手机里的地图应用。

**罗盘引导**　点地图右下角的罗盘按钮放大指针，箭头始终指向车；指向偏差在 ±15° 以内时箭头高亮并轻震一下，不用再对照文字判断方向。

**信息卡**　点卡片可以改标签、复制坐标、分享给朋友、删除这个车位。点标题行右侧的 `▾` 把整张卡片收成一行，地图可视面积随之变大。

**手动标记**　地库里 GPS 漂移时，长按地图上任意位置 → 确认落点，车位就记在那里。

**更新位置**　初次定位有偏差、或者车实际停得比定位点更靠里时，点卡片上的「更新位置」，把车位改到你当前站立的位置，不用重新记录一遍。

**记录页**　底部「记录」分两段：

- **停车记录** —— 列出历史车位与当时距离，可设为当前车位、导航过去或删除
- **骑行行程** —— 点开任意一条看轨迹回放（起终点标记、自动框选全程），长按删除

**计时提醒**　在卡片菜单里设置 30 分钟至 3 小时的一次性提醒，适合临时停车或限时车位。

**深浅模式**　设置里可切换「跟随系统 / 深色 / 浅色」；浅色模式下地图会自动做深色滤镜，暗光环境不刺眼。

**常驻通知**　设置里可开启一个常驻通知，显示已停车时长（原生实时计时，默认关闭）。

## 从源码构建

不依赖 Gradle，构建过程也不需要联网。只需要三样东西：

| 依赖 | 版本 | 说明 |
| --- | --- | --- |
| JDK | 17+ | 需要 `javac`、`keytool` |
| Android build-tools | 34.0.0 | `aapt2`、`d8`、`zipalign`、`apksigner` |
| Android platform | android-34 | 提供 `android.jar` |

把它们放在 `./jdk`、`./sdk`，或设置 `ANDROID_HOME`：

```bash
# macOS / Linux
./build.sh

# Windows
powershell -NoProfile -ExecutionPolicy Bypass -File .\build.ps1
```

产物在 `out/`。首次构建若仓库里没有 `release.keystore`，脚本会用 `keytool` 生成一个本地签名密钥（口令 `parkwhere`）——**这个密钥不随仓库分发**，所以自行构建出的 APK 签名与官方 Release 不同，无法覆盖安装官方版本。

构建链路：`aapt2 compile → aapt2 link → javac → d8 → pack_apk.py → zipalign → apksigner`。

## 技术要点

![系统分层架构](docs/screenshots/architecture.png)

**三套坐标系，一处都不许错。** Android 定位给 WGS-84，国内地图用 GCJ-02（百度再叠 BD-09）。存储一律存 WGS-84 原值；底图用 GCJ-02 绘制；跳转外部导航时按目标应用分别转换——直接把 GPS 原始坐标交给高德，落点会偏 100–500 m。

**瓦片引擎是手写的。** 缩放级别是小数，只有跨越整数级才换瓦片；高密度屏用「降一级取瓦片」做超采样，仅在像素密度 > 1.5 时启用；无数据时用父级瓦片兜底，所以不会出现白块。瓦片级别也硬锁在图源发布范围内——高德只到 z18，请求 z19 会拿到一张 179 字节的纯色占位图 *(这是 1.3 版踩过的坑)*。

**两种后台策略，按需求选。** 离车守护用 `AlarmManager` 链式广播（`setAndAllowWhileIdle`），不声明 FGS 类型、能穿透 Doze、进程被杀后仍可重武装；行程记录必须用前台服务，因为用户一旦开始骑行就会离开应用。

**零第三方依赖。** Java 侧只用 Android Framework API，Web 版是手写原生 JavaScript，没有一条 `implementation` 或 CDN 引用。

## 项目结构

```
app/
  src/com/lcs/parkwhere/     25 个 Java 文件，约 6000 行
  res/                       布局、颜色、主题、矢量图标
  assets/map.html            自绘瓦片地图引擎（约 900 行）
  AndroidManifest.xml
ios/                         PWA 单文件版
tools/                       构建、检查、渲染与探测脚本
docs/screenshots/            README 用图
build.ps1 / build.sh         一键构建（Windows / macOS·Linux）
```

主要类：

| 文件 | 职责 |
| --- | --- |
| `MainActivity` | 地图、信息卡、罗盘、快捷操作 |
| `TripsActivity` / `TripMapActivity` | 记录页 / 轨迹页 |
| `TripService` | 行程记录前台服务（含断点续记） |
| `ParkCheckReceiver` / `RemindReceiver` | 离车守护 / 计时提醒 |
| `Loc` / `LocFilter` | 三路定位合流 / 精度加权平滑 |
| `CoordUtil` | WGS-84 / GCJ-02 / BD-09 互转（含迭代反解） |
| `GeoLabel` | POI 标签四级回退 |
| `ThemeUtil` | 深浅模式解析 *(2.4)* |
| `CrashLog` | 崩溃记录，下次启动可复制栈 |

## 开发与验证

| 工具 | 作用 |
| --- | --- |
| `tools/check_layouts.py` | 扫描全部布局与样式，检查 `layout_width` 等运行时才报错的属性 |
| `tools/FitTest.java` | 标签规则用例，可在 JVM 直接跑 |
| `tools/bench.js` | 无头浏览器 + CDP，量测帧时并截图 |
| `tools/shoot_ios.js` | 注入模拟定位，跑通 Web 版完整流程 |
| `tools/make_trip_diag.py` | 向地图引擎注入轨迹，验证轨迹渲染 |
| `tools/probe_tiles.py` | 探测瓦片服务实际发布到哪一级 |

CI 会在每次推送时构建一次 APK（见 [`.github/workflows/android.yml`](.github/workflows/android.yml)）。

## 已知限制

- 罗盘依赖系统方向传感器，个别机型轴向不一致，目前只能人工校准
- 行程进度存档在主线程序列化（4000 点约 120 KB），存在周期性轻微卡顿
- 慢速移动时轨迹偏稀，约 2 秒一个点
- Web 版在 iOS 上无法后台提醒（系统限制）
- 底图依赖网络；完全离线时地图为深色网格，但距离、方位、坐标与导航照常
- 后台提醒依赖「始终允许位置」权限，否则降级为仅前台生效
- 仅简体中文、仅手机竖屏

## 许可

代码、界面与文档以 [MIT License](LICENSE) 发布。

地图数据不在此列，版权归各自权利人，详见 [NOTICE](NOTICE)。其中有一件事需要特别指出：

> **本项目的地图瓦片通过 `webrd0{1-4}.is.autonavi.com/appmaptile` 直接请求，这不是高德开放平台的授权接口**，本项目没有从高德取得任何授权。该实现仅用于学习、教学演示与个人使用，不做批量抓取、不缓存分发、不转售。**若要商用、上架应用商店或部署成对外服务，须自行申请高德（或百度、腾讯）的正式 key 与商用许可，或改用自建/其他合规底图。** 详见 [NOTICE](NOTICE) 中的「关于高德瓦片接口」。

## 致谢

- 项目在 **DeepSeek 编程智能体**辅助下开发完成，人负责定义判据、验收与决策，AI 负责实现与初定位
- 地图瓦片由高德与 OpenStreetMap 提供
- 图标为自绘矢量资源，无第三方素材
- 完整贡献者名单见 [CONTRIBUTORS.md](CONTRIBUTORS.md)，其中包括 [@EtoileZzz](https://github.com/EtoileZzz)
