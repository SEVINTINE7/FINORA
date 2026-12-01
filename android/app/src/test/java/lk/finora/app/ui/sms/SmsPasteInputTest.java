package lk.finora.app.ui.sms;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;

import org.junit.Test;

import lk.finora.app.sms.SmsParseResult.ManualReview;
import lk.finora.app.sms.SmsParseResult.Parsed;
import lk.finora.app.sms.SmsParseResult.Reason;
import lk.finora.app.sms.SmsTemplateLoader;
import lk.finora.app.sms.SmsSenderlessTransfer;
import lk.finora.app.sms.SmsParseResult.Direction;

public class SmsPasteInputTest {
    @Test public void recognizesApprovedTransferWithoutInventingDateOrUsingBalance() throws IOException {
        try (var in = getClass().getResourceAsStream("/sms/fictional_formats.json")) {
            String body = transfer();
            var parser = SmsTemplateLoader.load(in);
            var parsed = (Parsed) SmsPasteInput.parse(parser, body, () -> false);
            assertEquals(new BigDecimal("400.00"), parsed.amount());
            assertEquals(Direction.CREDIT, parsed.direction());
            assertNull(parsed.date());
            assertNull(parsed.merchant());
            var match = SmsSenderlessTransfer.recognize(body, () -> false);
            assertEquals("BOC", match.inferredBank());
            assertEquals("034", match.maskedSuffix());
            var other = SmsSenderlessTransfer.recognize(body.replace("BOC", "TESTBANK")
                    .replace("Credit", "Debit").replace(" To ", " From "), () -> false);
            assertEquals(Direction.DEBIT, other.transaction().direction());
            assertEquals("TESTBANK", other.inferredBank());
        }
    }

    @Test public void ambiguousUnsupportedOrDisabledPasteDoesNotPrefill() throws IOException {
        String body = transfer();
        try (var in = getClass().getResourceAsStream("/sms/fictional_formats.json")) {
            var parser = SmsTemplateLoader.load(in);
            for (String invalid : new String[]{"Your OTP is 123456", "Balance available Rs 10501.29",
                    body + " Promotional offer", body.replace(" To ", " From "),
                    body.replace("400.00", "400.00 fee Rs 10.00"), body.replace("400.00", "4,00.00")}) {
                assertEquals(new ManualReview(Reason.UNKNOWN_FORMAT), SmsPasteInput.parse(parser, invalid, () -> false));
            }
        }
        var empty = SmsTemplateLoader.load(new ByteArrayInputStream(
                "{\"schemaVersion\":1,\"templates\":[]}".getBytes(StandardCharsets.UTF_8)));
        assertEquals(new ManualReview(Reason.UNKNOWN_FORMAT), SmsPasteInput.parse(empty, body, () -> false));
    }

    private String transfer() throws IOException {
        try (var in = getClass().getResourceAsStream("/sms/boc_transfer_credit_synthetic.txt")) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8).strip();
        }
    }
    @Test public void parsesOnlyTheFieldsFromTheUniqueFictionalFormat() throws IOException {
        try (var in = getClass().getResourceAsStream("/sms/fictional_formats.json")) {
            var parser = SmsTemplateLoader.load(in);
            var result = (Parsed) SmsPasteInput.parse(parser, message(), () -> false);
            assertEquals(new BigDecimal("9999999999999.09"), result.amount());
            assertEquals("Parsed", result.toString());
            assertEquals(new ManualReview(Reason.CANCELLED), SmsPasteInput.parse(parser, message(), () -> true));
        }
    }

    @Test public void doesNotInventReceiptDateForPastedText() throws IOException {
        String source;
        try (var in = getClass().getResourceAsStream("/sms/fictional_formats.json")) {
            source = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        String configured = source.replace("\"MESSAGE\"", "\"RECEIPT\"")
                .replace("\"datePattern\": \"ISO\"", "\"receiptZone\": \"Asia/Colombo\"")
                .replace("{\"name\": \"DATE\", \"delimiter\": \" | \"},", "");
        var parser = SmsTemplateLoader.load(new ByteArrayInputStream(configured.getBytes(StandardCharsets.UTF_8)));
        assertEquals(new ManualReview(Reason.INVALID_FIELDS),
                SmsPasteInput.parse(parser, message().replace("2024-02-29 | ", ""), () -> false));
    }

    private String message() throws IOException {
        try (var in = getClass().getResourceAsStream("/sms/fictional_messages.txt")) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8).split("\\R")[0];
        }
    }
}
