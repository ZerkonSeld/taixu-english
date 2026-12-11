package top.wkbin.taixu.core.datastore

const val REMOTE_CONFIGURATION_UNAVAILABLE = "!remote-configuration-unavailable!"

internal data class RemoteArchiveLoad<T>(val snapshot: T?, val error: String?)

/** Unreadable is different from empty: callers must keep execution disabled. */
internal fun <T> loadRemoteArchive(read: () -> String, decode: (String) -> T): RemoteArchiveLoad<T> =
    try { RemoteArchiveLoad(decode(read()), null) }
    catch (_: Exception) { RemoteArchiveLoad(null, "Connection profile cannot be read or decrypted; execution disabled. Explicitly choose the local system and re-add the connection; the original archive is kept.") }
