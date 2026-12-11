package top.wkbin.taixu.core.tools

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.*
import top.wkbin.taixu.core.model.AiModelProfileBundle
import top.wkbin.taixu.core.model.AiModelProfileExport
import top.wkbin.taixu.core.model.ModelGroupExport
import java.net.URI
import java.io.InputStream
import java.io.ByteArrayOutputStream

/** Versioned, bounded parser shared by settings and onboarding. Errors never echo source credentials. */
object AiProfileTransferFormat {
    const val SCHEMA_VERSION = 2
    const val MAX_BYTES = 2 * 1024 * 1024
    const val MAX_PROFILES = 500
    const val MAX_GROUPS = 200
    val json = Json { prettyPrint = true; ignoreUnknownKeys = true; encodeDefaults = true }

    data class ParsedTransferPayload(
        val profiles: List<AiModelProfileExport>,
        val groups: List<ModelGroupExport> = emptyList(),
    )

    fun read(input: InputStream): String {
        val bytes = ByteArrayOutputStream()
        val buffer = ByteArray(8_192)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            require(bytes.size() + count <= MAX_BYTES) { "Config file cannot exceed 2 MiB" }
            bytes.write(buffer, 0, count)
        }
        return bytes.toString(Charsets.UTF_8.name())
    }

    fun parse(raw: String): List<AiModelProfileExport> = parseBundle(raw).profiles

    fun parseBundle(raw: String): ParsedTransferPayload {
        require(raw.isNotBlank()) { "Import content is empty" }
        require(raw.length <= MAX_BYTES && raw.toByteArray(Charsets.UTF_8).size <= MAX_BYTES) { "Config file cannot exceed 2 MiB" }
        val payload = try {
            when (val root = json.parseToJsonElement(raw)) {
                is JsonArray -> ParsedTransferPayload(json.decodeFromJsonElement<List<AiModelProfileExport>>(root))
                is JsonObject -> if ("profiles" in root) {
                    val bundle = json.decodeFromJsonElement<AiModelProfileBundle>(root)
                    requireVersion(bundle.schemaVersion)
                    val profiles = json.decodeFromJsonElement<List<AiModelProfileExport>>(root.getValue("profiles")).map {
                        requireVersion(it.schemaVersion)
                        require(it.schemaVersion <= bundle.schemaVersion) { "Config bundle and profile versions do not match" }
                        it.copy(schemaVersion = bundle.schemaVersion)
                    }
                    ParsedTransferPayload(profiles, bundle.groups)
                } else ParsedTransferPayload(listOf(json.decodeFromJsonElement<AiModelProfileExport>(root)))
                else -> throw IllegalArgumentException("JSON must be a Model profile, a profile array or a config bundle")
            }
        } catch (_: SerializationException) {
            throw IllegalArgumentException("Invalid JSON structure or field types; please check the config file")
        }
        validate(payload.profiles)
        validateGroups(payload.groups)
        return payload
    }

    fun validateGroups(groups: List<ModelGroupExport>) {
        require(groups.size <= MAX_GROUPS) { "At most 200 Model groups can be imported at once" }
        val ids = groups.mapNotNull { it.id?.trim()?.takeIf(String::isNotEmpty) }
        require(ids.distinct().size == ids.size) { "Config bundle contains duplicate Model group IDs" }
        groups.forEachIndexed { index, group ->
            val prefix = "Model group ${index + 1}: "
            require(group.name.isNotBlank()) { prefix + "Missing Model group name" }
            require(group.name.length <= 256 && group.description.length <= 2_048) { prefix + "Model group name or description too long" }
            require(group.members.size <= MAX_PROFILES) { prefix + "Number of members exceeds the limit" }
            require(group.members.all { it.modelId.isNotBlank() && (it.modelVariant?.length ?: 0) <= 512 }) {
                prefix + "Invalid Model group member reference"
            }
        }
    }

    fun validate(profiles: List<AiModelProfileExport>) {
        require(profiles.isNotEmpty()) { "Config bundle contains no Model profiles" }
        require(profiles.size <= MAX_PROFILES) { "At most 500 profiles can be imported at once" }
        val ids = profiles.mapNotNull { it.id?.trim()?.takeIf(String::isNotEmpty) }
        require(ids.distinct().size == ids.size) { "Config bundle contains duplicate profile IDs" }
        profiles.forEachIndexed { index, profile ->
            requireVersion(profile.schemaVersion)
            val prefix = "Profile ${index + 1}: "
            require(profile.model.isNotBlank() || profile.name.isNotBlank()) { prefix + "Missing Model name or ID" }
            require(profile.name.length <= 512 && profile.model.length <= 16_384 && profile.customHeaders.length <= 16_384) { prefix + "Config field too long" }
            require(profile.credentialsIncluded != false || (profile.apiKey.isNullOrBlank() && profile.apiKeys.all(String::isBlank) && profile.customHeaders.isBlank())) {
                prefix + "Credential declaration does not match content"
            }
            validateEndpoint(profile.baseUrl, prefix)
            require(profile.temperature?.let { it.isFinite() && it in 0f..2f } != false) { prefix + "Temperature must be 0–2" }
            require(profile.topP?.let { it.isFinite() && it in 0f..1f } != false) { prefix + "topP must be 0–1" }
            require(profile.requestsPerMinutePerKey >= 0) { prefix + "Request rate cannot be negative" }
            require(listOf(profile.maxTokens, profile.contextTokens, profile.compactionKeepRecentTokens, profile.compactionReserveTokens).all { it == null || it > 0 }) {
                prefix + "Token budget must be positive"
            }
        }
    }

    private fun requireVersion(version: Int) {
        require(version in 1..SCHEMA_VERSION) { "This config version is not supported; please use an export from a compatible TaiXu version" }
    }

    private fun validateEndpoint(raw: String, prefix: String) {
        if (raw.isBlank()) return // Legacy profiles can use their provider's default endpoint.
        val uri = runCatching { URI(raw.trim()) }.getOrNull()
        val host = uri?.host?.lowercase().orEmpty().removeSurrounding("[", "]")
        val octets = host.split('.')
        val loopback = host == "localhost" || host == "::1" ||
            (octets.size == 4 && octets.first() == "127" && octets.all { it.toIntOrNull() in 0..255 })
        require(uri != null && host.isNotBlank() && (uri.scheme.equals("https", true) || (uri.scheme.equals("http", true) && loopback))) {
            prefix + "Endpoint must use HTTPS; local loopback addresses may use HTTP"
        }
    }
}
