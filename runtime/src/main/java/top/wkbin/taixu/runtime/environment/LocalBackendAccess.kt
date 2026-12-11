package top.wkbin.taixu.runtime.environment

import top.wkbin.taixu.core.datastore.RemoteServerRepository

/** Guard the service entry as well as its UI so alternate install/uninstall routes cannot bypass it. */
class LocalBackendAccess(private val servers: RemoteServerRepository) {
    fun requireLocal() {
        check(servers.activeId.value == null) { "The current main system does not support local Plugin operations; explicitly switch back to the local system in Linux system management first" }
    }
}
