# SwipTaskTool (清屏助手)

[English Documentation](README_en.md) | 中文文档

SwipTaskTool 是一个高级的 Android 应用兼 Xposed 模块，旨在当用户划掉最近任务（Recent Tasks）或通过桌面小部件触发时，自动化执行自定义的操作序列（如延时、Toast 通知、Snackbar 通知以及强制停止应用）。

## 应用截图 (Screenshots)

<p align="center">
  <img src="screenshots/Screenshot_20261116_164526.png" width="45%" alt="主界面" />
  &nbsp;&nbsp;&nbsp;&nbsp;
  <img src="screenshots/Screenshot_20261116_165114.png" width="45%" alt="设置界面" />
</p>

## 功能特点

- **Xposed / LSPosed 集成**：在支持的 HyperOS 系统中识别手动划除任务；普通任务销毁不会触发清理。不支持的系统不会自动清理。
- **自定义事件序列**：自由配置多步骤清理动作：
  - **延时 (Delay)**：等待指定的毫秒数。
  - **Toast 通知**：弹出自定义 Toast 提示（支持 `$name` 应用名称和 `$package` 包名变量）。
  - **Snackbar 通知**：弹出 Snackbar 提示。
  - **强制停止 (ForceStop)**：优雅且彻底地终止目标应用进程。
- **应用管理与排除名单**：
  - 查看当前未被强行停止的应用列表。
  - 将特定应用加入排除名单，避免触发自动化清理。
  - 支持系统应用显示/隐藏过滤。
- **一键清理与桌面小部件**：
  - 支持通过桌面 AppWidget 一键触发清理序列。
  - 设置中可选择系统最近任务的“一键清理”是否执行事件序列，默认关闭；不影响本应用和小部件的一键清理。
- **多语言支持**：全面支持中文和英文。

## 技术栈与架构

- **UI**：Jetpack Compose & Material 3（支持 Edge-to-Edge 沉浸式布局、悬浮胶囊导航栏）。
- **架构**：MVVM 配合 Kotlin Coroutines 与 StateFlow。
- **Xposed API**：`de.robv.android.xposed` 实现系统级任务监听与 MIUI/HyperOS 内容捕获适配。
- **IPC 通信**：通过 Android `ContentProvider` 实现 Xposed 模块（运行在 `system_server` 中）与主 App UI 进程间的数据交互。

## 项目结构

- `app/src/main/java/com/tjhost/app/swiptasktool/xposed/`：Xposed 模块入口（`XposedInit`）与系统 Hook 逻辑。
- `app/src/main/java/com/tjhost/app/swiptasktool/engine/`：动作序列执行引擎（`EventExecutor`）。
- `app/src/main/java/com/tjhost/app/swiptasktool/data/`：仓库、模型与 ContentProvider 配置。
- `app/src/main/java/com/tjhost/app/swiptasktool/ui/`：Jetpack Compose 界面（`MainScreen`、`SettingsScreen`）与 ViewModel。
- `app/src/main/java/com/tjhost/app/swiptasktool/widget/`：桌面小部件提供者（`CleanWidgetProvider`）。

## 开源协议

本项目采用 MIT 开源协议。
