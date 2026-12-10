# SwipTaskTool (清屏助手)

English Documentation | [中文文档](README.md)

SwipTaskTool is an advanced Android app and Xposed module designed to automate custom action sequences (such as delays, toasts, snackbars with dynamic variables like `$name` and `$package`, and force-stopping applications) whenever recent tasks are swiped away or triggered via a home screen widget.

## App Screenshots

<p align="center">
  <img src="screenshots/Screenshot_20261116_164526.png" width="45%" alt="Main Screen" />
  &nbsp;&nbsp;&nbsp;&nbsp;
  <img src="screenshots/Screenshot_20261116_165114.png" width="45%" alt="Settings Screen" />
</p>

## Features

- **Xposed / LSPosed Integration**: Detects manual task swipes on supported HyperOS systems without treating ordinary task destruction as a swipe. Automatic cleanup is disabled on unsupported systems.
- **Custom Event Sequences**: Configure custom sequences of actions:
  - **Delay**: Wait for a specified number of milliseconds.
  - **Toast Notification**: Display a custom toast message (supports `$name` and `$package` variables).
  - **Snackbar Notification**: Display a snackbar message.
  - **Force Stop (ForceStop)**: Terminate the application process cleanly.
- **App Management & Exclusion**:
  - View running/non-stopped background applications.
  - Exclude specific apps from triggering automated cleanup.
  - Toggle visibility of system apps.
- **One-Key Clean & Home Widget**:
  - Trigger cleanup manually with a home screen widget or one-key clean action.
  - An optional setting runs the event sequence for tasks removed by the system's clear-all action. It is off by default and does not affect the app or widget cleanup actions.
- **Multi-language Support**: Fully localized in Chinese and English.

## Architecture & Tech Stack

- **UI**: Jetpack Compose & Material 3 (Edge-to-Edge support, floating capsule navigation bar).
- **Architecture**: MVVM with Kotlin Coroutines & StateFlow.
- **Xposed API**: `de.robv.android.xposed` for system-level task removal detection and hook safety (MIUI/HyperOS content catcher compatibility).
- **IPC**: Android `ContentProvider` for secure inter-process communication between the Xposed module (running in `system_server`) and the main app UI.

## Project Structure

- `app/src/main/java/com/tjhost/app/swiptasktool/xposed/`: Xposed module entry point (`XposedInit`) and system hooks.
- `app/src/main/java/com/tjhost/app/swiptasktool/engine/`: Event sequence execution engine (`EventExecutor`).
- `app/src/main/java/com/tjhost/app/swiptasktool/data/`: Repositories and ContentProvider configuration.
- `app/src/main/java/com/tjhost/app/swiptasktool/ui/`: Jetpack Compose screens (`MainScreen`, `SettingsScreen`) and ViewModels.
- `app/src/main/java/com/tjhost/app/swiptasktool/widget/`: Home screen AppWidget provider (`CleanWidgetProvider`).

## License

This project is licensed under the MIT License.
