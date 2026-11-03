package com.pos.tax.reconciliation.ui.feature.reconciliation.statement

import com.pos.tax.reconciliation.domain.model.reconciliation.BalanceCheck
import com.pos.tax.reconciliation.domain.model.reconciliation.InvalidStatementRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Nút "Ghi và đối soát" (pha 2): bật khi đủ điều kiện; hộp xác nhận bắt buộc theo kết quả kiểm số dư và dòng lỗi. */
class ImportCommitPolicyTest {

    private fun ready(
        preview: com.pos.tax.reconciliation.domain.model.reconciliation.ImportPreview,
        balanceConfirmed: Boolean = true,
        invalidConfirmed: Boolean = true
    ) = StatementImportUiState(
        permissionsLoaded = true, canUse = true,
        accountsLoad = AccountsLoad.READY, accounts = listOf(BankAccountOption("acc-1", "MB", "MB Bank", "6789")),
        selectedAccountId = "acc-1", file = stagedFile(), preview = preview,
        balanceConfirmed = balanceConfirmed, invalidConfirmed = invalidConfirmed
    )

    @Test
    fun `pha 2 ghi duoc bat va nut ghi bat khi du dieu kien`() {
        assertTrue(ImportCommitPolicy.COMMIT_SUPPORTED)
        assertTrue(ready(importPreview()).canCommit)
        assertNull(ready(importPreview()).commitHint)
        assertTrue(ready(importPreview(new = 100, duplicate = 0, total = 100)).canCommit)
    }

    @Test
    fun `khong co dong moi thi khong ghi duoc`() {
        val s = ready(importPreview(total = 5, new = 0, duplicate = 5))
        assertFalse(s.canCommit)
        assertEquals(CommitHint.NO_NEW_ROWS, s.commitHint)
    }

    @Test
    fun `SKIPPED chua tich xac nhan thi mo, tich roi thi bat`() {
        val skipped = importPreview(check = BalanceCheck.SKIPPED)
        val s = ready(skipped, balanceConfirmed = false)
        assertFalse(s.canCommit)
        assertEquals(CommitHint.BALANCE_CHECK, s.commitHint)
        assertTrue(ready(skipped, balanceConfirmed = true).canCommit)
    }

    @Test
    fun `co dong loi chua tich xac nhan thi mo, tich roi thi bat`() {
        val withInvalid = importPreview(invalid = listOf(InvalidStatementRow(42, "DATE_INVALID")))
        val s = ready(withInvalid, invalidConfirmed = false)
        assertFalse(s.canCommit)
        assertEquals(CommitHint.INVALID_CHECK, s.commitHint)
        assertTrue(ready(withInvalid, invalidConfirmed = true).canCommit)
    }

    @Test
    fun `ly do mo dau tien theo thu tu thiet ke`() {
        val both = importPreview(check = BalanceCheck.SKIPPED, invalid = listOf(InvalidStatementRow(1, "DATE_INVALID")))
        assertEquals(CommitHint.BALANCE_CHECK, ready(both, balanceConfirmed = false, invalidConfirmed = false).commitHint)
        assertEquals(CommitHint.INVALID_CHECK, ready(both, balanceConfirmed = true, invalidConfirmed = false).commitHint)
        val ok = ready(importPreview())
        assertEquals(CommitHint.OFFLINE, ok.copy(isOnline = false).commitHint)
        assertEquals(CommitHint.EXPIRED, ok.copy(isReadOnly = true).commitHint)
        assertEquals(CommitHint.BLOCKED, ok.copy(previewFailure = ImportFailure(ImportIssue.BALANCE_MISMATCH)).commitHint)
    }

    @Test
    fun `mat mang het han goi khong ho tro dang ghi hoac da co loi thi khong ghi duoc`() {
        val ok = ready(importPreview())
        assertFalse(ok.copy(isOnline = false).canCommit)
        assertFalse(ok.copy(isReadOnly = true).canCommit)
        assertFalse(ok.copy(planUnsupported = true).canCommit)
        assertFalse(ok.copy(canUse = false).canCommit)
        assertFalse(ok.copy(committing = true).canCommit)
        assertFalse(ok.copy(previewFailure = ImportFailure(ImportIssue.ACCOUNT_MISMATCH)).canCommit)
        assertFalse(ok.copy(previewLoading = true).canCommit)
        assertFalse("da ghi xong", ok.copy(result = resultSummary()).canCommit)
    }

