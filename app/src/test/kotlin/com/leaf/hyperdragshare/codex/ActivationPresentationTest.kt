package com.leaf.hyperdragshare.codex

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ActivationPresentationTest {
    @Test
    fun savedBackTapReportsWhetherThePortalCanUseIt() {
        assertEquals("已保存，下次背部轻敲生效", backTapSavedMessage(true, false))
        assertEquals("已保存，软重启 Android 启用传送门后可用", backTapSavedMessage(true, true))
        assertEquals("已保存，启用传送门并生效后可用", backTapSavedMessage(false, false))
        assertEquals("已保存，启用传送门并生效后可用", backTapSavedMessage(false, true))
        assertEquals("已保存，传送门启用状态未确认", backTapSavedMessage(null, false))
    }
    @Test
    fun homeCardMapsAllFiveActivationStates() {
        val ready = snapshot()
        val cases = listOf(
            ready.copy(root = ActivationEvidence.CHECKING) to ActivationState.CHECKING,
            ready to ActivationState.NORMAL,
            ready.copy(overlayPermission = ActivationEvidence.UNAVAILABLE) to ActivationState.NEEDS_ACTION,
            ready.copy(portalService = ActivationEvidence.UNKNOWN) to ActivationState.UNKNOWN,
            snapshot(ActivationEvidence.NOT_APPLICABLE) to ActivationState.NOT_APPLICABLE,
        )

        cases.forEach { (stateSnapshot, expectedState) ->
            assertEquals(expectedState, activationPresentation(stateSnapshot, false, true, true).overallState)
        }
    }

    @Test fun homeUsesConfirmedBlockersWhileDiagnosticsKeepUnknownEvidence() {
        val uncertain = snapshot(ActivationEvidence.UNKNOWN)
        val active = activationPresentation(uncertain, false, true, true)
        assertEquals(ActivationState.NORMAL, active.homeState)
        assertTrue(active.hasUnknown)
        val disconnected = activationPresentation(uncertain, false, true, true, serviceConnected = false)
        assertEquals(ActivationState.NEEDS_ACTION, disconnected.homeState)
        assertTrue(disconnected.homeSummary.orEmpty().contains("LSPosed"))
        val pending = activationPresentation(uncertain, false, true, true, restartPending = true)
        assertTrue(pending.homeSummary.orEmpty().contains("软重启"))
    }

    @Test
    fun aNewCheckDisplaysCheckingEvenWithAnOlderResult() {
        val presentation = activationPresentation(snapshot(), true, true, true)

        assertEquals(ActivationState.CHECKING, presentation.overallState)
        assertEquals("检查中", presentation.homeTitle)
        assertNull(presentation.homeSummary)
        assertEquals("正在检查", presentation.diagnosticsTitle)
    }

    @Test
    fun featureStatesFollowTheirOwnDependencies() {
        val base = snapshot()
        val portalDependencies = listOf(
            base.copy(injection = ActivationEvidence.UNAVAILABLE),
            base.copy(portalService = ActivationEvidence.UNAVAILABLE),
            base.copy(portalRoot = ActivationEvidence.UNAVAILABLE),
            base.copy(rootInput = ActivationEvidence.UNAVAILABLE),
        )
        portalDependencies.forEach { changed ->
            assertEquals(ActivationState.NEEDS_ACTION, changed.portalFeature)
            assertEquals(ActivationState.NEEDS_ACTION, changed.pressFeature)
        }

        val readerUnavailable = base.copy(pressReader = ActivationEvidence.UNAVAILABLE)
        assertEquals(ActivationState.NORMAL, readerUnavailable.portalFeature)
        assertEquals(ActivationState.NEEDS_ACTION, readerUnavailable.pressFeature)

        val rootUnavailable = base.copy(root = ActivationEvidence.UNAVAILABLE)
        val overlayUnavailable = base.copy(overlayPermission = ActivationEvidence.UNAVAILABLE)
        assertEquals(ActivationState.NORMAL, rootUnavailable.portalFeature)
        assertEquals(ActivationState.NORMAL, rootUnavailable.pressFeature)
        assertEquals(ActivationState.NORMAL, overlayUnavailable.portalFeature)
        assertEquals(ActivationState.NORMAL, overlayUnavailable.pressFeature)

        val disabledReader = base.copy(
            thumbTriggerEnabled = false,
            pressReader = ActivationEvidence.UNAVAILABLE,
        )
        assertEquals(ActivationState.NORMAL, disabledReader.pressFeature)
    }

    @Test
    fun unknownEvidenceStaysUnknownAndDoesNotBecomeMissingPermissionOrReload() {
        val presentation = activationPresentation(
            snapshot().copy(rootInput = ActivationEvidence.UNKNOWN),
            checking = false,
            portalInstalled = true,
            aicrInstalled = true,
        )

        assertEquals(ActivationState.UNKNOWN, presentation.overallState)
        assertEquals("正常运行", presentation.homeTitle)
        assertNull(presentation.homeSummary)
        assertTrue(presentation.hasUnknown)
        assertFalse(presentation.portalNeedsReload)
        assertEquals(listOf("已授权", "已授权"), presentation.rootRows.map { it.second })
        assertTrue(presentation.missingPermissions.isEmpty())
        assertTrue(presentation.missingSoftware.isEmpty())
        assertEquals("部分状态暂时无法确认", presentation.diagnosticsTitle)
    }

    @Test
    fun namesOnlyTheAppWhoseRootNeedsCheckingAndKeepsOtherPermissionActions() {
        val ready = snapshot()
        val portal = activationPresentation(ready.copy(portalRoot = ActivationEvidence.UNKNOWN,
            overlayPermission = ActivationEvidence.UNAVAILABLE), false, true, true)
        assertEquals("需要处理", portal.homeTitle)
        assertTrue(portal.homeSummary.orEmpty().contains("悬浮窗"))
        assertFalse(portal.homeSummary.orEmpty().contains("Root"))
        assertEquals("已授权", portal.rootRows.toMap()["MMGG"])
        assertTrue(portal.rootRows.toMap().getValue("小米传送门").contains("未确认"))
        assertEquals(listOf("悬浮窗"), portal.missingPermissions)

        val module = activationPresentation(ready.copy(root = ActivationEvidence.UNAVAILABLE), false, true, true)
        assertTrue(module.homeSummary.orEmpty().contains("MMGG"))
        assertFalse(module.homeSummary.orEmpty().contains("小米传送门"))
        assertEquals("已授权", module.rootRows.toMap()["小米传送门"])
        assertTrue(module.rootRows.toMap().getValue("MMGG").contains("不可用"))
        assertNull(activationPresentation(ready, false, true, true).homeSummary)
    }

    @Test
    fun portalDaemonFailureExplainsConnectionInsteadOfRequestingAuthorization() {
        for (exit in listOf(133, 13)) {
            val failed = snapshot().copy(
                portalRoot = ActivationEvidence.UNKNOWN,
                rootInput = ActivationEvidence.UNAVAILABLE,
                rootInputError = "触摸设备探测退出码=$exit：Cannot connect to daemon: Permission denied (os error 13)",
            )
            val presentation = activationPresentation(failed, false, true, true)
            assertEquals("已授权", presentation.rootRows.toMap()["MMGG"])
            assertEquals("小米传送门连不上 Root 守护进程", presentation.homeSummary)
            assertEquals("连不上 Root 守护进程", presentation.rootRows.toMap()["小米传送门"])
            assertFalse(presentation.portalNeedsReload)

            val recovered = activationPresentation(failed.copy(
                portalRoot = ActivationEvidence.READY,
                rootInput = ActivationEvidence.READY,
                rootInputError = "",
            ), false, true, true)
            assertEquals("已授权", recovered.rootRows.toMap()["小米传送门"])
            assertEquals(ActivationState.NORMAL, recovered.overallState)
        }
    }

    @Test
    fun permissionErrorFromInputDeviceDoesNotImplyDaemonFailure() {
        val presentation = activationPresentation(snapshot().copy(
            portalRoot = ActivationEvidence.UNKNOWN,
            rootInput = ActivationEvidence.UNAVAILABLE,
            rootInputError = "getevent 退出码=13：could not open /dev/input/event4: Permission denied",
        ), false, true, true)
        assertEquals("需要处理", presentation.homeTitle)
        assertTrue(presentation.portalNeedsReload)
    }

    @Test
    fun twoUnconfirmedRootsExplainSeparateGrantsAndCheckingClearsOldWarnings() {
        val both = snapshot().copy(root = ActivationEvidence.UNKNOWN, portalRoot = ActivationEvidence.UNKNOWN)
        val result = activationPresentation(both, false, true, true)
        assertEquals("正常运行", result.homeTitle)
        assertNull(result.homeSummary)
        assertTrue(result.rootRows.all { (_, value) -> value.contains("未确认") })
        val checking = activationPresentation(both, true, true, true)
        assertNull(checking.homeSummary)
        assertTrue(checking.rootRows.all { (_, value) -> value == "正在检查" })
        val waitingForResult = activationPresentation(snapshot().copy(root = ActivationEvidence.CHECKING),
            false, true, true)
        assertEquals("正在检查", waitingForResult.diagnosticsTitle)
    }

    @Test
    fun waitingForPortalProbeKeepsTheKnownModuleGrantAndSuppressesRootWarnings() {
        val presentation = activationPresentation(snapshot().copy(portalRoot = ActivationEvidence.CHECKING),
            false, true, true)
        assertEquals("已授权", presentation.rootRows.toMap()["MMGG"])
        assertEquals("正在检查", presentation.rootRows.toMap()["小米传送门"])
        assertNull(presentation.homeSummary)
        assertEquals(ActivationState.CHECKING, presentation.overallState)
    }

    @Test
    fun pendingEnableExplainsRestartWithoutSuggestingScopeOrReloadAndPendingDisablePreservesKnownGrants() {
        val pendingEnable = activationPresentation(snapshot().copy(portalEnabled = false,
            pendingPortalEnabled = true, injection = ActivationEvidence.NOT_APPLICABLE,
            portalRoot = ActivationEvidence.NOT_APPLICABLE), false, true, true)
        assertEquals("需要处理", pendingEnable.homeTitle)
        assertTrue(pendingEnable.homeSummary.orEmpty().contains("软重启 Android 后启用"))
        assertEquals(listOf("MMGG" to "已授权"), pendingEnable.rootRows)
        assertFalse(pendingEnable.portalNeedsReload)

        val pendingDisable = activationPresentation(snapshot().copy(pendingPortalEnabled = false),
            false, true, true)
        assertTrue(pendingDisable.pendingPortalSummary.orEmpty().contains("软重启 Android 后关闭"))
        assertEquals("已授权", pendingDisable.rootRows.toMap()["小米传送门"])
        assertFalse(pendingDisable.portalNeedsReload)
    }

    @Test
    fun actionSummariesNameTheReloadOrRestartScope() {
        val ready = snapshot()
        val injectionFailure = activationPresentation(
            ready.copy(injection = ActivationEvidence.UNAVAILABLE), false, true, true,
        )
        assertTrue(injectionFailure.homeSummary.orEmpty().contains("重载小米传送门与 AI 引擎"))

        val pendingEnable = activationPresentation(ready.copy(
            portalEnabled = false,
            pendingPortalEnabled = true,
            injection = ActivationEvidence.NOT_APPLICABLE,
            portalRoot = ActivationEvidence.NOT_APPLICABLE,
        ), false, true, true)
        assertTrue(pendingEnable.homeSummary.orEmpty().contains("软重启 Android"))
    }

    @Test
    fun unconnectedMissingAndDisabledPortalHaveDifferentGuidance() {
        val disconnected = snapshot().copy(injection = ActivationEvidence.UNKNOWN,
            portalService = ActivationEvidence.UNKNOWN, portalRoot = ActivationEvidence.UNKNOWN)
        val waiting = activationPresentation(disconnected, false, true, true)
        assertTrue(waiting.rootRows.toMap().getValue("小米传送门").contains("作用域"))
        assertFalse(waiting.rootRows.toMap().getValue("小米传送门").contains("拒绝"))
        val firstRun = activationPresentation(disconnected.copy(root = ActivationEvidence.UNKNOWN),
            false, null, null)
        assertNull(firstRun.homeSummary)
        val absent = activationPresentation(disconnected, false, false, true)
        assertTrue(absent.rootRows.toMap().getValue("小米传送门").contains("未安装"))
        assertTrue(absent.missingSoftware.any { it.first == "小米传送门" })

        val unbound = activationPresentation(disconnected.copy(portalEnabled = null),
            false, true, true)
        assertTrue(unbound.rootRows.toMap().getValue("小米传送门").contains("等待 LSPosed"))
        assertNull(unbound.homeSummary)

        val disabled = activationPresentation(snapshot().copy(portalEnabled = false,
            portalRoot = ActivationEvidence.NOT_APPLICABLE), false, false, true)
        assertEquals(listOf("MMGG"), disabled.rootRows.map { it.first })
        assertTrue(disabled.missingSoftware.isEmpty())
        assertNull(disabled.homeSummary)
    }

    private fun snapshot(evidence: ActivationEvidence = ActivationEvidence.READY) = ActivationSnapshot(
        root = evidence,
        injection = evidence,
        portalService = evidence,
        portalRoot = evidence,
        rootInput = evidence,
        pressReader = evidence,
        overlayPermission = evidence,
        thumbTriggerEnabled = true,
        copyDirectEnabled = false,
        rootInputError = "",
        pressReaderError = "",
    )

    @Test fun pressMetricRespectsUnknownEvidenceAndDisabledModules() {
        assertEquals("待确认", pressStatus(snapshot().copy(injection = ActivationEvidence.UNKNOWN), false))
        assertEquals("待确认", pressStatus(snapshot().copy(portalEnabled = null), false))
        assertEquals("未开启", pressStatus(snapshot().copy(thumbTriggerEnabled = false), false))
        assertEquals("检查中", pressStatus(snapshot(), true))
        assertEquals("可用", pressStatus(snapshot(), false))
    }

    @Test fun diagnosticSummaryNamesKnownInputFailureWithoutGuessingUnknownAuthorization() {
        val failed = snapshot().copy(rootInput = ActivationEvidence.UNAVAILABLE)
        val unknown = snapshot().copy(rootInput = ActivationEvidence.UNKNOWN)
        assertTrue(diagnosticImpact(failed, activationPresentation(failed, false, true, true))!!.contains("触摸输入不可用"))
        assertTrue(diagnosticImpact(unknown, activationPresentation(unknown, false, true, true))!!.contains("待确认"))
    }
}
