package com.example

import com.example.util.BengaliFormat
import org.junit.Assert.assertEquals
import org.junit.Test

class ExampleUnitTest {
    @Test
    fun bengali_formatting_and_parsing_is_accurate() {
        assertEquals("৳ ১,২৫,০০০", BengaliFormat.formatTaka(125000.0))
        assertEquals("৳ ৪৫০.৫", BengaliFormat.formatTaka(450.5))
        assertEquals("১২৩৪", BengaliFormat.toBengaliDigits(1234))
        assertEquals("5678", BengaliFormat.toEnglishDigits("৫৬৭৮"))
        assertEquals(750.25, BengaliFormat.parseAmount("৳ ৭৫০.২৫"), 0.001)
    }
}
