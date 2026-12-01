package lk.finora.app.ui.sms;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.math.BigDecimal;
import java.time.LocalDate;

import org.junit.Test;

import lk.finora.app.sms.SmsParseResult.Direction;
import lk.finora.app.sms.SmsParseResult.Parsed;

public class SmsPreviewDraftTest {
    @Test public void retainsExactEditedFieldsAndSelectionWithoutChangingOriginalDirection() {
        var initial = new SmsPreviewDraft(new Parsed(new BigDecimal("1250.75"),
                LocalDate.of(2026, 11, 21), Direction.DEBIT, "Old"));
        var edited = initial.edit(SmsPreviewDraft.amount("9999999999999.09"),
                LocalDate.of(2026, 11, 22), "New", 2L, 3L, false);
        assertTrue(initial.selected());
        assertFalse(edited.selected());
        assertEquals(new BigDecimal("9999999999999.09"), edited.fields().amount());
        assertEquals(LocalDate.of(2026, 11, 22), edited.fields().date());
        assertEquals("New", edited.fields().merchant());
        assertEquals(Long.valueOf(2), edited.accountId());
        assertEquals(Long.valueOf(3), edited.categoryId());
        assertEquals("EXPENSE", edited.categoryKind());
        assertEquals(initial.dedupHash(), edited.dedupHash());
    }

    @Test public void canonicalFingerprintUsesOriginalFieldsAndNormalizesMerchant() {
        var original = new SmsPreviewDraft(new Parsed(new BigDecimal("1250.75"),
                LocalDate.of(2026, 11, 21), Direction.DEBIT, " Cafe\u0301 "));
        var pasted = new SmsPreviewDraft(new Parsed(new BigDecimal("1250.75"),
                LocalDate.of(2026, 11, 21), Direction.DEBIT, "Caf\u00e9"));
        assertEquals("7c8fef0ee5c70b6250c63f417d06d59e0b9ce697a80de8ed7f64dfa4761ef93e", original.dedupHash());
        assertEquals(original.dedupHash(), pasted.dedupHash());
    }

    @Test public void manualIdentityNormalizesTextAndSeparatesOwnersAndMessages() throws Exception {
        var key = new javax.crypto.spec.SecretKeySpec(new byte[32], "HmacSHA256");
        String hash = SmsSourceFingerprint.compute(key, "1", "  Cafe\u0301\r\nMessage 1  ");
        assertTrue(hash.matches("[0-9a-f]{64}"));
        assertEquals(hash, SmsSourceFingerprint.compute(key, "1", "Caf\u00e9\nMessage 1"));
        assertNotEquals(hash, SmsSourceFingerprint.compute(key, "2", "Caf\u00e9\nMessage 1"));
        assertNotEquals(hash, SmsSourceFingerprint.compute(key, "1", "Caf\u00e9\nMessage 2"));
    }

    @Test public void manualEditsRetainSourceIdentityAndClearMismatchedCategory() {
        var fields = new Parsed(new BigDecimal("1250.75"), LocalDate.of(2026, 11, 21), Direction.DEBIT, null);
        var original = SmsPreviewDraft.manual(fields, "a".repeat(64));
        var edited = original.edit(new BigDecimal("2000.01"), LocalDate.of(2026, 11, 22), "Synthetic",
                Direction.CREDIT, 2L, 4L, true);
        assertTrue(edited.manual());
        assertEquals(original.dedupHash(), edited.dedupHash());
        assertEquals(new BigDecimal("2000.01"), edited.fields().amount());
        assertEquals("INCOME", edited.categoryKind());
        assertNull(edited.categoryId());
    }

    @Test public void rejectsInvalidOrImpreciseAmounts() {
        for (String invalid : new String[]{"0", "-1", "1e3", "1.009", "2,500", "10000000000000"}) {
            assertNull(SmsPreviewDraft.amount(invalid));
        }
        assertEquals(new BigDecimal("42.10"), SmsPreviewDraft.amount("42.1"));
    }
}
