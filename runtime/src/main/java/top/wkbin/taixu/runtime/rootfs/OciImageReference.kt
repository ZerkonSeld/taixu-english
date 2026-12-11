package top.wkbin.taixu.runtime.rootfs

/** Docker reference grammar; TaiXu's installation routes currently serve Docker Hub images. */
internal data class OciImageReference(val repo: String, val tag: String, val digest: String?) {
    val manifestRef: String get() = digest ?: tag

    companion object {
        private val component = "[a-z0-9]+(?:(?:[._]|__|-+)[a-z0-9]+)*"
        private val grammar = Regex("($component(?:/$component)*)(?::([A-Za-z0-9_][A-Za-z0-9_.-]{0,127}))?(?:@(sha256:[a-f0-9]{64}))?")

        fun parse(value: String): OciImageReference {
            require(value.isNotEmpty() && value.length <= 1024) { "Image reference is empty or too long" }
            require(!value.matches(Regex("[a-f0-9]{64}"))) { "An image ID cannot be used as an image name" }
            val first = value.substringBefore('/')
            val explicitHost = '/' in value && ('.' in first || ':' in first || first == "localhost" || first != first.lowercase())
            require(!explicitHost || first in setOf("docker.io", "index.docker.io")) {
                "The current install route only supports Docker Hub images"
            }
            val name = if (explicitHost) value.substringAfter('/') else value
            val match = grammar.matchEntire(name)
            require(match != null) { "Invalid image reference format: repository must be lowercase, or the tag or SHA256 digest format is wrong" }
            val path = match.groupValues[1]
            val repo = if ('/' in path) path else "library/$path"
            require("docker.io/$repo".length <= 255) { "Image repository name too long" }
            val digest = match.groupValues[3].ifEmpty { null }
            return OciImageReference(repo, match.groupValues[2].ifEmpty { if (digest == null) "latest" else "" }, digest)
        }
    }
}
