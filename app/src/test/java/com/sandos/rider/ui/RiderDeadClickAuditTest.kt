package com.sandos.rider.ui

import android.app.Application
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeRight
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.AppNotIdleException
import androidx.test.espresso.IdlingPolicies
import com.sandos.rider.AndroidPlatform
import com.sandos.rider.data.api.OrderStatus
import com.sandos.rider.domain.DoorstepUpiPhase
import com.sandos.rider.domain.DoorstepUpiState
import com.sandos.rider.i18n.Lang
import com.sandos.rider.i18n.RiderStrings
import com.sandos.rider.i18n.S
import com.sandos.rider.ui.components.RiderTestTags
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.concurrent.TimeUnit

/**
 * Dead-click audit: on every screen, sheet and delivery stage, each enabled tappable is clicked on a freshly
 * composed UI and must do *something*: dispatch a [RiderAction], start an activity (dialer, maps, UPI, camera,
 * share), copy to the clipboard, or visibly change the screen (open a sheet, toggle, expand, switch tabs).
 * A swipe across every slide-to-confirm bar must dispatch its action.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w420dp-h960dp-xhdpi")
class RiderDeadClickAuditTest {

    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val viewport = Viewport("audit-412x915-EN", 412, 915, 1.0f, Lang.EN)
    private val actions = mutableListOf<RiderAction>()
    private var slidesSwiped = 0
    private val permissionAsks = mutableListOf<com.sandos.rider.ui.screens.PermissionKind>()
    private val problems = mutableListOf<String>()
    private var generation by mutableIntStateOf(0)
    private var state by mutableStateOf(RiderUiState())
    private val app: Application get() = ApplicationProvider.getApplicationContext()

    @Before
    fun setUp() {
        // A Material dialog with a text field never reports idle under Robolectric: fail fast instead of 60 s.
        IdlingPolicies.setMasterPolicyTimeout(5, TimeUnit.SECONDS)
        AndroidPlatform.init(app)
        rule.setContent {
            AuditViewport(viewport) {
                key(generation) {
                    SharedRiderApp(
                        state = state,
                        onAction = { actions += it },
                        // The platform root asks Android / iOS for the permission; recorded here as an action.
                        onFixPermission = { kind -> actions += RiderAction.RefreshLocation.also { permissionAsks += kind } },
                    )
                }
            }
        }
    }

    // ------------------------------------------------------------ screens

    @Test
    fun login_otp_serverSettings_demo() {
        audit("Login", RiderUiState(settingsLoaded = true, serverUrl = "https://api.example.test"))
        audit(
            "OTP",
            RiderUiState(
                settingsLoaded = true,
                serverUrl = "https://api.example.test",
                auth = AuthUiState(otpSent = true, phone = "9000000002", devOtp = "123456"),
            ),
        )
        finish()
    }

    @Test
    fun home_onlineOffline_withOffersAndOfferSheet() {
        audit("Home online", AuditFixtures.homeState(Lang.EN))
        audit("Home offline", AuditFixtures.homeState(Lang.EN, online = false))
        val home = AuditFixtures.homeState(Lang.EN)
        audit("Offer sheet", home.copy(incomingOffer = home.available.first(), offerSecondsLeft = 24))
        finish()
    }

    @Test
    fun activeDelivery_everyStage_simulatorOnAndOff() {
        for (status in listOf(OrderStatus.ASSIGNED, OrderStatus.AT_KITCHEN, OrderStatus.PICKED_UP, OrderStatus.ARRIVED_AT_DROP)) {
            for (sim in listOf(false, true)) {
                audit("Active $status sim=$sim", AuditFixtures.activeState(status, Lang.EN, simulator = sim))
            }
        }
        audit("Active rain/glove", AuditFixtures.activeState(OrderStatus.PICKED_UP, Lang.EN, rainGlove = true))
        check(slidesSwiped >= 5) { "only $slidesSwiped slide-to-confirm bars were exercised" }
        finish()
    }

    @Test
    fun doorstep_pinSheet_upiQr_photoProof() {
        val arrived = AuditFixtures.activeState(OrderStatus.ARRIVED_AT_DROP, Lang.EN)
        audit("PIN sheet (COD)", arrived.copy(showPinSheet = true))
        audit("PIN sheet (prepaid)", AuditFixtures.activeState(OrderStatus.ARRIVED_AT_DROP, Lang.EN, cod = false).copy(showPinSheet = true))
        val order = arrived.activeOrder!!
        audit(
            "UPI QR",
            arrived.copy(
                doorstepUpi = DoorstepUpiState(
                    orderId = order.id,
                    phase = DoorstepUpiPhase.LIVE_QR,
                    amountPaise = order.codAmount * 100L,
                    upiUri = "upi://pay?pa=sandos@upi&am=1245.00",
                    qrId = "qr_1",
                    provider = "razorpay",
                ),
            ),
        )
        finish()
    }

    @Test
    fun cashVault_earnings_profile() {
        val home = AuditFixtures.homeState(Lang.EN)
        audit("Cash Vault", home) { openTab(S.TAB_CASH) }
        audit("Earnings", home) { openTab(S.TAB_EARNINGS) }
        audit("Profile", home.copy(devRouteSimulator = true)) { openTab(S.TAB_PROFILE) }
        finish()
    }

    // ------------------------------------------------------------ engine

    private fun openTab(tab: S) {
        rule.onNodeWithContentDescription(RiderStrings.get(Lang.EN, tab), useUnmergedTree = true).performClick()
        rule.waitForIdle()
    }

    private fun finish() {
        if (problems.isNotEmpty()) fail(problems.joinToString("\n", prefix = "${problems.size} dead click(s):\n"))
    }

    /** Re-composes the screen from scratch: every remembered sheet, toggle and scroll position is reset. */
    private fun reset(target: RiderUiState, prelude: () -> Unit) {
        state = target
        generation++
        rule.waitForIdle()
        prelude()
        actions.clear()
        drainStartedActivities()
    }

    private fun audit(where: String, target: RiderUiState, prelude: () -> Unit = {}) {
        reset(target, prelude)
        val targets = clickables().map { it.first }
        check(targets.isNotEmpty()) { "$where: no tappable controls rendered" }

        targets.forEachIndexed { index, signature ->
            reset(target, prelude)
            val node = clickables().firstOrNull { it.first == signature }?.second
            if (node == null) {
                problems += "$where: control '$signature' disappeared on a fresh render"
                return@forEachIndexed
            }
            val interaction = rule.onNode(SemanticsMatcher("node ${node.id}") { it.id == node.id })
            bringIntoView(node.id)
            println("CLICK $where :: $signature")
            val before = snapshot()
            val clipBefore = clipboardText()
            interaction.performClick()
            val settled = runCatching {
                rule.mainClock.advanceTimeBy(600)
                rule.waitForIdle()
            }
            // The only UI that never settles under Robolectric is a text-input dialog that just opened: an effect.
            val openedBusyDialog = settled.exceptionOrNull() is AppNotIdleException
            if (settled.isFailure && !openedBusyDialog) throw settled.exceptionOrNull()!!
            val effect = openedBusyDialog || actions.isNotEmpty() || drainStartedActivities() > 0 ||
                clipboardText() != clipBefore || snapshot() != before
            check(effect) { "$where: tapping '$signature' (#$index) does nothing" }
        }

        // Every slide-to-confirm bar dispatches its action on a full swipe.
        reset(target, prelude)
        val slides = rule.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.TestTag, RiderTestTags.SLIDE_BAR), useUnmergedTree = true)
            .fetchSemanticsNodes()
            .filter { it.config.getOrNull(SemanticsProperties.Disabled) == null }
        slides.forEachIndexed { i, slide ->
            reset(target, prelude)
            val label = slide.label()
            val interaction = rule.onNode(
                SemanticsMatcher("slide $label") { it.config.getOrNull(SemanticsProperties.TestTag) == RiderTestTags.SLIDE_BAR && it.label() == label },
                useUnmergedTree = true,
            )
            bringIntoView(interaction.fetchSemanticsNode().id, useUnmergedTree = true)
            interaction.performTouchInput { swipeRight(startX = left + 8f, endX = right - 2f, durationMillis = 600) }
            rule.mainClock.advanceTimeBy(1_000)
            rule.waitForIdle()
            check(actions.isNotEmpty()) { "$where: swiping slide bar '$label' (#$i) dispatches nothing" }
            slidesSwiped++
        }
    }

    private fun check(ok: Boolean, what: () -> String) {
        if (!ok) problems += what()
    }

    /**
     * Scrolls every scrollable ancestor (outermost first) until the node is fully inside each viewport. Compose's
     * performScrollTo only moves the nearest scroller, which leaves a chip row inside a scrolling sheet hidden.
     */
    private fun bringIntoView(id: Int, useUnmergedTree: Boolean = false) {
        repeat(3) {
            val node = rule.onNode(SemanticsMatcher("node $id") { it.id == id }, useUnmergedTree).fetchSemanticsNode()
            val scrollers = generateSequence(node.parent) { it.parent }
                .filter { it.config.getOrNull(SemanticsActions.ScrollBy) != null }
                .toList()
                .asReversed()
            if (scrollers.isEmpty()) return
            for (scroller in scrollers) {
                val current = rule.onNode(SemanticsMatcher("node $id") { it.id == id }, useUnmergedTree).fetchSemanticsNode()
                val viewport = scroller.boundsInRoot
                val pos = current.positionInRoot
                val vertical = scroller.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange) != null
                val horizontal = scroller.config.getOrNull(SemanticsProperties.HorizontalScrollAxisRange) != null
                val dy = when {
                    !vertical -> 0f
                    pos.y < viewport.top -> pos.y - viewport.top - 8f
                    pos.y + current.size.height > viewport.bottom -> pos.y + current.size.height - viewport.bottom + 8f
                    else -> 0f
                }
                val dx = when {
                    !horizontal -> 0f
                    pos.x < viewport.left -> pos.x - viewport.left - 8f
                    pos.x + current.size.width > viewport.right -> pos.x + current.size.width - viewport.right + 8f
                    else -> 0f
                }
                if (dx != 0f || dy != 0f) {
                    rule.runOnIdle { scroller.config[SemanticsActions.ScrollBy].action?.invoke(dx, dy) }
                    rule.waitForIdle()
                }
            }
        }
    }

    /** Enabled tappables of the merged (accessibility) tree, as stable "label#occurrence" signatures. */
    private fun clickables(): List<Pair<String, SemanticsNode>> {
        val nodes = mutableListOf<SemanticsNode>()
        rule.onAllNodes(isRoot()).fetchSemanticsNodes().forEach { root ->
            root.forEachDescendant { n ->
                // A tab or segment that is already selected is expected to do nothing when tapped again.
                if (n.config.getOrNull(SemanticsActions.OnClick) != null &&
                    n.config.getOrNull(SemanticsProperties.Disabled) == null &&
                    n.config.getOrNull(SemanticsProperties.Selected) != true
                ) {
                    nodes += n
                }
            }
        }
        val seen = mutableMapOf<String, Int>()
        return nodes.map { n ->
            val label = n.label()
            val k = seen.merge(label, 1, Int::plus)!!
            "$label#$k" to n
        }
    }

    /** What a rider can see or hear: labels, states, positions and the tab selection of every node. */
    private fun snapshot(): String = buildString {
        rule.onAllNodes(isRoot()).fetchSemanticsNodes().forEach { root ->
            append("root\n")
            root.forEachDescendant { n ->
                val r = n.boundsInRoot
                append(n.label()).append('|')
                append(n.config.getOrNull(SemanticsProperties.ToggleableState)).append('|')
                append(n.config.getOrNull(SemanticsProperties.Selected)).append('|')
                append(n.config.getOrNull(SemanticsProperties.Focused)).append('|')
                append(n.config.getOrNull(SemanticsProperties.EditableText)).append('|')
                append(n.config.getOrNull(SemanticsProperties.StateDescription)).append('|')
                append(r.left.toInt()).append(',').append(r.top.toInt()).append(',')
                append(r.right.toInt()).append(',').append(r.bottom.toInt()).append('\n')
            }
        }
    }

    private fun clipboardText(): String? =
        (app.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).primaryClip?.getItemAt(0)?.text?.toString()

    /** Number of activities started since the last call (application- and activity-level), consumed. */
    private fun drainStartedActivities(): Int {
        var n = 0
        val shadowApp = shadowOf(app)
        while (shadowApp.nextStartedActivity != null) n++
        val shadowActivity = shadowOf(rule.activity)
        while (shadowActivity.nextStartedActivity != null) n++
        while (shadowActivity.nextStartedActivityForResult != null) n++
        return n
    }
}
