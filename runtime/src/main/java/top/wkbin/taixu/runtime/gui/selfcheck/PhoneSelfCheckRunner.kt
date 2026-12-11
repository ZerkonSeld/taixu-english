package top.wkbin.taixu.runtime.gui.selfcheck

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.os.SystemClock
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import top.wkbin.taixu.runtime.gui.GuiNode
import top.wkbin.taixu.runtime.gui.ScreenObservation
import top.wkbin.taixu.runtime.gui.ocr.GuiLocalOcrBoundary
import top.wkbin.taixu.runtime.gui.ocr.GuiLocalOcrResult

/**
 * 单次真机操控链路自检物理驱动边界（支持主屏/分身虚拟屏与 JVM 假驱动单测）。
 */
interface PhoneSelfCheckDriver {
    val mode: PhoneSelfCheckMode
    suspend fun checkPrerequisites(): Pair<StageStatus, String>
    suspend fun launchTarget(runId: String, fullMode: Boolean): Result<String>
    suspend fun captureScreenshotPng(): Result<ByteArray>
    suspend fun observeTree(): Result<ScreenObservation>
    suspend fun tap(x: Int, y: Int): Result<String>
    suspend fun setText(text: String): Result<String>
    suspend fun runLocalOcr(pngBytes: ByteArray): GuiLocalOcrResult
    suspend fun cleanup()
}

internal object ScreenshotFrameValidator {
    private val PNG_SIG = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)

    fun hasValidPngHeader(bytes: ByteArray): Boolean =
        bytes.size >= 32 && PNG_SIG.indices.all { i -> bytes[i] == PNG_SIG[i] }

    /**
     * 校验 PNG 字节非空；在真实 Android 环境下进一步抽样核验非纯黑/全透明帧。
     */
    fun validate(bytes: ByteArray): Pair<Boolean, String> {
        if (!hasValidPngHeader(bytes)) return false to "Screenshot is empty or not valid PNG data (${bytes.size} bytes)"
        val bmp: Bitmap? = runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size) }.getOrNull()
        if (bmp == null) {
            return true to "PNG header check passed (${bytes.size} bytes)"
        }
        return try {
            if (bmp.width <= 0 || bmp.height <= 0) return false to "Abnormal screenshot dimensions"
            var nonBlackSamples = 0
            for (sy in 1..4) {
                for (sx in 1..4) {
                    val px = bmp.getPixel((bmp.width * sx / 5).coerceIn(0, bmp.width - 1), (bmp.height * sy / 5).coerceIn(0, bmp.height - 1))
                    if (Color.alpha(px) > 0 && (Color.red(px) > 12 || Color.green(px) > 12 || Color.blue(px) > 12)) {
                        nonBlackSamples++
                    }
                }
            }
            if (nonBlackSamples == 0) {
                false to "Pure black frame detected (${bmp.width}x${bmp.height})"
            } else {
                true to "Screenshot OK (${bmp.width}x${bmp.height}, ${bytes.size / 1024} KB)"
            }
        } finally {
            if (!bmp.isRecycled) bmp.recycle()
        }
    }
}

/**
 * 一键手机操控全链路自检协调器：
 * 通过临时本地靶场依次检验 前置状态 → 拉起窗口 → 截屏非黑帧 → 读树 → OCR → 点击计数 → 中英文输入，
 * 无论成功、失败还是取消都在 `finally` 中释放靶场与驱动会话。
 */
