package top.wkbin.taixu.runtime

enum class ProjectType {
    ANDROID, FLUTTER, REVERSE, GENERAL, TAIXU_PLUGIN;

    val displayName: String
        get() = when (this) {
            ANDROID -> "Android"
            FLUTTER -> "Flutter"
            REVERSE -> "APK Reverse Engineering"
            GENERAL -> "General"
            TAIXU_PLUGIN -> "TaiXu Local Plugin"
        }
}
