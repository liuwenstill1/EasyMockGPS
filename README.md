# 简定定位（EasyMockGPS）

一个极简、零 API Key 的原生 Android（Kotlin）模拟定位工具，专为需要快速切换测试地址、配合微信小程序/高德/腾讯坐标使用的场景设计。

## 主要功能

- **一键模拟 / 停止**：前台服务每秒推送一次位置，通知栏自带「停止」按钮。
- **自动坐标纠偏（GCJ-02 ↔ WGS-84）**：直接粘贴高德/腾讯/微信拾取的 GCJ-02 坐标，自动精准转成 Android 系统使用的 WGS-84 坐标。
- **智能识别经纬度顺序**：无论粘贴 `31.230416, 121.473701`（纬度在前）还是高德常用的 `121.473701,31.230416`（经度在前），都能自动识别。
- **内置地图选点**：基于 OpenStreetMap + Leaflet，无需申请任何地图 Key，点击/拖动即可选点。
- **常用地址收藏**：一键收藏、一键复用、一键删除。
- **微幅漂移开关**：可选 `±3m` 随机微幅波动。
- **快捷直达开发者选项**：右上角按钮一键跳转系统开发者选项。

## 使用步骤（微信小程序场景）

1. 在手机上进入 **设置 → 关于手机**，连续点击版本号 7 次开启 **开发者选项**。
2. 安装本应用后，点击右上角 **「开发者选项」**，在 **选择模拟位置信息应用** 中选中 **「简定定位」**。
3. （重要）到系统定位设置里 **关闭「WLAN 扫描」和「蓝牙扫描」**，避免被周围 Wi-Fi/蓝牙拉回真实位置。
4. 在 App 内粘贴目标坐标（高德/腾讯选 `GCJ-02`，地图选点会自动选 `WGS-84`），点击 **「开始模拟定位」**。
5. **彻底关闭微信后台并重新打开**，再进入目标小程序查看定位。

> 提示：本工具使用 Android 官方免 Root 模拟定位接口（`LocationManager.setTestProviderLocation`），仅适用于开发测试与普通非强风控场景；若目标小程序检测 `isFromMockProvider` 或交叉校验公网 IP/基站，免 Root 方案可能无法生效。

## 编译生成 APK

本机如果已安装 Android Studio，直接打开 `/Users/lw/Windows_Projects/mockgps` 点击 **Build → Build APK(s)** 即可。

### 方式一：命令行编译（需 JDK 17 + Android SDK + Gradle 8.10+）

```bash
cd /Users/lw/Windows_Projects/mockgps
gradle testDebugUnitTest assembleDebug
```

产物位于：`app/build/outputs/apk/debug/app-debug.apk`。

### 方式二：GitHub Actions 云端一键编译（本机免装 Android SDK）

项目已内置 `.github/workflows/build-apk.yml`，推送到 GitHub 仓库后，在 **Actions → Build Debug APK → Artifacts** 中直接下载 `EasyMockGPS-debug-apk`。

## 目录结构

```text
mockgps/
├── .github/workflows/build-apk.yml
├── app/
│   ├── build.gradle.kts
│   └── src/
│       ├── main/
│       │   ├── AndroidManifest.xml
│       │   ├── java/com/easymock/gps/
│       │   │   ├── CoordTransform.kt      # GCJ-02/WGS-84 互转 + 坐标智能解析
│       │   │   ├── FavoriteAdapter.kt     # 常用地址列表适配器
│       │   │   ├── FavoriteStore.kt       # 本地持久化存储
│       │   │   ├── MainActivity.kt        # 主界面
│       │   │   ├── MapPickerActivity.kt   # 零 Key 地图选点页
│       │   │   └── MockLocationService.kt # 前台模拟定位服务
│       │   └── res/
│       └── test/java/com/easymock/gps/
│           └── CoordTransformTest.kt      # 坐标转换与解析单测
├── build.gradle.kts
├── gradle.properties
└── settings.gradle.kts
```
