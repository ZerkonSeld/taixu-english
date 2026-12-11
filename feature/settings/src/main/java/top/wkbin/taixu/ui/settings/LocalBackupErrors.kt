package top.wkbin.taixu.ui.settings

import top.wkbin.taixu.feature.settings.R
import java.io.IOException
import java.util.zip.ZipException

/** Only fixed local categories reach the UI; exception text can contain private paths or archive content. */
internal fun backupErrorMessage(failure: Exception): Int = when (failure.message) {
    "Stop running Agent tasks before backing up or restoring" -> R.string.local_backup_error_busy
    "Backup version is incompatible with this TaiXu", "Backup data categories incomplete or incompatible", "Backup fields incompatible with the current version" ->
        R.string.local_backup_error_version
    "Data changed during backup, please retry", "Data has changed, please preview again", "Data changed; select the backup again and preview",
    "Preferences have changed, please preview again", "Restore preview has expired, please select the file again" -> R.string.local_backup_error_changed
    "Backup manifest is missing", "Invalid backup manifest format", "Backup file manifest mismatch", "Backup file verification failed", "Restore staging file verification failed" ->
        R.string.local_backup_error_archive
    else -> when (failure) {
        is ZipException -> R.string.local_backup_error_archive
        is SecurityException -> R.string.local_backup_error_access
        is IOException -> R.string.local_backup_error_io
        else -> R.string.local_backup_error
    }
}
