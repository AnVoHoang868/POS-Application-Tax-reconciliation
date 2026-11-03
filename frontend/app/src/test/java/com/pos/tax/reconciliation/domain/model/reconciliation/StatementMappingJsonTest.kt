package com.pos.tax.reconciliation.domain.model.reconciliation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Hình dạng JSON `mapping` khớp backend `ImportMapping` (schemas.py, extra = forbid): khóa trường chuẩn, `date_formats` trong
 * danh sách đóng, `amount_mode` trong 3 giá trị, `thousand_separator` là "," hoặc ".". Thứ tự khóa cố định (máy chủ băm chuỗi này).
 */
class StatementMappingJsonTest {

    private fun mapping(
        mode: StatementAmountMode = StatementAmountMode.DEBIT_CREDIT_COLUMNS,
        columns: Map<StatementColumnField, String> = mapOf(
            StatementColumnField.DATE to "Ngày GD",
            StatementColumnField.CREDIT to "Có",
            StatementColumnField.DEBIT to "Nợ",
            StatementColumnField.CONTENT to "Diễn giải"
        ),
        format: StatementDateFormat = StatementDateFormat.DMY_SLASH_TIME,
        sep: StatementThousandSeparator = StatementThousandSeparator.COMMA
    ) = StatementMapping(columns, mode, format, sep)

    @Test
    fun `hai cot Co No dung hinh dang backend`() {
        assertEquals(
            """{"profile":"GENERIC","columns":{"date":"Ngày GD","debit":"Nợ","credit":"Có","content":"Diễn giải"},""" +
                """"date_formats":["dd/MM/yyyy HH:mm:ss"],"amount_mode":"DEBIT_CREDIT_COLUMNS","thousand_separator":","}""",
            StatementMappingJson.build(mapping())
        )
    }

    @Test
    fun `mot cot co dau va mot cot kem chieu, kem cot tuy chon`() {
        val signed = mapping(
            mode = StatementAmountMode.SIGNED,
            columns = mapOf(
                StatementColumnField.CONTENT to "Diễn giải",
                StatementColumnField.AMOUNT to "Số tiền",
                StatementColumnField.DATE to "Ngày GD",
                StatementColumnField.BALANCE to "Số dư",
                StatementColumnField.SOURCE_ID to "Mã GD",
                StatementColumnField.COUNTERPARTY_NAME to "Tên đối tác",
                StatementColumnField.COUNTERPARTY_ACCOUNT to "TK đối tác"
            ),
            format = StatementDateFormat.DMY_DASH,
            sep = StatementThousandSeparator.DOT
        )
        // Khóa luôn theo thứ tự của StatementColumnField, bất kể thứ tự đưa vào.
        assertEquals(
            """{"profile":"GENERIC","columns":{"date":"Ngày GD","amount":"Số tiền","balance":"Số dư","content":"Diễn giải",""" +
                """"source_id":"Mã GD","counterparty_name":"Tên đối tác","counterparty_account":"TK đối tác"},""" +
                """"date_formats":["dd-MM-yyyy"],"amount_mode":"SIGNED","thousand_separator":"."}""",
            StatementMappingJson.build(signed)
        )
        val withDirection = mapping(
            mode = StatementAmountMode.AMOUNT_WITH_DIRECTION,
            columns = mapOf(
                StatementColumnField.DATE to "Ngày",
                StatementColumnField.AMOUNT to "Số tiền",
                StatementColumnField.DIRECTION to "Thu/Chi",
                StatementColumnField.CONTENT to "Nội dung"
            )
        )
        assertTrue(StatementMappingJson.build(withDirection).contains("\"amount_mode\":\"AMOUNT_WITH_DIRECTION\""))
        assertTrue(StatementMappingJson.build(withDirection).contains("\"direction\":\"Thu/Chi\""))
    }

    @Test
    fun `ky tu dac biet trong nhan duoc thoat dung va doc lai duoc`() {
        val json = StatementMappingJson.build(
            mapping(columns = mapOf(StatementColumnField.DATE to "Ngày \"GD\" \\ 1", StatementColumnField.CONTENT to "Nội dung"))
        )
        val back = StatementMappingJson.toMap(json)
        @Suppress("UNCHECKED_CAST")
        val columns = back["columns"] as Map<String, Any?>
        assertEquals("Ngày \"GD\" \\ 1", columns["date"])
    }

    @Test
    fun `toMap tra doi tuong cho than PUT va khop voi chuoi`() {
        val map = StatementMappingJson.toMap(StatementMappingJson.build(mapping()))
        assertEquals(setOf("profile", "columns", "date_formats", "amount_mode", "thousand_separator"), map.keys)
        assertEquals("GENERIC", map["profile"])
        assertEquals(listOf("dd/MM/yyyy HH:mm:ss"), map["date_formats"])
        assertEquals("DEBIT_CREDIT_COLUMNS", map["amount_mode"])
        assertEquals(",", map["thousand_separator"])
    }

    @Test
    fun `hang so khop gioi han cua backend`() {
        assertEquals(8192, StatementMappingJson.MAX_BYTES)
        assertEquals(100, StatementMappingJson.MAX_LABEL_CHARS)
    }

    @Test
    fun `nhan 100 ky tu duoc chap nhan, 101 hoac trong thi khong`() {
        assertTrue(StatementMappingJson.isLabelAcceptable("a".repeat(100)))
        assertFalse(StatementMappingJson.isLabelAcceptable("a".repeat(101)))
        assertFalse(StatementMappingJson.isLabelAcceptable("   "))
        assertFalse(StatementMappingJson.isLabelAcceptable(""))
    }

