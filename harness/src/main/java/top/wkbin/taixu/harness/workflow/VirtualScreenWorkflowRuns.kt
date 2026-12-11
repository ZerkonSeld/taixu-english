package top.wkbin.taixu.harness.workflow

import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Job
import kotlinx.coroutines.sync.Mutex
import top.wkbin.taixu.runtime.virtualdisplay.PhoneTaskControl
import top.wkbin.taixu.runtime.virtualdisplay.PhoneTaskState
import top.wkbin.taixu.runtime.virtualdisplay.PhoneTaskRegistry

/** Retain screen ownership and HUD pause/stop across gaps between DAG nodes. */
class VirtualScreenWorkflowRuns(private val registry: PhoneTaskRegistry) {
    private class Run(val job: Job) {
        val screens = ConcurrentHashMap<String, Screen>()
    }
    internal class Screen(val control: PhoneTaskControl) {
        val lock = Mutex()
        var revision: Long? = null
    }
    private val runs = ConcurrentHashMap<String, Run>()

    fun begin(executionId: String, job: Job) { check(runs.putIfAbsent(executionId, Run(job)) == null) }

    internal fun screen(executionId: String, session: String): Screen {
        val run = runs[executionId] ?: error("Virtual screen Workflow has not started yet")
        return run.screens.computeIfAbsent(session) {
            Screen(registry.start(session, run.job)
                ?: error(
                    "A phone task is already running (session=${registry.activeSession()}); " +
                        "only one can run globally at a time, cannot also occupy $session",
                ))
        }
    }

    internal fun beforeClose(executionId: String, session: String) {
        runs[executionId]?.screens?.remove(session)?.let {
            registry.release(session, it.control)
            it.control.finish(PhoneTaskState.COMPLETED)
        }
    }

    fun end(executionId: String, state: PhoneTaskState) {
        runs.remove(executionId)?.screens?.forEach { (session, screen) ->
            screen.control.finish(state)
            registry.release(session, screen.control)
        }
    }
}
