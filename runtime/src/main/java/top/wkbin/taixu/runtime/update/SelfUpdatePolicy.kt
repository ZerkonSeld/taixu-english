package top.wkbin.taixu.runtime.update

import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.util.Locale

enum class SelfUpdateChannel(val wire: String) {
    SHIZUKU("shizuku"),
    ROOT("root"),
    WIRELESS_ADB("wireless_adb"),
    SYSTEM_INSTALLER("system_installer");

    companion object {
        fun parse(wire: String?): SelfUpdateChannel =
            entries.firstOrNull { it.wire == wire } ?: SYSTEM_INSTALLER
    }
}

enum class SelfUpdateReconcileState(val wire: String) {
    NONE("none"),
    PENDING("pending"),
    INSTALLED("installed"),
    SUPERSEDED("superseded"),
    FAILED("failed"),
    UNKNOWN("unknown");

    companion object {
        fun parse(wire: String?): SelfUpdateReconcileState =
            entries.firstOrNull { it.wire == wire } ?: NONE
    }
}

class SelfUpdateException(
    val code: String,
    override val message: String,
) : IllegalStateException(message)

data class SelfUpdateApkIdentity(
    val packageName: String,
    val versionCode: Long,
    val versionName: String? = null,
    val signers: Set<String>,
    val abis: Set<String> = emptySet(),
)

data class SelfUpdatePendingRecord(
    val requestId: String,
    val state: SelfUpdateReconcileState,
    val channel: SelfUpdateChannel,
    val versionCode: Long,
    val sha256: String,
    val signers: Set<String>,
    val sizeBytes: Long,
    val verifiedLastUpdateTime: Long = 0L,
    val errorMessage: String? = null,
)

data class SelfUpdateOutcome(
    val submitted: Boolean,
    val installedImmediately: Boolean,
    val reconcileState: SelfUpdateReconcileState,
    val channel: SelfUpdateChannel,
    val sha256: String,
    val versionCode: Long,
    val message: String,
    val fallbackToSystemInstaller: Boolean = false,
)

/**
 * 自更新安全边界与事务核账规则（纯 Kotlin，可直接在 JVM 单测）。
 */
object SelfUpdatePolicy {
    const val MAX_APK_BYTES = 512L * 1024L * 1024L
    const val INSTALL_TIMEOUT_MS = 180_000L
    const val MAX_OUTPUT_BYTES = 16 * 1024
    const val REQUIRED_ABI = "arm64-v8a"

    private val SHA256_REGEX = Regex("^[0-9a-fA-F]{64}$")

    fun normalizeDigest(value: String): String {
        val trimmed = value.trim()
        if (!SHA256_REGEX.matches(trimmed)) {
            throw SelfUpdateException("invalidDigest", "Invalid SHA-256 checksum format")
        }
        return trimmed.lowercase(Locale.ROOT)
    }

    fun sameSigner(candidateSigners: Set<String>, installedSigners: Set<String>): Boolean =
        candidateSigners.isNotEmpty() && installedSigners.isNotEmpty() && candidateSigners == installedSigners

    fun validateCandidate(
        candidate: SelfUpdateApkIdentity,
        installed: SelfUpdateApkIdentity,
        expectedAbi: String? = REQUIRED_ABI,
        expectedSha256: String? = null,
        actualSha256: String? = null,
        allowSameVersion: Boolean = false,
    ) {
        if (candidate.packageName != installed.packageName) {
            throw SelfUpdateException(
                "packageMismatch",
                "Package name mismatch (${candidate.packageName} != ${installed.packageName})",
            )
        }
        if (!sameSigner(candidate.signers, installed.signers)) {
            throw SelfUpdateException("signatureMismatch", "Package signature does not match the current TaiXu app; installation refused")
        }
        val versionValid = if (allowSameVersion) {
            candidate.versionCode >= installed.versionCode
        } else {
            candidate.versionCode > installed.versionCode
        }
        if (!versionValid) {
            throw SelfUpdateException(
                "notNewer",
                "Package version (${candidate.versionCode}) is not higher than the current version (${installed.versionCode}); downgrade not allowed",
            )
        }
        if (expectedAbi != null && candidate.abis.isNotEmpty() && expectedAbi !in candidate.abis) {
            throw SelfUpdateException(
                "unsupportedAbi",
                "Package does not include $expectedAbi native libraries (includes: ${candidate.abis.joinToString()})",
            )
        }
        if (!expectedSha256.isNullOrBlank()) {
            val expected = normalizeDigest(expectedSha256)
            val actual = actualSha256?.let(::normalizeDigest)
            if (actual == null || actual != expected) {
                throw SelfUpdateException("hashMismatch", "Package SHA-256 verification failed; the file may be corrupted or tampered with")
            }
        }
    }