    @Test
    fun `kich thuoc tinh theo byte UTF-8 chu khong theo so ky tu`() {
        assertEquals(3, StatementMappingJson.sizeBytes("abc"))
        assertEquals(4, StatementMappingJson.sizeBytes("ạb")) // ạ = 3 byte
    }

    @Test
    fun `tap hop khoa truong chuan va gia tri khop danh sach dong cua backend`() {
        assertEquals(
            setOf("date", "debit", "credit", "amount", "direction", "balance", "content", "source_id", "counterparty_name", "counterparty_account"),
            StatementColumnField.entries.map { it.key }.toSet()
        )
        assertEquals(
            setOf("DEBIT_CREDIT_COLUMNS", "SIGNED", "AMOUNT_WITH_DIRECTION"),
            StatementAmountMode.entries.map { it.code }.toSet()
        )
        assertEquals(
            setOf("dd/MM/yyyy HH:mm:ss", "dd-MM-yyyy HH:mm:ss", "dd/MM/yyyy", "dd-MM-yyyy", "yyyy-MM-dd HH:mm:ss"),
            StatementDateFormat.entries.map { it.pattern }.toSet()
        )
        assertEquals(setOf(",", "."), StatementThousandSeparator.entries.map { it.symbol }.toSet())
    }

    @Test
    fun `truong bat buoc theo cach ghi tien khop engine _find_header cua backend`() {
        assertEquals(
            listOf(StatementColumnField.DATE, StatementColumnField.CREDIT, StatementColumnField.DEBIT, StatementColumnField.CONTENT),
            StatementAmountMode.DEBIT_CREDIT_COLUMNS.requiredFields()
        )
        assertEquals(
            listOf(StatementColumnField.DATE, StatementColumnField.AMOUNT, StatementColumnField.CONTENT),
            StatementAmountMode.SIGNED.requiredFields()
        )
        assertEquals(
            listOf(StatementColumnField.DATE, StatementColumnField.AMOUNT, StatementColumnField.DIRECTION, StatementColumnField.CONTENT),
            StatementAmountMode.AMOUNT_WITH_DIRECTION.requiredFields()
        )
    }

    @Test
    fun `fromKey va fromCode chiu gia tri la`() {
        assertEquals(null, StatementColumnField.fromKey("foo"))
        assertEquals(null, StatementColumnField.fromKey(null))
        assertEquals(StatementColumnField.SOURCE_ID, StatementColumnField.fromKey(" source_id "))
        assertEquals(null, StatementAmountMode.fromCode("OTHER"))
        assertEquals(StatementAmountMode.SIGNED, StatementAmountMode.fromCode("signed"))
        assertEquals(null, StatementDateFormat.fromPattern("MM/dd/yyyy"))
        assertEquals(null, StatementThousandSeparator.fromSymbol(";"))
    }

    // ------------------------------------------------------------ 422 IMPORT_MAPPING_REQUIRED

    @Test
    fun `doc chi tiet 422 co headers, required_fields, profile_code`() {
        val info = MappingRequiredInfo.fromDetails(
            mapOf(
                "profile_code" to "GENERIC",
                "required_fields" to listOf("date", "content", "debit", "credit"),
                "headers" to listOf("Ngày GD", "Diễn giải", "Số tiền")
            )
        )
        assertEquals(listOf("Ngày GD", "Diễn giải", "Số tiền"), info.headers)
        assertEquals(listOf("date", "content", "debit", "credit"), info.requiredFields)
        assertEquals("GENERIC", info.profileCode)
        assertEquals(StatementAmountMode.DEBIT_CREDIT_COLUMNS, info.suggestedAmountMode)
    }

    @Test
    fun `chi tiet thieu hoac sai kieu thi cho ra danh sach rong, khong nem loi`() {
        val none = MappingRequiredInfo.fromDetails(null)
        assertEquals(emptyList<String>(), none.headers)
        assertEquals(null, none.profileCode)
        val odd = MappingRequiredInfo.fromDetails(mapOf("headers" to "không phải danh sách", "required_fields" to 5, "x" to 1))
        assertEquals(emptyList<String>(), odd.headers)
        val mixed = MappingRequiredInfo.fromDetails(mapOf("headers" to listOf("A", 3, null, "B")))
        assertEquals(listOf("A", "B"), mixed.headers)
    }

    @Test
    fun `goi y cach ghi tien theo required_fields`() {
        fun mode(vararg fields: String) = MappingRequiredInfo(emptyList(), fields.toList(), null).suggestedAmountMode
        assertEquals(StatementAmountMode.AMOUNT_WITH_DIRECTION, mode("date", "content", "amount", "direction"))
        assertEquals(StatementAmountMode.SIGNED, mode("date", "content", "amount"))
        assertEquals(StatementAmountMode.DEBIT_CREDIT_COLUMNS, mode("date", "content", "debit", "credit"))
        assertEquals(StatementAmountMode.DEBIT_CREDIT_COLUMNS, mode())
    }

    @Test
    fun `gioi han so nhan va bo nhan khong hop le`() {
        val many = (1..80).map { "Cột $it" }
        val info = MappingRequiredInfo.fromDetails(mapOf("headers" to many + listOf("a".repeat(101))))
        assertEquals(60, info.headers.size)
        assertFalse(info.headers.any { it.length > 100 })
    }
}
