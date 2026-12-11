package top.wkbin.taixu.harness.groupchat

import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.first
import top.wkbin.taixu.core.common.logging.AppLogger
import top.wkbin.taixu.core.database.repository.GroupChatRepository
import top.wkbin.taixu.core.model.SessionRunState
import top.wkbin.taixu.core.model.bot.Bot
import top.wkbin.taixu.core.model.bot.GroupDelivery
import top.wkbin.taixu.core.model.bot.GroupLateReply
import top.wkbin.taixu.core.model.bot.GroupChat
import top.wkbin.taixu.core.model.bot.GroupMessage
import top.wkbin.taixu.core.model.bot.GroupSenderType
import top.wkbin.taixu.harness.session.PromptSubmission
import top.wkbin.taixu.harness.session.SessionControl

/** Projects a single native turn into the group timeline; admission is recorded before observing output. */
internal class GroupBotResponder(
    private val groupRepository: GroupChatRepository,
    private val prepareSession: suspend (Bot, String) -> String,
    private val sessionControl: SessionControl,
    private val logger: AppLogger,
    private val liveReplies: MutableStateFlow<Map<String, GroupReplyProgress>>,
    private val freshness: GroupReplyFreshness? = null,
    private val lateReplyScope: CoroutineScope? = null,
    private val workGraceMs: Long = WORK_GRACE_MS,
    private val taskTracker: GroupReplyTaskTracker? = null,
    private val contextScope: GroupContextScope? = null,
    private val bindAttachments: suspend (String, String) -> Unit = { _, _ -> },
) {
    private val observer = GroupReplyObserver(sessionControl, logger, taskTracker)
    private val lateReplyWatcher = GroupLateReplyWatcher(
        groupRepository, sessionControl, logger, liveReplies, lateReplyScope, taskTracker,
    )
    suspend fun respond(
        group: GroupChat,
        bot: Bot,
        trigger: String,
        history: String,
        members: List<Bot>,
        imageUrls: List<String>,
        admission: CompletableDeferred<Boolean>?,
        delegatedTaskId: String? = null,
        workReceiptId: String? = null,
        deliveryId: String? = null,
        claimNonce: String? = null,
        sessionOverride: String? = null,
        onAdmitted: suspend (String?) -> Unit = {},
        silentPass: Boolean = false,
        promptHistory: String? = null,
        lateReplyCallerId: String? = null,
        onSubmitted: suspend () -> Unit = {},
        onLateReply: (suspend (String) -> Unit)? = null,
    ): GroupTurnOutcome {
        var activeSessionId: String? = null
        var submissionAttempted = false
        var admittedTaskId: String? = null
        var contextBinding: GroupReplyFreshness.Binding? = null
        val placeholderId = deliveryId?.let { "delivery-reply:$it" } ?: UUID.randomUUID().toString()
        val startedAt = System.currentTimeMillis()
        val limits = group.executionLimits
        val executionPolicy = GroupExecutionPolicy(limits.warnAfterMs, limits.stopAfterMs)
        try {
            groupRepository.postMessage(
                GroupMessage(
                    id = placeholderId,
                    groupId = group.id,
                    senderId = bot.id,
                    senderName = bot.name,
                    senderType = GroupSenderType.BOT,
                    content = "",
                    timestamp = startedAt,
                    isStreaming = true,
                    delegatedTaskId = delegatedTaskId,
                ),
            )
            val sessionReady = runCatching { sessionOverride ?: prepareSession(bot, group.id) }
            if (sessionReady.isFailure) {
                val error = sessionReady.exceptionOrNull()
                logger.e("[GroupChatDispatcher] Bot ${bot.name} group-scoped Session preparation failed", error)
                val text = "❌ Cannot prepare Session: ${error?.message}"
                groupRepository.updateStreamingMessage(placeholderId, text, false)
                if (deliveryId != null) {
                    groupRepository.finishDelivery(deliveryId, GroupDelivery.REJECTED, text, claimNonce)
                }
                return GroupTurnOutcome(text, failed = true)
            }
            val sessionId = sessionReady.getOrThrow()
            activeSessionId = sessionId
            currentCoroutineContext().ensureActive()
            val baseline = sessionControl.prepareRemoteSession(sessionId).map { it.id }.toSet()
            val baselineOutputRevision = sessionControl.modelOutputRevisions.value[sessionId] ?: 0L
            contextBinding = freshness?.begin(sessionId, group, bot.id, placeholderId)
            // A round passes only unseen lines; other deliveries keep the binding's full view.
            val resolvedHistory = if (promptHistory != null) contextScope?.history(group, bot.id, sessionId, true) ?: promptHistory
                else contextBinding?.history ?: contextScope?.history(group, bot.id, sessionId, false) ?: history
            val prompt = buildGroupPrompt(group, bot, trigger, resolvedHistory, members, groupRepository.getTeam(group.id), groupRepository.getGovernance(group.id))
            bindAttachments(sessionId, prompt)
            if (deliveryId != null) {
                val nonce = requireNotNull(claimNonce) { "Inbox lease missing" }
                check(groupRepository.prepareDelivery(deliveryId, sessionId, nonce)) { "Inbox stopped, member removed, or source cleared" }
            }
            if (sessionOverride != null) require(groupRepository.getMembers(group.id).any { it.id == bot.id }) {
                "Executing member was removed from the source group chat; Task not submitted"
            }
            submissionAttempted = true
            val inheritedWork = contextScope?.workForReceipt(workReceiptId ?: delegatedTaskId)
            val work = inheritedWork?.let { GroupWorkContext(it, group.id) }
                ?: currentCoroutineContext()[GroupWorkContext] ?: GroupWorkContext(placeholderId, group.id)
            val submission = withContext(work) { sessionControl.submit(sessionId, prompt, imageUrls) }
            admittedTaskId = (submission as? PromptSubmission.Accepted)?.taskId
            if (deliveryId != null && submission is PromptSubmission.Accepted) {
                val nonce = requireNotNull(claimNonce) { "Inbox lease missing" }
                check(groupRepository.admitDelivery(deliveryId, sessionId, submission.taskId, nonce)) { "Group message acceptance receipt not saved" }
            }
            if (submission is PromptSubmission.Accepted) {
                onAdmitted(submission.taskId)
                try {
                    onSubmitted()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    logger.w("[GroupChatDispatcher] ${bot.name} failed to record seen after submission", failure)
                }
            }
            currentCoroutineContext().ensureActive()
            admission?.complete(submission is PromptSubmission.Accepted)
            if (submission !is PromptSubmission.Accepted) {
                val reason = (submission as? PromptSubmission.Rejected)?.reason?.name ?: "Submission error"
                val text = "❌ Cannot start reply: $reason"
                groupRepository.updateStreamingMessage(placeholderId, text, false)
                if (deliveryId != null) {
                    groupRepository.finishDelivery(deliveryId, GroupDelivery.REJECTED, text, claimNonce)
                }
                return GroupTurnOutcome(text, failed = true)
            }

            var sawWork = false
            var warned = false
            var lastProgress: GroupReplyProgress? = null
            suspend fun observe(completionOnly: Boolean): GroupReplyObserver.ReplyOutcome =
                withGroupReplyCheckpoints(persist = { progress ->
                    groupRepository.updateStreamingMessage(placeholderId, progress.content, true, progress.steps, progress.reasoning)
                }) { checkpoint ->
                    observer.awaitReply(
                        sessionId, bot, baseline, startedAt, baselineOutputRevision, completionOnly, admittedTaskId,
                        executionPolicy = if (delegatedTaskId != null && sessionOverride != null) executionPolicy else null,
                    ) { progress ->
                        lastProgress = progress
                        if (progress.executionWarning && !warned) {
                            warned = true
                            groupRepository.postMessage(GroupMessage(
                                id = "execution-warning:$placeholderId", groupId = group.id,
                                senderId = "system", senderName = "System notice", senderType = GroupSenderType.SYSTEM,
                                content = "⚠️ ${bot.name} has made no Tool execution progress for ${limits.warnAfterMs / 1_000}s; Model output does not mean the Task is advancing. If there is still no progress after ${limits.stopAfterMs / 1_000}s, this round will stop and report back to the original owner.",
                                timestamp = System.currentTimeMillis(), delegatedTaskId = delegatedTaskId))
                        }
                        if (progress.steps.isNotEmpty() || progress.contentText.hasText) sawWork = true
                        liveReplies.update { it + (placeholderId to progress) }
                        checkpoint(progress)
                    }
                }

            val outcome = if (lateReplyScope != null && onLateReply != null) {
                val first = withTimeoutOrNull(workGraceMs) { observe(completionOnly = false) }
                val runState = sessionControl.sessionRunStates.value[sessionId]
                val waitingApproval = runState == SessionRunState.WAITING_APPROVAL
                if (first == null && (sawWork || waitingApproval) &&
                    (runState == SessionRunState.RUNNING || waitingApproval)) {
                    lastProgress?.let { progress ->
                        groupRepository.updateStreamingMessage(
                            placeholderId, progress.content, true, progress.steps, progress.reasoning,
                        )
                    }
                    lateReplyWatcher.watch(
                        group = group,
                        bot = bot,
                        sessionId = sessionId,
                        baseline = baseline,
                        startedAt = startedAt,
                        baselineOutputRevision = baselineOutputRevision,
                        placeholderId = placeholderId,
                        callerBotId = lateReplyCallerId,
                        onLateReply = onLateReply,
                        taskId = admittedTaskId,
                    )
                    return GroupTurnOutcome("", failed = false, working = true, messageId = placeholderId, observed = true)
                }
                first ?: observe(completionOnly = false)
            } else {
                observe(completionOnly = false)
            }
            val latest = outcome.candidate
            val content = latest?.text?.trim().orEmpty()
            val cleanPass = silentPass && !outcome.failed && !outcome.replyTimedOut &&
                !outcome.firstTokenTimedOut && !outcome.stalled && !outcome.interrupted &&
                isGroupPass(content)
            if (cleanPass) {
                groupRepository.deleteMessage(placeholderId)
                return GroupTurnOutcome("", failed = false, passed = true, messageId = placeholderId, observed = true)
            }
            val hasRichViewStep = outcome.steps.any {
                it.success == true && it.detail?.contains(top.wkbin.taixu.harness.plugins.TAIXU_VIEW_FENCE_OPEN) == true
            }
            val finalText = when {
                outcome.replyTimedOut -> "❌ This round exceeded ${GroupReplyTimeoutPolicy.REPLY_TIMEOUT_MS / 60_000} minutes; stop requested. Execution result pending verification, please check existing Tool results"
                outcome.noExecutionProgress -> "⛔ No effective execution progress for ${limits.stopAfterMs / 1_000}s; this round has stopped. Task blocked; the original owner should verify the original Session and existing artifacts before continuing."
                outcome.firstTokenTimedOut ->
                    "❌ No Model content, reasoning or Tool call received for ${FIRST_TOKEN_TIMEOUT_MS / 1000} seconds; stop requested. Execution result pending verification"
                outcome.stalled -> "❌ No new output for ${FIRST_TOKEN_TIMEOUT_MS / 1000} seconds; stop requested. Execution result pending verification, please check existing artifacts first"
                outcome.failed -> "❌ This round failed, please check the Session error and existing artifacts" + content.takeIf { it.isNotBlank() }?.let { "\nLast output: $it" }.orEmpty()
                outcome.interrupted -> "⏹ This round was interrupted; execution result pending verification" + content.takeIf { it.isNotBlank() }?.let { "\nLast output: $it" }.orEmpty()
                content.isNotBlank() -> content
                hasRichViewStep -> "📊 View card generated"
                latest == null -> "❌ This round produced no reply, please try again later"
                else -> "(No text reply)"
            }
            groupRepository.updateStreamingMessage(placeholderId, finalText, false, outcome.steps, outcome.reasoning)
            awaitSettledPlaceholder(group.id, placeholderId)
            return GroupTurnOutcome(
                text = finalText,
                failed = outcome.replyTimedOut || outcome.firstTokenTimedOut || outcome.stalled || outcome.failed || outcome.interrupted || outcome.noExecutionProgress || (content.isBlank() && !hasRichViewStep),
                uncertain = outcome.replyTimedOut || outcome.firstTokenTimedOut || outcome.stalled || outcome.interrupted,
                messageId = placeholderId,
                blockedReason = finalText.takeIf { outcome.noExecutionProgress },
                nativeTaskId = admittedTaskId,
                observed = true,
            )
        } catch (cancelled: CancellationException) {
            withContext(NonCancellable) {
                if (submissionAttempted) activeSessionId?.let { cancelOwned(it, admittedTaskId) }
                val progress = liveReplies.value[placeholderId]
                groupRepository.updateStreamingMessage(placeholderId, STOPPED_MARKER, false, progress?.steps.orEmpty(), progress?.reasoning)
                withTimeoutOrNull(3_000L) { awaitSettledPlaceholder(group.id, placeholderId) }
            }
            throw cancelled
        } catch (failure: Exception) {
            if (submissionAttempted) activeSessionId?.let { cancelOwned(it, admittedTaskId) }
            admission?.completeExceptionally(failure)
            if (deliveryId != null) groupRepository.finishDelivery(deliveryId,
                if (submissionAttempted) GroupDelivery.UNKNOWN else GroupDelivery.REJECTED,
                if (submissionAttempted) "Group message processing result pending verification, please check the Session log" else "Group message preparation failed; not submitted for execution",
                claimNonce)
            logger.e("[GroupChatDispatcher] Group chat reply failed", failure)
            val text = "❌ Reply failed: ${failure.message}"
            groupRepository.updateStreamingMessage(placeholderId, text, false)
            awaitSettledPlaceholder(group.id, placeholderId)
            return GroupTurnOutcome(text, failed = true, uncertain = submissionAttempted, observed = submissionAttempted)
        } finally {
            val binding = contextBinding
            if (binding != null && activeSessionId != null) freshness?.end(activeSessionId, binding)
            liveReplies.update { it - placeholderId }
            admission?.complete(false)
        }
    }

    suspend fun recoverLateReplies(onLateReply: suspend (GroupLateReply, String) -> Unit) =
        lateReplyWatcher.recover(onLateReply)

    private suspend fun cancelOwned(sessionId: String, taskId: String?) {
        if (taskId != null && taskTracker != null) taskTracker.cancelIfActive(sessionId, taskId)
        else sessionControl.cancel(sessionId)
    }

    private suspend fun awaitSettledPlaceholder(groupId: String, messageId: String) {
        // Keep the live projection until Room emits a settled row, avoiding a blank-frame flash.
        groupRepository.observeMessages(groupId).first { rows -> rows.none { it.id == messageId && it.isStreaming } }
    }

    private companion object {
        const val STOPPED_MARKER = "⏹ Stopped"
        const val FIRST_TOKEN_TIMEOUT_MS = GroupReplyTimeoutPolicy.OUTPUT_WAIT_MS
        const val WORK_GRACE_MS = 15_000L
    }
}
