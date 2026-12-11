package top.wkbin.taixu.runtime

/** Commands may run concurrently; cleanup needs an idle runtime and prevents new launches. */
internal class StorageActivityGate {
    private val monitor = Any()
    private var active = 0
    private var cleaning = false

    suspend fun <T> activity(block: suspend () -> T): T {
        synchronized(monitor) {
            check(!cleaning) { "Cleaning storage; please start the Task later" }
            active++
        }
        try { return block() } finally { synchronized(monitor) { active-- } }
    }

    suspend fun <T> cleanup(block: suspend () -> T): T {
        synchronized(monitor) {
            check(!cleaning && active == 0) { "A command or Build is running; clean up after it ends" }
            cleaning = true
        }
        try { return block() } finally { synchronized(monitor) { cleaning = false } }
    }
}