    @Test
    fun `sau loi ghi tam thoi nut chinh mo nhung van thu lai duoc cung batch`() {
        val failed = ready(importPreview()).copy(commitFailure = ImportFailure(ImportIssue.NETWORK))
        assertFalse(failed.canCommit)
        assertTrue(failed.canRetryCommit)
        assertFalse(failed.copy(committing = true).canRetryCommit)
        assertFalse(failed.copy(isReadOnly = true).canRetryCommit)
        assertFalse(ready(importPreview()).canRetryCommit)
    }

    @Test
    fun `khong co xem truoc thi khong ghi duoc`() {
        assertFalse(ImportCommitPolicy.canCommit(StatementImportUiState()))
        assertEquals(CommitHint.BLOCKED, StatementImportUiState().commitHint)
    }

    @Test
    fun `PASSED khong can tich xac nhan so du`() {
        assertFalse(ready(importPreview(check = BalanceCheck.PASSED)).needsBalanceConfirm)
    }

    @Test
    fun `SKIPPED bat buoc tich xac nhan so du`() {
        listOf(BalanceCheck.SKIPPED).forEach {
            assertTrue("$it", ready(importPreview(check = it)).needsBalanceConfirm)
        }
    }

    @Test
    fun `co dong loi bat buoc tich xac nhan, khong co thi khong`() {
        assertFalse(ready(importPreview()).needsInvalidConfirm)
        assertTrue(ready(importPreview(invalid = listOf(InvalidStatementRow(42, "DATE_INVALID")))).needsInvalidConfirm)
    }

    @Test
    fun `ma kiem so du la hoac PARTIAL cu coi nhu SKIPPED`() {
        assertEquals(BalanceCheck.PASSED, BalanceCheck.fromCode("PASSED"))
        assertEquals(BalanceCheck.PASSED, BalanceCheck.fromCode(" passed "))
        assertEquals(BalanceCheck.SKIPPED, BalanceCheck.fromCode("SKIPPED"))
        assertEquals(BalanceCheck.SKIPPED, BalanceCheck.fromCode("PARTIAL"))
        assertEquals(BalanceCheck.SKIPPED, BalanceCheck.fromCode("NEW_VALUE"))
        assertEquals(BalanceCheck.SKIPPED, BalanceCheck.fromCode(null))
    }

    @Test
    fun `tep da nhap truoc do va tep khong co giao dich`() {
        assertTrue(importPreview(total = 5, new = 0, duplicate = 5).isAllDuplicate)
        assertFalse(importPreview(total = 5, new = 1, duplicate = 4).isAllDuplicate)
        assertFalse(importPreview(total = 0, new = 0, duplicate = 0).isAllDuplicate)
        assertTrue(importPreview(total = 0, new = 0, duplicate = 0).hasNothingUsable)
        // Mọi dòng đều lỗi: total > 0 nhưng không có dòng dùng được.
        assertTrue(importPreview(total = 3, new = 0, duplicate = 0, invalid = List(3) { InvalidStatementRow(it, "X") }).hasNothingUsable)
        assertFalse(importPreview().hasNothingUsable)
    }

    @Test
    fun `canPreview va goi y theo thu tu thiet ke`() {
        val base = StatementImportUiState(
            permissionsLoaded = true, canUse = true, accountsLoad = AccountsLoad.READY,
            accounts = listOf(BankAccountOption("acc-1", "MB", null, null))
        )
        assertEquals(PreviewHint.ACCOUNT, base.previewHint)
        val withAccount = base.copy(selectedAccountId = "acc-1")
        assertEquals(PreviewHint.FILE, withAccount.previewHint)
        val withFile = withAccount.copy(file = stagedFile())
        assertNull(withFile.previewHint)
        assertTrue(withFile.canPreview)
        assertEquals(PreviewHint.OFFLINE, withFile.copy(isOnline = false).previewHint)
        assertFalse(withFile.copy(isOnline = false).canPreview)
        assertEquals(PreviewHint.EXPIRED, withFile.copy(isReadOnly = true).previewHint)
        assertFalse(withFile.copy(isReadOnly = true).canPreview)
        assertFalse(withFile.copy(canUse = false).canPreview)
        assertFalse(withFile.copy(planUnsupported = true).canPreview)
        assertFalse(withFile.copy(previewLoading = true).canPreview)
        assertFalse(withFile.copy(stagingFile = true).canPreview)
    }
}