    fun copyAndHash(input: InputStream, output: OutputStream, expectedSize: Long): String {
        if (expectedSize !in 1L..MAX_APK_BYTES) {
            throw SelfUpdateException("sizeMismatch", "Package size exceeds the safe range ($expectedSize bytes)")
        }
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(64 * 1024)
        var total = 0L
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            if (read > 0) {
                total += read
                if (total > expectedSize) {
                    throw SelfUpdateException("sizeMismatch", "Package grew while being written, aborted")
                }
                output.write(buffer, 0, read)
                digest.update(buffer, 0, read)
            }
        }
        if (total != expectedSize) {
            throw SelfUpdateException("sizeMismatch", "Package incomplete (expected $expectedSize bytes, got $total bytes)")
        }
        return hex(digest.digest())
    }

    fun hashStream(input: InputStream): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            if (read > 0) digest.update(buffer, 0, read)
        }
        return hex(digest.digest())
    }

    fun interpretPmOutput(output: String, exitCode: Int? = null): Pair<Boolean, String?> {
        val text = output.trim()
        if (text == "Success" && (exitCode == null || exitCode == 0)) {
            return true to null
        }
        val msg = when {
            "INSTALL_FAILED_INSUFFICIENT_STORAGE" in text -> "Insufficient device storage"
            "INSTALL_FAILED_UPDATE_INCOMPATIBLE" in text -> "Incompatible signature, system refused to install over it"
            "INSTALL_FAILED_VERSION_DOWNGRADE" in text -> "Version is lower than the currently installed version"
            "INSTALL_FAILED_USER_RESTRICTED" in text || "INSTALL_FAILED_VERIFICATION_FAILURE" in text -> "Restricted by system install policy or rejected by the user"
            text.isNotBlank() -> text.take(200)
            else -> "Installer returned no success receipt (exit=$exitCode)"
        }
        return false to msg
    }

    fun canReuseInstalledReceipt(
        pending: SelfUpdatePendingRecord,
        installed: SelfUpdateApkIdentity,
        installedSize: Long?,
        lastUpdateTime: Long?,
    ): Boolean = pending.state == SelfUpdateReconcileState.INSTALLED &&
        pending.verifiedLastUpdateTime > 0L &&
        pending.verifiedLastUpdateTime == lastUpdateTime &&
        pending.sizeBytes > 0L &&
        installedSize == pending.sizeBytes &&
        installed.versionCode == pending.versionCode &&
        sameSigner(installed.signers, pending.signers)

    fun reconcileState(
        pending: SelfUpdatePendingRecord,
        installed: SelfUpdateApkIdentity,
        installedSize: Long?,
        installedHash: String?,
        inFlight: Boolean,
        lastUpdateTime: Long? = null,
    ): SelfUpdateReconcileState = when {
        pending.state == SelfUpdateReconcileState.NONE -> SelfUpdateReconcileState.NONE
        installedHash == null && canReuseInstalledReceipt(pending, installed, installedSize, lastUpdateTime) ->
            SelfUpdateReconcileState.INSTALLED
        pending.signers.isEmpty() -> SelfUpdateReconcileState.UNKNOWN
        installed.versionCode == pending.versionCode &&
            sameSigner(installed.signers, pending.signers) &&
            installedSize == pending.sizeBytes &&
            installedHash != null &&
            installedHash == pending.sha256 -> SelfUpdateReconcileState.INSTALLED
        installed.versionCode > pending.versionCode &&
            sameSigner(installed.signers, pending.signers) -> SelfUpdateReconcileState.SUPERSEDED
        pending.state == SelfUpdateReconcileState.FAILED -> SelfUpdateReconcileState.FAILED
        inFlight -> SelfUpdateReconcileState.PENDING
        else -> SelfUpdateReconcileState.UNKNOWN
    }

    private fun hex(bytes: ByteArray): String =
        bytes.joinToString("") { "%02x".format(it) }
}
