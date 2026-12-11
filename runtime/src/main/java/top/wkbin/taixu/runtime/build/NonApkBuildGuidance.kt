package top.wkbin.taixu.runtime.build

import top.wkbin.taixu.runtime.ProjectType

internal fun nonApkBuildGuidance(type: ProjectType): String = when (type) {
    ProjectType.TAIXU_PLUGIN -> "Tap 'One-tap import & debug' on the project card to package it and open the install prompt; for a release build run python3 tools/package_plugin.py in the terminal. See README.md."
    else -> "For generic projects, run a custom command or custom build script in the TaiXu terminal"
}
