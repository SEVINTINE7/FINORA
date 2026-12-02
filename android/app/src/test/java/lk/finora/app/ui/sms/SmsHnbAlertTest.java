package lk.finora.app.ui.sms;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;

import org.junit.Test;

import lk.finora.app.sms.SmsParseResult.Direction;
import lk.finora.app.sms.SmsParseResult.ManualReview;
import lk.finora.app.sms.SmsParseResult.Parsed;
import lk.finora.app.sms.SmsParseResult.Reason;
import lk.finora.app.sms.SmsParser;
import lk.finora.app.sms.SmsTemplateLoader;

/** T76 HNB card alerts, synthetic fixtures only (rule 1). */
public class SmsHnbAlertTest {

    @Test public void prefillsLkrAlertsAndReversals() throws IOException {
        var parser = bundled();
        var input = fixtures();
        assertEquals(4, input.size());
        var expected = List.of(
                new Parsed(new BigDecimal("1250.50"), LocalDate.of(2026, 11, 30), Direction.DEBIT, "SAMPLE EXAM FEES"),
                new Parsed(new BigDecimal("1403.00"), LocalDate.of(2026, 11, 9), Direction.DEBIT, "SAMPLE GROCERY STORE"),
                new Parsed(new BigDecimal("2464.89"), LocalDate.of(2026, 11, 29), Direction.CREDIT, "SAMPLE FOOD APP"));
        for (int i = 0; i < expected.size(); i++) {
            assertEquals(new ManualReview(Reason.UNKNOWN_FORMAT), parser.parse(null, null, input.get(i)));
            var analysis = SmsPasteInput.analyze(parser, input.get(i), () -> false);
            assertEquals(expected.get(i), analysis.result());
            assertTrue(analysis.usesSourceHash());
            assertFalse(analysis.rejected());
        }
    }

    @Test public void foreignCurrencyGoesToManualReview() throws IOException {
        var analysis = SmsPasteInput.analyze(bundled(), fixtures().get(3), () -> false);
        assertEquals(new ManualReview(Reason.UNSUPPORTED_CURRENCY), analysis.result());
        assertFalse(analysis.usesSourceHash());
    }

    @Test public void malformedOrEditedAlertsDoNotPrefill() throws IOException {
        var parser = bundled();
        String purchase = fixtures().get(1);
        String reversal = fixtures().get(2);
        for (String invalid : new String[]{
                purchase.replace("09.11.26", "31.11.26"),
                purchase.replace("18:55", "24:55"),
                purchase.replace("1403.00", "14,03.00"),
                purchase.replace("1403.00", "0.00")}) {
            assertEquals(new ManualReview(Reason.INVALID_FIELDS), SmsPasteInput.parse(parser, invalid, () -> false));
        }
        for (String unknown : new String[]{
                purchase.replace("Debit account", "Credit account"),
                reversal.replace("Credit account", "Debit account"),
                reversal.replace("Amount:", "Amount(Approx.):"),
                purchase.replace("Debit account:", "Debit account:0000123456,"),
                purchase.replace("0000***1234", "000012341234"),
                purchase.replace("Amount(Approx.):1403.00 LKR", "Amount(Approx.):Rs 1403.00"),
                purchase + " Extra text",
                purchase + "\n" + reversal}) {
            assertEquals(unknown, new ManualReview(Reason.UNKNOWN_FORMAT), SmsPasteInput.parse(parser, unknown, () -> false));
        }
        assertEquals(new ManualReview(Reason.CANCELLED), SmsPasteInput.parse(parser, purchase, () -> true));
    }

    @Test public void disabledRecognitionLeavesAlertsForManualReview() throws IOException {
        var empty = SmsTemplateLoader.load(new ByteArrayInputStream(
                "{\"schemaVersion\":1,\"templates\":[]}".getBytes(StandardCharsets.UTF_8)));
        assertEquals(new ManualReview(Reason.UNKNOWN_FORMAT), SmsPasteInput.parse(empty, fixtures().get(0), () -> false));
    }

    private static SmsParser bundled() throws IOException {
        try (var bundle = Files.newInputStream(Path.of("src/main/assets/sms/bank_formats.json"))) {
            return SmsTemplateLoader.load(bundle);
        }
    }

    private List<String> fixtures() throws IOException {
        try (var in = getClass().getResourceAsStream("/sms/hnb_card_alerts_synthetic.txt")) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8).lines().toList();
        }
    }
}
