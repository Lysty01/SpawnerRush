package fr.helix.spawnerrush.economy;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class MoneyTest {

    private static BigDecimal bd(String v) {
        return new BigDecimal(v);
    }

    @Test
    void parsesValidAmounts() {
        assertEquals(bd("1500.00"), Money.parse("1500").orElseThrow());
        assertEquals(bd("12.50"), Money.parse("12.5").orElseThrow());
        assertEquals(bd("0.01"), Money.parse("0.01").orElseThrow());
        assertEquals(bd("2000.00"), Money.parse("2k").orElseThrow());
        assertEquals(bd("1500000.00"), Money.parse("1.5M").orElseThrow());
        assertEquals(bd("3000000000.00"), Money.parse("3b").orElseThrow());
        assertEquals(bd("1234.00"), Money.parse("1,234").orElseThrow());
    }

    @Test
    void rejectsInvalidAmounts() {
        for (String input : new String[] {null, "", "0", "0.00", "-5", "+5", "1e5", "NaN", "Infinity", "1.234",
                "abc", "5..2", "1kk", "0x10", " ", "9999999999999999"}) {
            assertTrue(Money.parse(input).isEmpty(), "should reject: " + input);
        }
    }

    @Test
    void vaultDoublesAreRoundedDown() {
        assertEquals(bd("0.29"), Money.fromDouble(0.299));
        assertEquals(bd("0.00"), Money.fromDouble(0.001));
        assertNull(Money.fromDouble(Double.NaN));
        assertNull(Money.fromDouble(Double.POSITIVE_INFINITY));
    }

    @Test
    void formats() {
        EconomySettings s = EconomySettings.defaults();
        assertEquals("$1,234.50", Money.format(bd("1234.5"), s));
        assertEquals("1234.50", Money.raw(bd("1234.5")));
        assertEquals("999.5", Money.shortened(bd("999.50")));
        assertEquals("1.23K", Money.shortened(bd("1234.56")));
        assertEquals("12.5M", Money.shortened(bd("12500000")));
        assertEquals("1B", Money.shortened(bd("1000000000")));
    }
}
