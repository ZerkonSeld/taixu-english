package top.wkbin.taixu.core.tools

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import top.wkbin.taixu.core.common.logging.AppLogger
import top.wkbin.taixu.core.common.result.AppError
import top.wkbin.taixu.core.common.result.AppResult
import top.wkbin.taixu.core.common.result.ErrorCode
import top.wkbin.taixu.core.model.ToolManifest
import top.wkbin.taixu.core.model.ToolRegistryDocument
import top.wkbin.taixu.plugin.packages.WebPluginPackagePolicy
import top.wkbin.taixu.plugin.packages.SemanticVersion
import java.io.ByteArrayOutputStream
import java.io.File


import java.io.InputStream
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import top.wkbin.taixu.plugin.packages.PluginPackageProtocol

data class SignedRegistryRequest(
    val manifestUrl: String,
    val signatureUrl: String,
    /** Base64 encoded Ed25519 SubjectPublicKeyInfo. */
    val publicKeyBase64: String,
)

data class LocalPluginImportProgress(
    val bytesRead: Long,
    val totalBytes: Long?,
    val currentEntry: String?,
) {
    val fraction: Float?
        get() = totalBytes?.takeIf { it > 0L }
            ?.let { (bytesRead.toDouble() / it.toDouble()).coerceIn(0.0, 1.0).toFloat() }
}

/** Metadata read from a local package before any files are committed. */
data class LocalPluginPreview(
    val manifest: ToolManifest,
    val archiveSizeBytes: Long?,
    val alreadyImported: Boolean,
)

