package com.pos.tax.reconciliation.ui.feature.reconciliation.statement.share

import org.junit.Assert.assertEquals
import org.junit.Test

/** Quyết định xử lý tệp sao kê nhận từ Zalo, email, trình duyệt (thiết kế M10 mục 3.4). */
class ShareRoutingTest {

    private fun decide(
        hasPending: Boolean = true,
        loggedIn: Boolean = true,
        lockLoaded: Boolean = true,
        locked: Boolean = false,
        permissionsLoaded: Boolean = true,
        canUse: Boolean = true
    ) = ShareRouting.decide(hasPending, loggedIn, lockLoaded, locked, permissionsLoaded, canUse)

    @Test
    fun `khong co tep cho thi khong lam gi`() {
        assertEquals(ShareDecision.NONE, decide(hasPending = false))
        assertEquals(ShareDecision.NONE, decide(hasPending = false, loggedIn = false, canUse = false))
    }

    @Test
    fun `da dang nhap, da mo khoa, co quyen thi mo man nhap sao ke`() {
        assertEquals(ShareDecision.OPEN_IMPORT, decide())
    }

    @Test
    fun `chua dang nhap thi giu tam`() {
        assertEquals(ShareDecision.WAIT, decide(loggedIn = false))
        assertEquals(ShareDecision.WAIT, decide(loggedIn = false, permissionsLoaded = false, canUse = false))
    }

    @Test
    fun `dang o man khoa sinh trac hoac PIN thi giu tam`() {
        assertEquals(ShareDecision.WAIT, decide(locked = true))
        assertEquals(ShareDecision.WAIT, decide(lockLoaded = false))
    }

    @Test
    fun `chua nap quyen thi cho, khong hieu nham la khong co quyen`() {
        assertEquals(ShareDecision.WAIT, decide(permissionsLoaded = false, canUse = false))
    }

    @Test
    fun `khong co reconciliation manage thi xoa ban sao ngay`() {
        assertEquals(ShareDecision.DISCARD_NO_PERMISSION, decide(canUse = false))
    }

    @Test
    fun `dang khoa va khong co quyen van cho mo khoa truoc`() {
        assertEquals(ShareDecision.WAIT, decide(locked = true, canUse = false))
    }
}
