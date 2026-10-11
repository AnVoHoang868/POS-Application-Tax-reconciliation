package com.pos.tax.reconciliation.core.validation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ValidatorsTest {

    @Test
    fun `email hop le va khong hop le`() {
        assertTrue(Validators.isValidEmail("chu.hang+1@gmail.com"))
        assertTrue(Validators.isValidEmail("  a@b.vn "))
        assertFalse(Validators.isValidEmail("khong-co-a-cong"))
        assertFalse(Validators.isValidEmail("a@b"))
        assertFalse(Validators.isValidEmail(""))
    }

    @Test
    fun `so dien thoai Viet Nam`() {
        assertTrue(Validators.isValidPhone("0987654321"))
        assertTrue(Validators.isValidPhone("+84987654321"))
        assertTrue(Validators.isValidPhone("0987 654 321"))
        assertFalse(Validators.isValidPhone("123"))
        assertFalse(Validators.isValidPhone("09876543210"))
    }

    @Test
    fun `mat khau manh can chu hoa chu thuong va so, toi thieu 8 ky tu`() {
        assertTrue(Validators.isStrongPassword("Password123"))
        assertFalse(Validators.isStrongPassword("password123"))
        assertFalse(Validators.isStrongPassword("PASSWORD123"))
        assertFalse(Validators.isStrongPassword("Password"))
        assertFalse(Validators.isStrongPassword("Pass1"))
    }

    @Test
    fun `ten dang nhap goi y tu email`() {
        assertEquals("minhanh", Validators.usernameFromEmail("minhanh@example.com"))
    }

    @Test
    fun `mat khau sinh ngau nhien luon dat quy tac manh`() {
        repeat(200) {
            val pw = Validators.generatePassword()
            assertTrue(pw, Validators.isStrongPassword(pw))
            assertEquals(10, pw.length)
        }
    }
}
