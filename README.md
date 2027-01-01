
# Furasco Recents

A lightweight Android recent-apps manager built for Samsung devices and other Android systems.

Furasco Recents provides an independent interface for viewing and closing recent tasks, using Shizuku to access Android system-level task management.

## Features

- Displays Android recent tasks.
- Shows application names and icons.
- Supports system apps as well as user-installed apps.
- Close individual recent tasks.
- Close all recent tasks at once.
- Uses Android's `ActivityTaskManager` to retrieve recent tasks.
- Removes tasks individually through the system task manager.
- Works independently of Samsung One UI Home.
- No Accessibility Service required.
- No root access required.
- No account or internet connection required.

## Requirements

- Android 8.0 or later.
- Shizuku installed and running.
- Shizuku authorization granted to Furasco Recents.

## How It Works

Furasco Recents uses Shizuku to execute privileged operations under the shell identity.

It communicates with Android's `ActivityTaskManager` to retrieve recent task information through `getRecentTasks()`.

Each task is identified by its task ID and associated activity. Individual tasks are closed using the system's `removeTask()` method.

This approach avoids relying on fragile text parsing of `dumpsys` output or removing entire activity stacks.

## Installation

1. Install Shizuku.
2. Start Shizuku using a supported activation method.
3. Install the Furasco Recents APK.
4. Open Furasco Recents.
5. Grant the requested Shizuku permission.

## Building

The project uses Gradle and Android Gradle Plugin.

To build the debug APK:

```bash
./gradlew assembleDebug
```

The generated APK is located at:

```text
app/build/outputs/apk/debug/app-debug.apk
```

The project can also be built using GitHub Actions.

## Project Structure

```text
Furasco-Recents/
├── app/
│   └── src/
│       └── main/
│           ├── java/com/furasco/recents/
│           │   ├── MainActivity.kt
│           │   └── CommandUserService.kt
│           ├── aidl/com/furasco/recents/
│           │   └── ICommandService.aidl
│           └── AndroidManifest.xml
├── .github/
│   └── workflows/
│       └── build.yml
├── build.gradle
├── settings.gradle
└── README.md
```

## Permissions and Privacy

- Shizuku is used for privileged task-management operations.
- No user account is required.
- No analytics or tracking services are intentionally included.
- No network connection is required for the app's core functionality.
- No Accessibility Service is used.

## Compatibility

Furasco Recents is designed to work with Android's recent-task management APIs.

It is not tied to Samsung One UI Home and can be used alongside alternative launchers.

Some manufacturer-specific task-management behavior may vary between Android versions and device firmware.

## License

See the repository's license information.

If no license file is present, all rights remain with the copyright holder.