class ToolRegistry(
    private val context: Context,
    private val httpClient: OkHttpClient,
    private val logger: AppLogger,
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val persistedFile: File
        get() = File(context.filesDir, "registry/tools.json")

    fun load(): List<ToolManifest> = loadAll().filterNot(WebPluginPackagePolicy::isWeb)

    fun webPackages(): List<ToolManifest> = loadLocalManifests().filter(WebPluginPackagePolicy::isWeb)

    private fun loadAll(): List<ToolManifest> {
        val persisted = persistedFile.takeIf { it.isFile }?.let { file ->
            runCatching { parseAndValidate(file.readText()) }.getOrNull()
        }
        val base = (persisted ?: parseAndValidate(
            context.assets.open(REGISTRY_ASSET).bufferedReader().use { it.readText() },
        )).filterNot { it.id in REMOVED_TOOL_IDS }
        val locals = loadLocalManifests().filterNot { it.id in REMOVED_TOOL_IDS }
        return (base.filter { remote -> locals.none { it.id == remote.id } } + locals)
    }

    suspend fun updateSigned(request: SignedRegistryRequest): AppResult<Int> = withContext(Dispatchers.IO) {
        try {
            require(request.manifestUrl.startsWith("https://", ignoreCase = true)) { "Tool manifest must use HTTPS" }
            require(request.signatureUrl.startsWith("https://", ignoreCase = true)) { "Signature URL must use HTTPS" }

            val publicKeyBase64 = effectivePublicKey(request)
            // 信任锚说明：官方内置清单（assets/registry/tools.json）在构建期随 APK 分发、运行时只读，
            // 不依赖本下载流程。远程更新使用用户自填公钥时，只能检测传输损坏与内容一致性，
            // 无法防篡改——能控制清单地址的人同样能提供公钥。真正防篡改需要启用下方内置固定公钥。
            val trustMode =
                if (PINNED_REGISTRY_KEY_BASE64.isNotBlank()) "pinned" else "user-supplied"
            logger.w(
                "Tool registry update: verifying with $trustMode public key — " +
                    "integrity-only trust, NOT end-to-end tamper protection.",
            )

            val manifestBytes = download(request.manifestUrl)
            val signatureBytes = decodeSignature(download(request.signatureUrl))
            verifySignature(manifestBytes, signatureBytes, publicKeyBase64)
            val manifests = parseAndValidate(manifestBytes.toString(Charsets.UTF_8))
            val parent = persistedFile.parentFile ?: error("Unable to create Registry directory")
            check(parent.exists() || parent.mkdirs()) { "Unable to create Registry directory" }
            val staging = File(parent, "tools.json.part")
            staging.writeBytes(manifestBytes)
            commitPersistedRegistry(staging)
            AppResult.Success(manifests.size)
        } catch (throwable: Throwable) {
            AppResult.Failure(
                AppError(
                    code = if (throwable is SecurityException) ErrorCode.SECURITY else ErrorCode.NETWORK,
                    message = "Tool manifest update failed: ${throwable.message ?: "unknown error"}",
                    cause = throwable,
                ),
            )
        }
    }

    /**
     * 选择验签公钥：内置固定锚点未启用（为空）时使用调用方提供的公钥；
     * 一旦 [PINNED_REGISTRY_KEY_BASE64] 被填入正式公钥，则强制使用它，
     * 忽略外部传入的密钥（防止“控制清单地址的人同时换掉公钥”）。
     */
    private fun effectivePublicKey(request: SignedRegistryRequest): String {
        if (PINNED_REGISTRY_KEY_BASE64.isNotBlank()) {
            return PINNED_REGISTRY_KEY_BASE64
        }
        require(request.publicKeyBase64.isNotBlank()) { "Signing public key not configured" }
        return request.publicKeyBase64
    }

    fun clearRemoteRegistry() {
        persistedFile.delete()
    }

    /** Import a self-contained .txplugin ZIP into app-private storage. */
    suspend fun inspectLocal(uri: Uri, execution: String = "PROCESS"): AppResult<LocalPluginPreview> = withContext(Dispatchers.IO) {
        try {
            val totalBytes = queryDocumentSize(uri)
            // Most document providers expose a seekable descriptor. Reading the ZIP central
            // directory avoids walking through multi-gigabyte payload entries before showing
            // the confirmation dialog. Pipe-backed providers fall back to streaming safely.
            val manifestText = inspectSeekableManifest(uri, execution) ?: inspectStreamingManifest(uri, execution)
            val parsed = PluginPackageProtocol.decode(manifestText)
            val manifest = parsed.copy(source = "LOCAL", offlineOnly = true, installMethod = "LOCAL_PACKAGE")
            ToolManifestValidator.validateAll(listOf(manifest))
            requireExecution(manifest, execution)
            validateCandidate(manifest)
            if (ProotWebPackagePreflight.required(manifest)) {
                val operation = currentCoroutineContext()
                ProotWebPackagePreflight.preview(context.cacheDir, manifest,
                    { context.contentResolver.openInputStream(uri) ?: error("Unable to read Plugin package") }, { operation.ensureActive() })
            }
            AppResult.Success(
                LocalPluginPreview(
                    manifest = manifest,
                    archiveSizeBytes = totalBytes,
                    alreadyImported = isLocalVersionImported(manifest.id, manifest.version),
                ),
            )
        } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
        catch (throwable: Throwable) {
            AppResult.Failure(AppError(ErrorCode.SECURITY, "Local Plugin preview failed: ${throwable.message ?: "unknown error"}", throwable))
        }
    }

    private suspend fun inspectSeekableManifest(uri: Uri, execution: String): String? {
        val descriptor = context.contentResolver.openFileDescriptor(uri, "r") ?: return null
        descriptor.use {
            val archive = try {
                ZipFile(File("/proc/self/fd/${descriptor.fd}"))
            } catch (_: IOException) {
                return null
            }
            archive.use { zip ->
                var manifestEntry: ZipEntry? = null
                var entryCount = 0
                val entries = zip.entries()
                while (entries.hasMoreElements()) {
                    currentCoroutineContext().ensureActive()
                    val entry = entries.nextElement()
                    require(++entryCount <= if (execution == "WEB") WebPluginPackagePolicy.MAX_ARCHIVE_ENTRIES else LocalPluginArchive.MAX_ENTRIES) { "Too many entries in Plugin package" }
                    val name = validatePluginEntryName(entry.name)
                    if (name == "manifest.json" && !entry.isDirectory) {
                        require(manifestEntry == null) { "Plugin package contains a duplicate manifest.json" }
                        manifestEntry = entry
                    }
                }
                val entry = manifestEntry ?: error("Plugin package is missing manifest.json")
                require(entry.size < 0L || entry.size <= MAX_MANIFEST_BYTES) { "manifest.json is too large" }
                return zip.getInputStream(entry).use(::readManifestText)
            }
        }
    }

    private suspend fun inspectStreamingManifest(uri: Uri, execution: String): String {
        val operation = currentCoroutineContext()
        return context.contentResolver.openInputStream(uri)?.use { LocalPluginArchive.inspect(it,
            checkCancellation = { operation.ensureActive() },
            maximumBytes = if (execution == "WEB") WebPluginPackagePolicy.MAX_ARCHIVE_BYTES else LocalPluginArchive.MAX_BYTES,
            maximumEntries = if (execution == "WEB") WebPluginPackagePolicy.MAX_ARCHIVE_ENTRIES else LocalPluginArchive.MAX_ENTRIES) } ?: error("Unable to read Plugin package")
    }

    private fun validatePluginEntryName(rawName: String) = LocalPluginArchive.entryName(rawName)
    private fun readManifestText(input: InputStream) = LocalPluginArchive.readManifest(input)

    suspend fun importLocal(
        uri: Uri,
        onProgress: (LocalPluginImportProgress) -> Unit = {},
        expected: ToolManifest? = null,
        execution: String = "PROCESS",
    ): AppResult<ToolManifest> = withContext(Dispatchers.IO) {
        try {
            AppResult.Success(localStore.import(
                input = { context.contentResolver.openInputStream(uri) ?: error("Unable to read Plugin package") },
                total = queryDocumentSize(uri), expected = expected,
                validateCandidate = { requireExecution(it, execution); validateCandidate(it) }, progress = onProgress,
                maximumBytes = if (execution == "WEB") WebPluginPackagePolicy.MAX_ARCHIVE_BYTES else LocalPluginArchive.MAX_BYTES,
                maximumEntries = if (execution == "WEB") WebPluginPackagePolicy.MAX_ARCHIVE_ENTRIES else LocalPluginArchive.MAX_ENTRIES,
            ))
        } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
        catch (failure: Exception) {
            AppResult.Failure(AppError(ErrorCode.SECURITY, "Local Plugin import failed: ${failure.message.orEmpty()}", failure))
        }
    }

    suspend fun removeWebPackage(expected: ToolManifest) = withContext(Dispatchers.IO) { localStore.removeWeb(expected) }

    private fun requireExecution(manifest: ToolManifest, execution: String) {
        require(execution in setOf("PROCESS", "WEB"))
        require((if (WebPluginPackagePolicy.isWeb(manifest)) "WEB" else "PROCESS") == execution) {
            "Please import this package from the corresponding Web Plugin or process Tool entry"
        }
    }

    private fun validateCandidate(candidate: ToolManifest) {
        val previous = loadAll()
        if (WebPluginPackagePolicy.isWeb(candidate)) require(candidate.id !in REMOVED_TOOL_IDS) { "This Tool identifier can't be used for a Web Plugin" }
        val sameTool = previous.find { it.id == candidate.id }
        if (candidate.schemaVersion == 2) {
            require(sameTool?.source != "REMOTE") { "v2 packages can't override built-in or online Tool identities" }
            require(sameTool?.plugin?.id?.let { it == candidate.plugin!!.id } != false) { "Updates can't change the Plugin identity" }
            require(sameTool == null || WebPluginPackagePolicy.isWeb(sameTool) == WebPluginPackagePolicy.isWeb(candidate)) { "Updates can't change the execution form" }
            if (WebPluginPackagePolicy.isWeb(candidate) && sameTool != null) {
                require(candidate.version == sameTool.version || SemanticVersion.parse(candidate.version)!! > SemanticVersion.parse(sameTool.version)!!) { "Web Plugin version must increase" }
            }
        } else require(sameTool?.plugin == null) { "Can't override a v2 Plugin identity with v1" }
        require(previous.none { it.id != candidate.id && PluginPackageProtocol.identity(it) == PluginPackageProtocol.identity(candidate) }) {
            "Plugin identity is already used by another package"
        }
    }

    private fun queryDocumentSize(uri: Uri): Long? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { cursor ->
            val index = cursor.getColumnIndex(OpenableColumns.SIZE)
            if (index >= 0 && cursor.moveToFirst() && !cursor.isNull(index)) cursor.getLong(index) else null
        }
    }.getOrNull()

    private val localStore by lazy { LocalPluginStore(localRoot, context.cacheDir) }
    fun localPayloadRoot(toolId: String, version: String? = null): File? = localStore.payload(toolId, version)
    fun localManifest(toolId: String, version: String): ToolManifest? = localStore.manifest(toolId, version)
    private fun isLocalVersionImported(toolId: String, version: String) = localStore.contains(toolId, version)
    private fun loadLocalManifests(): List<ToolManifest> = localStore.load()

    private fun download(url: String): ByteArray {
        val response = httpClient.newCall(Request.Builder().url(url).build()).execute()
        response.use {
            if (!it.request.url.isHttps) {
                throw RegistrySecurityException("Tool manifest request was redirected to a non-HTTPS URL")
            }
            check(it.isSuccessful) { "HTTP ${it.code}" }
            val body = it.body
            check(body.contentLength() <= MAX_REGISTRY_BYTES) { "Tool manifest exceeds the size limit" }
            val output = ByteArrayOutputStream(minOf(body.contentLength().coerceAtLeast(0), MAX_REGISTRY_BYTES).toInt())
            body.byteStream().use { input ->
                val buffer = ByteArray(16 * 1024)
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    if (output.size() + read > MAX_REGISTRY_BYTES) {
                        throw IllegalStateException("Tool manifest exceeds the size limit")
                    }
                    output.write(buffer, 0, read)
                }
            }
            return output.toByteArray()
        }
    }

    private fun decodeSignature(bytes: ByteArray): ByteArray {
        val text = bytes.toString(Charsets.UTF_8).trim()
        return runCatching { Base64.decode(text, Base64.DEFAULT) }.getOrElse { bytes }
    }

    private fun verifySignature(
        payload: ByteArray,
        signatureBytes: ByteArray,
        publicKeyBase64: String,
    ) {
        val valid = runCatching {
            PluginSignatureVerifier.verify(payload, signatureBytes, Base64.decode(publicKeyBase64, Base64.DEFAULT))
        }.getOrElse { throw RegistrySecurityException("Tool manifest public key or signature format is invalid", it) }
        if (!valid) throw RegistrySecurityException("Tool manifest signature verification failed")
    }

    private class RegistrySecurityException(
        message: String,
        cause: Throwable? = null,
    ) : SecurityException(message, cause)

    private fun parseAndValidate(text: String): List<ToolManifest> {
        val manifests = runCatching {
            json.decodeFromString<List<ToolManifest>>(text)
        }.getOrElse {
            val document = json.decodeFromString<ToolRegistryDocument>(text)
            require(document.schemaVersion == 1) { "Unsupported Registry Schema: ${document.schemaVersion}" }
            require(document.version > 0) { "Registry version must be positive" }
            document.tools
        }
        return ToolManifestValidator.validateAll(manifests)
    }

    private fun commitPersistedRegistry(staging: File) {
        runCatching {
            Files.move(
                staging.toPath(),
                persistedFile.toPath(),
                StandardCopyOption.ATOMIC_MOVE,
                StandardCopyOption.REPLACE_EXISTING,
            )
        }.recoverCatching {
            Files.move(
                staging.toPath(),
                persistedFile.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
            )
        }.getOrElse { throw IllegalStateException("Unable to commit Tool manifest", it) }
    }

    companion object {
        const val REGISTRY_ASSET = "registry/tools.json"
        const val MAX_REGISTRY_BYTES = 1024 * 1024L
        val REMOVED_TOOL_IDS = setOf("claude-code", "openclaw", "hermes-agent")
        // Android + ARM64 NDK + Flutter archives can exceed 4 GiB after extraction.
        const val MAX_PACKAGE_BYTES = 8L * 1024L * 1024L * 1024L
        const val PROGRESS_REPORT_BYTES = 4L * 1024L * 1024L
        const val MAX_MANIFEST_BYTES = 1024L * 1024L

        /**
         * 可选的内置固定公钥（APK 内信任锚）：
         * - 留空 = 当前接受“自定义公钥仅防传输损坏”的语义，[effectivePublicKey] 使用调用方传入的公钥；
         * - 填入项目正式 Ed25519 SPKI（Base64）后，所有远程清单更新强制用该密钥校验，
         *   外部传入的公钥被忽略，能防“控制清单地址者同时提供公钥”的篡改场景。
         */
        const val PINNED_REGISTRY_KEY_BASE64 = ""
    }

    private val localRoot: File
        get() = File(context.filesDir, "plugins")
}
