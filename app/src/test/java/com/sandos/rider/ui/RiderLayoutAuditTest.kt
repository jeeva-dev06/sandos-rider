package com.sandos.rider.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.sandos.rider.data.api.OrderStatus
import com.sandos.rider.i18n.RiderStrings
import com.sandos.rider.i18n.S
import com.sandos.rider.ui.components.RiderTestTags
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Automated layout / overlap / clipping audit of every rider screen, without an emulator: each screen is laid out
 * at 360x640 and 412x915 dp, at font scale 1.0 and 1.3, in English and Tamil, and the bounds of its floating
 * controls, sticky docks and bottom navigation are checked against each other.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w420dp-h960dp-xhdpi")
class RiderLayoutAuditTest(private val viewport: Viewport) {

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun viewports(): List<Array<Any>> = AUDIT_VIEWPORTS.map { arrayOf<Any>(it) }

        private val ACTIVE_STAGES = listOf(
            OrderStatus.ASSIGNED,
            OrderStatus.AT_KITCHEN,
            OrderStatus.PICKED_UP,
            OrderStatus.ARRIVED_AT_DROP,
        )
    }

    @get:Rule val rule = createComposeRule()

    private val density: Float get() = rule.density.density
    private val screen: Rect get() = Rect(0f, 0f, viewport.widthDp.toFloat(), viewport.heightDp.toFloat())
    private val problems = mutableListOf<String>()

    private fun check(ok: Boolean, what: () -> String) {
        if (!ok) problems += "[$viewport] ${what()}"
    }

    private fun failOnProblems() {
        if (problems.isNotEmpty()) fail(problems.joinToString("\n", prefix = "${problems.size} layout defect(s):\n"))
    }

    private fun rect(tag: String): Rect = rule.onNodeWithTag(tag, useUnmergedTree = true).dpRect(density)

    private fun present(tag: String): Boolean =
        rule.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    // ------------------------------------------------------------ Active Delivery

    @Test
    fun activeDelivery_floatingControlsDockAndTabsNeverCollide_simulatorOnAndOff() {
        var state by mutableStateOf(AuditFixtures.activeState(OrderStatus.ASSIGNED, viewport.lang))
        rule.setContent { AuditViewport(viewport) { SharedRiderApp(state = state, onAction = {}) } }

        for (status in ACTIVE_STAGES) for (sim in listOf(false, true)) for (rain in listOf(false, true)) {
            state = AuditFixtures.activeState(status, viewport.lang, simulator = sim, rainGlove = rain)
            rule.waitForIdle()
            // The simulator drives the two riding legs; at the doorstep there is nothing to simulate.
            val simLeg = sim && status != OrderStatus.ARRIVED_AT_DROP
            auditActive("$status sim=${if (sim) "ON" else "OFF"} rainGlove=$rain", simLeg)
        }
        failOnProblems()
    }

    private fun auditActive(stage: String, sim: Boolean) {
        val hud = rect(RiderTestTags.HUD_PILL)
        val sos = rect(RiderTestTags.SOS_SHIELD)
        val nav = rect(RiderTestTags.NAVIGATE)
        val recenter = rect(RiderTestTags.RECENTER)
        val sheet = rect(RiderTestTags.SHEET)
        val handle = rect(RiderTestTags.SHEET_HANDLE)
        val dock = rect(RiderTestTags.ACTION_DOCK)
        val bottomNav = rect(RiderTestTags.BOTTOM_NAV)

        // Top-left HUD pill vs SOS shield vs status bar.
        check(!hud.overlaps(sos)) { "$stage: HUD pill ${hud.fmt()} overlaps SOS shield ${sos.fmt()}" }
        check(hud.top >= 8f && sos.top >= 8f) { "$stage: HUD ${hud.fmt()} / SOS ${sos.fmt()} touch the status bar edge" }
        check(hud.within(screen) && sos.within(screen)) { "$stage: HUD ${hud.fmt()} or SOS ${sos.fmt()} clipped by the screen" }

        // Map controls sit fully above the cockpit sheet and apart from each other.
        check(nav.bottom <= sheet.top - 8f) { "$stage: Navigate ${nav.fmt()} runs into the sheet (top ${sheet.top})" }
        check(recenter.bottom <= sheet.top - 8f) { "$stage: Recenter ${recenter.fmt()} runs into the sheet (top ${sheet.top})" }
        check(!nav.overlaps(recenter)) { "$stage: Navigate ${nav.fmt()} overlaps Recenter ${recenter.fmt()}" }
        check(nav.within(screen) && recenter.within(screen)) { "$stage: Navigate/Recenter clipped by the screen" }
        check(nav.top >= sos.bottom && recenter.top >= hud.bottom) { "$stage: map controls collide with the HUD row" }

        // Dev simulator bar.
        if (sim) {
            check(present(RiderTestTags.SIM_BAR)) { "$stage: simulator bar missing while the toggle is ON" }
            if (present(RiderTestTags.SIM_BAR)) {
                val bar = rect(RiderTestTags.SIM_BAR)
                for ((name, other) in listOf("HUD pill" to hud, "SOS" to sos, "Navigate" to nav, "Recenter" to recenter, "sheet handle" to handle, "sheet" to sheet)) {
                    check(!bar.overlaps(other)) { "$stage: simulator bar ${bar.fmt()} overlaps $name ${other.fmt()}" }
                }
                check(bar.within(screen)) { "$stage: simulator bar ${bar.fmt()} is clipped by the screen" }
                // Only the top controls move down under a status bar: keep room for one.
                check(bar.bottom + STATUS_BAR_ALLOWANCE_DP <= minOf(nav.top, recenter.top)) {
                    "$stage: simulator bar ${bar.fmt()} leaves no status-bar room above Navigate ${nav.fmt()} / Recenter ${recenter.fmt()}"
                }
                // Every control chip shows its whole label (the "Test GPS" badge is allowed to give way first).
                rule.onNodeWithTag(RiderTestTags.SIM_BAR, useUnmergedTree = true).fetchSemanticsNode().forEachDescendant { n ->
                    if (n.config.getOrNull(SemanticsActions.OnClick) == null) return@forEachDescendant
                    n.textLayout()?.let { t ->
                        check(t.fitsOnOneLine() && n.notClippedHorizontally()) { "$stage: simulator chip '${n.label()}' wraps or clips" }
                    }
                    check(n.dpRect(density).within(screen)) { "$stage: simulator chip '${n.label()}' is off screen" }
                }
            }
        } else {
            check(!present(RiderTestTags.SIM_BAR)) { "$stage: simulator bar shown while the toggle is OFF" }
        }

        // Sheet, handle, sticky dock and bottom navigation.
        check(handle.within(sheet)) { "$stage: sheet handle ${handle.fmt()} is outside the sheet ${sheet.fmt()}" }
        check(dock.within(screen)) { "$stage: action dock ${dock.fmt()} clipped by the screen" }
        check(dock.bottom <= bottomNav.top + 0.5f) { "$stage: action dock ${dock.fmt()} runs under the bottom nav ${bottomNav.fmt()}" }
        check(bottomNav.bottom <= screen.bottom + 0.5f && bottomNav.within(screen)) { "$stage: bottom nav ${bottomNav.fmt()} clipped" }
        if (present(RiderTestTags.SLIDE_BAR)) {
            val slide = rect(RiderTestTags.SLIDE_BAR)
            check(slide.within(dock)) { "$stage: slide bar ${slide.fmt()} spills out of the dock ${dock.fmt()}" }
        }

        // The pre-order token never wraps and never leaves the screen.
        rule.onAllNodesWithTag(RiderTestTags.ORDER_TOKEN, useUnmergedTree = true).fetchSemanticsNodes().forEach { n ->
            val t = n.textLayout()
            check(t != null && t.fitsOnOneLine() && n.notClippedHorizontally()) { "$stage: token '${n.label()}' wraps or clips" }
            check(n.dpRect(density).right <= screen.right + 0.5f) { "$stage: token '${n.label()}' runs off the screen" }
        }

        auditKindBadges(stage)

        // Body controls are clipped by the scroll area, never drawn under the dock.
        for (tag in listOf(RiderTestTags.CALL_CUSTOMER, RiderTestTags.QUICK_COMM)) {
            if (present(tag)) {
                val r = rect(tag)
                check(!r.overlaps(dock)) { "$stage: $tag ${r.fmt()} is drawn under the action dock ${dock.fmt()}" }
                check(r.left >= -0.5f && r.right <= screen.right + 0.5f) { "$stage: $tag ${r.fmt()} is wider than the screen" }
            }
        }

        auditTabs(stage)
        auditGeneric(stage)
    }

    /** Every order-kind badge ("Pre-order · Tomorrow 12:30 PM", Tamil included) is one whole line on screen. */
    private fun auditKindBadges(stage: String) {
        val screenRight = rule.onRoot().fetchSemanticsNode().dpRect(density).right
        rule.onAllNodesWithTag(RiderTestTags.ORDER_KIND_BADGE, useUnmergedTree = true).fetchSemanticsNodes().forEach { badge ->
            val texts = mutableListOf<SemanticsNode>()
            fun walk(n: SemanticsNode) {
                if (n.textLayout() != null) texts += n
                n.children.forEach(::walk)
            }
            walk(badge)
            check(texts.isNotEmpty()) { "$stage: kind badge has no text" }
            texts.forEach { n ->
                val t = n.textLayout()!!
                check(t.fitsOnOneLine() && n.notClippedHorizontally()) {
                    "$stage: kind badge '${n.label()}' wraps or clips (text ${t.multiParagraph.maxIntrinsicWidth}px in ${t.size})"
                }
            }
            val r = badge.dpRect(density)
            check(r.isEmpty || r.right <= screenRight + 0.5f) { "$stage: kind badge '${badge.label()}' ${r.fmt()} runs off the screen" }
        }
    }

    // ------------------------------------------------------------ Other screens

    @Test
    fun homeCashEarningsProfile_andOfferSheet_haveNoCollisionsOrClipping() {
        var state by mutableStateOf(AuditFixtures.homeState(viewport.lang))
        rule.setContent { AuditViewport(viewport) { SharedRiderApp(state = state, onAction = {}) } }
        rule.waitForIdle()
        auditTabs("Home")
        auditGeneric("Home")
        rule.onAllNodesWithTag(RiderTestTags.ORDER_TOKEN, useUnmergedTree = true).fetchSemanticsNodes().forEach { n ->
            val t = n.textLayout()
            check(t != null && t.fitsOnOneLine() && n.notClippedHorizontally()) {
                "Home: token '${n.label()}' wraps or clips (box ${n.dpRect(density).fmt()}, text ${t?.multiParagraph?.maxIntrinsicWidth}px in ${t?.size})"
            }
        }
        check(present(RiderTestTags.ORDER_KIND_BADGE)) { "Home: the pre-order offer shows no Scheduled / Pre-order badge" }
        auditKindBadges("Home")

        for (tab in listOf(S.TAB_CASH, S.TAB_EARNINGS, S.TAB_PROFILE, S.TAB_HOME)) {
            rule.onNodeWithContentDescription(RiderStrings.get(viewport.lang, tab), useUnmergedTree = true).performClick()
            rule.waitForIdle()
            auditTabs(tab.name)
            auditGeneric(tab.name)
        }

        state = AuditFixtures.homeState(viewport.lang).let {
            it.copy(incomingOffer = it.available.first(), offerSecondsLeft = 24, available = it.available.drop(1))
        }
        rule.waitForIdle()
        auditGeneric("Offer sheet")
        check(present(RiderTestTags.SLIDE_BAR) || present(RiderTestTags.ORDER_KIND_BADGE)) { "Offer sheet: not rendered" }
        check(present(RiderTestTags.ORDER_KIND_BADGE)) { "Offer sheet: pre-order offer has no badge" }
        auditKindBadges("Offer sheet")
        failOnProblems()
    }

    // ------------------------------------------------------------ shared checks

    /** Bottom navigation tabs are inside the bar, side by side, and their labels fit on one line. */
    private fun auditTabs(where: String) {
        val bar = rect(RiderTestTags.BOTTOM_NAV)
        val barNode = rule.onNodeWithTag(RiderTestTags.BOTTOM_NAV, useUnmergedTree = true).fetchSemanticsNode()
        val tabs = mutableListOf<SemanticsNode>()
        barNode.forEachDescendant { n -> if (n.config.getOrNull(SemanticsProperties.Role) == Role.Tab) tabs += n }
        check(tabs.size == 5) { "$where: expected 5 bottom tabs, found ${tabs.size}" }
        val rects = tabs.map { it.dpRect(density) }
        rects.forEachIndexed { i, r ->
            check(r.within(bar)) { "$where: tab $i ${r.fmt()} is outside the bottom bar ${bar.fmt()}" }
            for (j in i + 1 until rects.size) {
                check(!r.overlaps(rects[j])) { "$where: tabs $i and $j overlap" }
            }
        }
        tabs.forEach { tab ->
            tab.forEachDescendant { n ->
                n.textLayout()?.let { t ->
                    check(t.fitsOnOneLine()) {
                        "$where: tab label '${n.label()}' wraps or is cut (${t.layoutInput.style.fontSize}, " +
                            "text ${t.multiParagraph.maxIntrinsicWidth}px in ${t.size}, ${t.layoutInput.constraints})"
                    }
                }
            }
        }
    }

    /**
     * Every enabled clickable is on screen horizontally (outside horizontal scrollers) and no two of them in the
     * same window overlap unless one contains the other. Walks the merged tree, the one TalkBack and touch
     * exploration see, so content hidden behind a full-screen sheet (clearAndSetSemantics) is left out.
     */
    private fun auditGeneric(where: String) {
        val roots = rule.onAllNodes(isRoot(), useUnmergedTree = false).fetchSemanticsNodes()
        for (root in roots) {
            val clickables = mutableListOf<SemanticsNode>()
            root.forEachDescendant { n ->
                val r = n.dpRect(density)
                if (r.width <= 0.5f || r.height <= 0.5f) return@forEachDescendant
                if (!n.insideHorizontalScroller()) {
                    check(r.left >= -0.5f && r.right <= screen.right + 0.5f) { "$where: '${n.label()}' ${r.fmt()} is cut off at the screen edge" }
                }
                val clickable = n.config.getOrNull(SemanticsActions.OnClick) != null &&
                    n.config.getOrNull(SemanticsProperties.Disabled) == null
                if (clickable) clickables += n
            }
            for (i in clickables.indices) for (j in i + 1 until clickables.size) {
                val a = clickables[i]
                val b = clickables[j]
                if (a.isAncestorOf(b) || b.isAncestorOf(a)) continue
                val area = a.dpRect(density).overlapArea(b.dpRect(density))
                check(area <= 4f) { "$where: tappable '${a.label()}' and '${b.label()}' overlap (${"%.0f".format(area)} dp²)" }
            }
        }
    }
}

// ---------------------------------------------------------------- tree helpers

fun Rect.within(outer: Rect, slack: Float = 0.5f): Boolean =
    left >= outer.left - slack && top >= outer.top - slack && right <= outer.right + slack && bottom <= outer.bottom + slack

fun SemanticsNode.forEachDescendant(block: (SemanticsNode) -> Unit) {
    children.forEach { child ->
        block(child)
        child.forEachDescendant(block)
    }
}

fun SemanticsNode.isAncestorOf(other: SemanticsNode): Boolean {
    var p = other.parent
    while (p != null) {
        if (p.id == id) return true
        p = p.parent
    }
    return false
}

fun SemanticsNode.insideHorizontalScroller(): Boolean {
    var p: SemanticsNode? = this
    while (p != null) {
        if (p.config.getOrNull(SemanticsProperties.HorizontalScrollAxisRange) != null) return true
        p = p.parent
    }
    return false
}