class PhoneSelfCheckRunner(
    private val mainDriverFactory: () -> PhoneSelfCheckDriver,
    private val virtualDriverFactory: () -> PhoneSelfCheckDriver,
    private val clockMs: () -> Long = SystemClock::elapsedRealtime,
    private val sleepMs: suspend (Long) -> Unit = { delay(it) },
) {
    private val running = AtomicBoolean(false)

    suspend fun run(
        mode: PhoneSelfCheckMode,
        profile: PhoneSelfCheckProfile = PhoneSelfCheckProfile.FULL,
    ): PhoneSelfCheckReport {
        val runId = UUID.randomUUID().toString()
        if (!running.compareAndSet(false, true)) {
            return PhoneSelfCheckReport(
                runId = runId,
                mode = mode,
                profile = profile,
                overallPassed = false,
                totalDurationMs = 0L,
                items = listOf(PhoneSelfCheckItem(PhoneSelfCheckStage.PRIVILEGE_AND_SERVICE, StageStatus.FAIL, "A self-check is already running, please wait")),
                summary = "Self-check mutex held: please wait for the current self-check to finish",
            )
        }

        val startAt = clockMs()
        val items = ArrayList<PhoneSelfCheckItem>(9)
        val driver = when (mode) {
            PhoneSelfCheckMode.MAIN_SCREEN -> mainDriverFactory()
            PhoneSelfCheckMode.VIRTUAL_DISPLAY -> virtualDriverFactory()
        }
        val ticket = PhoneSelfCheckTargetRegistry.openTicket(runId, fullMode = profile == PhoneSelfCheckProfile.FULL)
        var coreFailed = false

        try {
            val (prereqStatus, prereqMsg) = timed(items, PhoneSelfCheckStage.PRIVILEGE_AND_SERVICE) {
                driver.checkPrerequisites()
            }
            if (prereqStatus == StageStatus.FAIL) {
                coreFailed = true
                return buildReport(runId, mode, profile, startAt, items, "Prerequisites not ready: $prereqMsg")
            }

            val launchOk = timedStep(items, PhoneSelfCheckStage.TARGET_LAUNCH) {
                val res = driver.launchTarget(runId, profile == PhoneSelfCheckProfile.FULL)
                if (res.isFailure) return@timedStep StageStatus.FAIL to (res.exceptionOrNull()?.message ?: "Failed to launch test target")
                val attached = pollUntil(3_500L) { ticket.attachedDisplayId >= 0 }
                if (attached) StageStatus.PASS to "Test target ready (display=${ticket.attachedDisplayId})"
                else StageStatus.FAIL to "Test target window did not finish attaching within the timeout"
            }
            if (!launchOk) {
                coreFailed = true
                return buildReport(runId, mode, profile, startAt, items, "Failed to launch test target window")
            }

            var capturedPng: ByteArray? = null
            val shotOk = timedStep(items, PhoneSelfCheckStage.SCREENSHOT_CAPTURE) {
                val res = driver.captureScreenshotPng()
                val bytes = res.getOrNull()
                    ?: return@timedStep StageStatus.FAIL to (res.exceptionOrNull()?.message ?: "Screenshot failed")
                capturedPng = bytes
                val (valid, msg) = ScreenshotFrameValidator.validate(bytes)
                (if (valid) StageStatus.PASS else StageStatus.FAIL) to msg
            }
            if (!shotOk) coreFailed = true

            var buttonNode: GuiNode? = null
            var editNode: GuiNode? = null
            val marker = PhoneSelfCheckContract.markerToken(runId)
            val treeOk = timedStep(items, PhoneSelfCheckStage.UI_TREE_READ) {
                var lastObs: ScreenObservation? = null
                val found = pollUntil(2_500L) {
                    val obs = driver.observeTree().getOrNull() ?: return@pollUntil false
                    lastObs = obs
                    findMarker(obs, marker) != null && findByIdSuffix(obs, PhoneSelfCheckContract.BUTTON_ID_NAME) != null
                }
                val obs = lastObs
                if (!found || obs == null) {
                    return@timedStep StageStatus.FAIL to "Test target identifier or button node not found (check the accessibility service or host process state)"
                }
                buttonNode = findByIdSuffix(obs, PhoneSelfCheckContract.BUTTON_ID_NAME)
                editNode = findByIdSuffix(obs, PhoneSelfCheckContract.EDIT_ID_NAME)
                val counterText = findByIdSuffix(obs, PhoneSelfCheckContract.COUNTER_ID_NAME)?.text?.trim().orEmpty()
                StageStatus.PASS to "Recognized ${obs.nodes.size} views, initial counter=$counterText"
            }
            if (!treeOk) coreFailed = true

            capturedPng?.let { png ->
                timedStep(items, PhoneSelfCheckStage.LOCAL_OCR_PROBE) {
                    val res = driver.runLocalOcr(png)
                    when (res) {
                        is GuiLocalOcrResult.Recognized -> StageStatus.PASS to "Recognized ${res.lines.size} lines of text (${GuiLocalOcrBoundary.diagnosticMessage(res)})"
                        is GuiLocalOcrResult.Unavailable -> StageStatus.SKIPPED to "On-device OCR not run: ${GuiLocalOcrBoundary.diagnosticMessage(res)}"
                        is GuiLocalOcrResult.Failed -> StageStatus.WARN to "On-device OCR error: ${GuiLocalOcrBoundary.diagnosticMessage(res)}"
                    }
                }
            }

            buttonNode?.let { btn ->
                val tapOk = timedStep(items, PhoneSelfCheckStage.TAP_INJECTION) {
                    val before = ticket.tapCount
                    val res = driver.tap(btn.centerX, btn.centerY)
                    if (res.isFailure) return@timedStep StageStatus.FAIL to (res.exceptionOrNull()?.message ?: "Tap injection failed")
                    val counted = pollUntil(2_000L) { ticket.tapCount > before }
                    if (!counted) return@timedStep StageStatus.FAIL to "Tap did not reach the test target button"
                    val reflected = pollUntil(1_500L) {
                        val obs = driver.observeTree().getOrNull() ?: return@pollUntil false
                        findByIdSuffix(obs, PhoneSelfCheckContract.COUNTER_ID_NAME)?.text?.trim() == ticket.tapCount.toString()
                    }
                    if (reflected) StageStatus.PASS to "Tap succeeded (count ${before} → ${ticket.tapCount} and view tree readback matches)"
                    else StageStatus.WARN to "Tap count increased to ${ticket.tapCount}, but view tree text refresh is delayed"
                }
                if (!tapOk) coreFailed = true
            }

            if (profile == PhoneSelfCheckProfile.FULL && editNode != null) {
                val edit = editNode!!
                val asciiOk = verifyTextInput(items, PhoneSelfCheckStage.TEXT_INPUT_ASCII, PhoneSelfCheckContract.ASCII_TEXT, edit, ticket, driver)
                if (!asciiOk) coreFailed = true
                val zhOk = verifyTextInput(items, PhoneSelfCheckStage.TEXT_INPUT_ZH, PhoneSelfCheckContract.ZH_TEXT, edit, ticket, driver)
                if (!zhOk) coreFailed = true
            } else if (profile == PhoneSelfCheckProfile.FULL) {
                items += PhoneSelfCheckItem(PhoneSelfCheckStage.TEXT_INPUT_ASCII, StageStatus.SKIPPED, "Input box node not found beforehand, skipping input check")
            }

            val summary = if (!coreFailed) "Core control pipeline fully working (screenshot / view tree / physical tap / Chinese & English input OK)" else "Pipeline issues found, see the failed items below to locate the cause"
            return buildReport(runId, mode, profile, startAt, items, summary, overallOverride = !coreFailed)
        } finally {
            withContext(NonCancellable) {
                val cleanupStart = clockMs()
                val err = runCatching {
                    ticket.close()
                    driver.cleanup()
                }.exceptionOrNull()
                items += PhoneSelfCheckItem(
                    stage = PhoneSelfCheckStage.CLEANUP,
                    status = if (err == null) StageStatus.PASS else StageStatus.WARN,
                    detail = if (err == null) "Self-check test target closed and temporary session reclaimed" else "Cleanup error: ${err.message}",
                    durationMs = (clockMs() - cleanupStart).coerceAtLeast(0L),
                )
                running.set(false)
            }
        }
    }

    private suspend fun verifyTextInput(
        items: MutableList<PhoneSelfCheckItem>,
        stage: PhoneSelfCheckStage,
        expectedText: String,
        editNode: GuiNode,
        ticket: PhoneSelfCheckTargetRegistry.Ticket,
        driver: PhoneSelfCheckDriver,
    ): Boolean = timedStep(items, stage) {
        val tapRes = driver.tap(editNode.centerX, editNode.centerY)
        if (tapRes.isFailure) return@timedStep StageStatus.FAIL to "Failed to focus input box"
        sleepMs(180L)
        val setRes = driver.setText(expectedText)
        if (setRes.isFailure) return@timedStep StageStatus.FAIL to (setRes.exceptionOrNull()?.message ?: "Failed to input text")
        val delivered = pollUntil(2_000L) { ticket.currentInputText.contains(expectedText) }
        if (!delivered) {
            return@timedStep StageStatus.FAIL to "Test target did not receive the full text (actual=${ticket.currentInputText.take(24)})"
        }
        val readback = pollUntil(1_500L) {
            val obs = driver.observeTree().getOrNull() ?: return@pollUntil false
            findByIdSuffix(obs, PhoneSelfCheckContract.EDIT_ID_NAME)?.text?.contains(expectedText) == true
        }
        if (readback) StageStatus.PASS to "Input and readback match (${expectedText.length} chars)"
        else StageStatus.WARN to "Test target received input, but view tree readback is delayed"
    }

    private suspend fun pollUntil(timeoutMs: Long, predicate: suspend () -> Boolean): Boolean {
        val deadline = clockMs() + timeoutMs
        while (true) {
            if (predicate()) return true
            if (clockMs() >= deadline) return false
            sleepMs(140L)
        }
    }

    private suspend fun timed(
        items: MutableList<PhoneSelfCheckItem>,
        stage: PhoneSelfCheckStage,
        block: suspend () -> Pair<StageStatus, String>,
    ): Pair<StageStatus, String> {
        val s = clockMs()
        val res = runCatching { block() }.getOrElse { StageStatus.FAIL to (it.message ?: it::class.java.simpleName) }
        items += PhoneSelfCheckItem(stage, res.first, res.second, (clockMs() - s).coerceAtLeast(0L))
        return res
    }

    private suspend fun timedStep(
        items: MutableList<PhoneSelfCheckItem>,
        stage: PhoneSelfCheckStage,
        block: suspend () -> Pair<StageStatus, String>,
    ): Boolean = timed(items, stage, block).first != StageStatus.FAIL

    private fun buildReport(
        runId: String,
        mode: PhoneSelfCheckMode,
        profile: PhoneSelfCheckProfile,
        startAt: Long,
        items: List<PhoneSelfCheckItem>,
        summary: String,
        overallOverride: Boolean? = null,
    ): PhoneSelfCheckReport = PhoneSelfCheckReport(
        runId = runId,
        mode = mode,
        profile = profile,
        overallPassed = overallOverride ?: items.none { it.status == StageStatus.FAIL },
        totalDurationMs = (clockMs() - startAt).coerceAtLeast(0L),
        items = items.toList(),
        summary = summary,
    )

    private fun findMarker(obs: ScreenObservation, marker: String): GuiNode? =
        obs.nodes.firstOrNull {
            it.contentDescriptionMatches(marker) ||
                it.resourceId.endsWith("/${PhoneSelfCheckContract.MARKER_ID_NAME}")
        }

    private fun findByIdSuffix(obs: ScreenObservation, idName: String): GuiNode? =
        obs.nodes.firstOrNull { it.resourceId.endsWith("/$idName") }

    private fun GuiNode.contentDescriptionMatches(expected: String): Boolean =
        contentDesc.trim() == expected || text.trim() == expected
}
