# TC — Tap BPM 测速器

点击屏幕测量 BPM 的 Android 应用。Kotlin + Jetpack Compose + Material 3。

> 本项目由 **Xiaomi MiMo** 协助设计与开发。

## 项目结构

```
tap_counter/
├── settings.gradle.kts
├── build.gradle.kts
├── gradle.properties
├── local.properties                 # sdk.dir（本机为 C:\Android\sdk）
├── gradlew / gradlew.bat
├── gradle/wrapper/
├── README.md
└── app/
    ├── build.gradle.kts             # ABI flavors: x86_64 / armv8a
    ├── proguard-rules.pro
    └── src/
        ├── main/
        │   ├── AndroidManifest.xml  # 锁定 portrait
        │   ├── java/com/tapcounter/tc/
        │   │   ├── MainActivity.kt          # 单 Activity 入口
        │   │   ├── TapViewModel.kt          # UiState / 超时轮询 / 主题与触感
        │   │   ├── domain/
        │   │   │   ├── BpmConstants.kt      # 全部窗口与阈值常量
        │   │   │   └── BpmCalculator.kt     # 纯 Kotlin 领域计算
        │   │   ├── data/
        │   │   │   └── SettingsRepository.kt # DataStore 主题/触感 + JSON 导出
        │   │   └── ui/
        │   │       ├── TapBpmScreen.kt      # Compose 界面
        │   │       └── theme/Theme.kt       # 日间/夜间 Material 3
        │   └── res/
        │       ├── values/strings.xml       # 英文
        │       ├── values-zh/strings.xml    # 中文
        │       ├── values/themes.xml
        │       ├── values-night/themes.xml
        │       └── drawable/ mipmap-…/
        └── test/java/com/tapcounter/tc/
            └── BpmCalculatorTest.kt         # JUnit 单元测试
```

## 环境要求

- JDK 17（本机：`C:\Android\jdk\jdk-17.0.20.1+1`）
- Android SDK Platform 35 + Build-Tools 35（本机：`C:\Android\sdk`）
- Gradle 8.11.1（本机：`C:\Android\gradle\gradle-8.11.1`，或使用 `gradlew`）

`local.properties` 中已配置 `sdk.dir`。

## 如何运行

```powershell
$env:JAVA_HOME = 'C:\Android\jdk\jdk-17.0.20.1+1'
$env:ANDROID_HOME = 'C:\Android\sdk'
$env:Path = "$env:JAVA_HOME\bin;C:\Android\gradle\gradle-8.11.1\bin;C:\Android\sdk\platform-tools;$env:Path"

# Debug APK（分 ABI）
gradle :app:assembleX86_64Debug :app:assembleArmv8aDebug

# Release APK（分 ABI，R8 + 资源收缩，debug 签名便于安装）
gradle :app:assembleX86_64Release :app:assembleArmv8aRelease

# 安装到 MuMu（x86_64）
adb -s emulator-5554 install -r app\build\outputs\apk\x86_64\debug\app-x86_64-debug.apk
adb -s emulator-5554 shell am start -n com.tapcounter.tc/.MainActivity
```

产物路径：

| 产物 | 路径 |
|------|------|
| x86_64 Debug | `app/build/outputs/apk/x86_64/debug/app-x86_64-debug.apk` |
| armv8a Debug | `app/build/outputs/apk/armv8a/debug/app-armv8a-debug.apk` |
| x86_64 Release | `app/build/outputs/apk/x86_64/release/app-x86_64-release.apk` |
| armv8a Release | `app/build/outputs/apk/armv8a/release/app-armv8a-release.apk` |

> 说明：`services.gradle.org` 在本机可能超时；若 `gradlew` 无法下载发行版，请直接使用已安装的 `gradle` 命令（版本 8.11.1，与 wrapper 一致）。

## 如何跑测试

```powershell
gradle :app:testX86_64DebugUnitTest
# 或
gradle :app:testDebugUnitTest
```

测试报告：`app/build/reports/tests/testX86_64DebugUnitTest/index.html`  
当前 `BpmCalculatorTest`：**13 tests, 0 failures**。

覆盖点：

- 1s 间隔 ≈ 60 BPM；0.5s 间隔 ≈ 120 BPM  
- 少于 2/3 次点击 BPM 为 null  
- <200ms 忽略；>3000ms 重新计数（非新序列）；>5000ms 新序列  
- 超时 ended + 下一点新序列  
- CV / 标准差 / 稳定等级边界  
- 常量与中位数

## 核心规则摘要

| 规则 | 行为 |
|------|------|
| 间隔 &lt; 200ms | 忽略，提示过快 |
| 200–3000ms | 有效 tap |
| 3000–5000ms | 清空当前序列 tap 历史，保留 EMA，本点为新序列第 1 次 |
| &gt; 5000ms | 新序列：清 tap + 清 EMA |
| 距上次点击 &gt; 5s 无操作 | UI「已结束」，保留最后结果 |
| 即时 BPM | 最近 4 tap 间隔中位数 → EMA(α=0.3)，&lt;3 tap 显示 `--` |
| Last16/32 | 窗口平均间隔换算，显示 `基于 n/16 taps` |
| 均匀度 | CV=std/mean（总体），等级 ≤3% / ≤8% / ≤15% / 其余；score=clamp(100-CV*100,0,100) |

常量集中在 `BpmConstants.kt`。

## 功能开关

- 主题：跟随系统 → 浅色 → 深色 循环（DataStore 持久化）  
- 触感反馈：默认开（`performHapticFeedback`，无 VIBRATE 权限）  
- 保存：当前度量导出 JSON 至 `filesDir/exports/`  
- 重置：清空全部状态  

无网络权限；数据默认仅内存（主题/触感除外）。

## 废弃文件策略

迭代过程中若需移除旧实现，旧文件一律**改名保留**（如 `Xxx.deprecated-v1.kt`），并在文件头部注明废弃原因；不直接删除。
