# HyperBypass

[English](README.en.md) | 简体中文

面向 **小米澎湃 OS 4（Android 17 / Surge MCA）Root 设备** 的自动硬件旁路供电与超级岛/背屏状态工具。

当设备外接供电并启动自定义目标应用（如高负载游戏）时，HyperBypass 通过小米 Surge MCA 充电投票接口切断电池充放回路，改为外接电源直供主板；同时利用 Android 16/17 原生 `Promoted Ongoing` 通知将当前电流、温度、输入电压与电量实时展示在主屏超级岛及背屏。

---

## 核心特性

- **真硬件旁路供电（Surge MCA Voter）**
  - 通过独立 voter 客户端 `hyper_bypass` 写入 `/sys/class/xm_power/charger/charge_interface/charge_enable`（有线 `quick` / `buck`，可选无线 `wl_quick` / `wl_buck`），将电池净电流控制在 `0 mA` 左右而不污染原厂温控/安全投票。
- **自定义包名自动触发**
  - 仅在**外接供电且亮屏**时通过单常驻 Root Shell 解析主屏 `topResumedActivity`（自动过滤背屏 `com.xiaomi.subscreencenter`），零无障碍服务占用。
  - 支持应用搜索勾选、最低电量保护（默认 `20%`）、切出防抖延迟与快速切换（自动 / 强制旁路 / 暂停）。
- **超级岛 + 背屏同步状态**
  - 声明 `POST_PROMOTED_NOTIFICATIONS` 并使用 `setRequestPromotedOngoing(true)`；激活时胶囊展示精简状态（如 `旁路 36°`），展开或背屏展示精简三行（`旁路 · 应用名` / `0 mA · 温度` / `USB 电压 · 电量%`），支持一键「恢复充电」。
  - 独立拆分待机通知 ID（`41001`）与超级岛通知 ID（`41002`），切出应用或断电后立即撤下超级岛无残留。
- **四重恢复充电兜底**
  - 拔线广播、服务退出、关机广播及开机自检均强制写回恢复正常充电投票。
- **控制中心快捷磁贴**
  - 提供 QS Tile 在「自动 / 强制旁路 / 暂停」间循环切换。

---

## 前置依赖与使用方式

1. **系统环境**：搭载小米 Surge MCA 电源框架且支持 `/sys/class/xm_power/charger/charge_interface/charge_enable` 的小米设备（已于 Xiaomi 18 Pro / HyperOS 4 / Android 17 实机验证），需要 Root（如 SukiSU / KernelSU / Magisk）。
2. **首次配置**：
   - 安装 APK 后打开应用，在 Root 管理器中允许 `HyperBypass` 的超级用户权限；
   - 授予「系统通知权限」，并在系统设置确认允许「实时更新 / 超级岛」与后台省电无限制；
   - 在列表中搜索并勾选需要开启旁路供电的应用包名。

---

## 本地构建与 CI Release

### 本地调试构建
```bash
./gradlew testDebugUnitTest assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

### GitHub Actions Release 签名打包
推入 `v*` 标签（需与 `app/build.gradle.kts` 中的 `versionName` 一致）或在 Actions 中手动触发 `Release` 工作流，CI 会校验签名证书指纹并发布 `HyperBypass-v<version>.apk` 与 `.sha256` 校验文件。

仓库需配置以下 4 个 Secrets：
- `RELEASE_JKS_BASE64`
- `RELEASE_STORE_PASSWORD`
- `RELEASE_KEY_ALIAS`
- `RELEASE_KEY_PASSWORD`

---

## 自动化 / Automation

HyperBypass 通过导出广播接收器 `dev.finall.hyperbypass.receiver.AutomationReceiver`
提供外部自动化接口（仅支持模式、会话、同步与查询，不提供任何 shell 能力）。

```bash
adb shell am broadcast -p dev.finall.hyperbypass -a dev.finall.hyperbypass.action.SET_MODE --es mode force
adb shell am broadcast -p dev.finall.hyperbypass -a dev.finall.hyperbypass.action.SET_MODE --es mode auto
adb shell am broadcast -p dev.finall.hyperbypass -a dev.finall.hyperbypass.action.SET_SESSION --ez enabled true
adb shell am broadcast -p dev.finall.hyperbypass -a dev.finall.hyperbypass.action.SET_SESSION --ez enabled false
adb shell am broadcast -p dev.finall.hyperbypass -a dev.finall.hyperbypass.action.QUERY
```

- `SET_MODE`：`mode` 取 `auto` / `force`（或 `force_on`）/ `paused`（大小写不敏感），可选附带 `session` 布尔值同步设置会话旁路。
- `SET_SESSION`：`enabled` 布尔值（或字符串 `state`: `on`/`off`/`true`/`false`/`1`/`0`），用于设置一次会话旁路。
- `SYNC`：仅唤醒监听服务重新同步状态。
- `QUERY`：立即广播当前缓存状态。

状态变化及 `QUERY` 响应会广播 `dev.finall.hyperbypass.action.STATE`，包含以下 extras：
`override_mode`、`session_override`、`bypass_active`、`bypass_unhealthy`、
`external_power`、`battery_percent`、`battery_current_ma`、`battery_temp_c`、
`usb_voltage_mv`、`reason`。

在 **Tasker** 中可使用 *Intent Received* 事件监听 `dev.finall.hyperbypass.action.STATE`，
并用 *Send Intent* 动作控制：Action=`dev.finall.hyperbypass.action.SET_MODE`，
Extra `mode:force`，Target=Broadcast Receiver，Package `dev.finall.hyperbypass`，
Class `dev.finall.hyperbypass.receiver.AutomationReceiver`。MacroDroid 可通过
「发送意图 / Intent Received」触发器与动作实现同样流程。

---

## 本地化 / Localization

界面文案通过 Android 字符串资源本地化：默认资源为中文，`values-en` 提供英文；应用会自动跟随系统语言。
英文说明文档见 [README.en.md](README.en.md)。

UI text is localized through Android string resources: Chinese is the default
resource set and English is provided in `values-en`. The app follows the system
language automatically.

## License

[MITNC-1.0](LICENSE)

> 提示：自动化广播需要应用进程可被唤醒。请确保 HyperBypass 已在系统设置中允许自启动/后台无限制；正常情况下前台监听服务运行时会直接接收。
