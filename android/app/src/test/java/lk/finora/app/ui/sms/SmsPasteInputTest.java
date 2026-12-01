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
    @Test public void composesAmountDateAndBalanceAcrossTheApprovedMatrix() throws IOException {
        try (var bundle = java.nio.file.Files.newInputStream(java.nio.file.Path.of("src/main/assets/sms/bank_formats.json"))) {
            var parser = SmsTemplateLoader.load(bundle);
            var expected = new Parsed(new BigDecimal("3300.67"), java.time.LocalDate.of(2026, 11, 25),
                    Direction.CREDIT, null);
            String exact = "Dear Sir/Madam, Your A/C 123-4567****89 has been Credited by Rs. 3300.67"
                    + "(Trf Credit/Claim @12:19 25/11/2026).[Av_Bal: Rs. 4426.81 at SMS generated]";
            assertEquals(expected, SmsPasteInput.parse(parser, exact, () -> false));
            for (String mask : new String[]{"XX1234", "123-4567****89"}) {
                for (String date : new String[]{"25/11/2026", "2026-11-25"}) {
                    for (String label : new String[]{"Av_Bal", "Avail Bal", "Available Balance", "Balance available"}) {
                        assertEquals(expected, SmsPasteInput.parse(parser, "Dear Sir/Madam, Your A/C " + mask
                                + " has been Credited by Rs. 3,300.67(Trf Credit/Claim @12:19 " + date
                                + ").[" + label + ": Rs. 4426.81 at SMS generated]", () -> false));
                        assertEquals(expected, SmsPasteInput.parse(parser, "YOUR ACCOUNT " + mask
                                + " HAS BEEN CREDITED BY LKR3300.67 \n (Transfer @ 12:19 " + date
                                + "). " + label + " Rs 4426.81. Fee Rs. 1.00.", () -> false));
                    }
                }
            }
        }
    }

    @Test public void recognizesIndependentHoldoutsAndRejectsAmbiguousOrUnsafeNotices() throws IOException {
        try (var bundle = java.nio.file.Files.newInputStream(java.nio.file.Path.of("src/main/assets/sms/bank_formats.json"));
             var fixture = getClass().getResourceAsStream("/sms/d81_composed_holdouts.txt")) {
            var parser = SmsTemplateLoader.load(bundle);
            var lines = new String(fixture.readAllBytes(), StandardCharsets.UTF_8).lines().toList();
            assertEquals(4, lines.size());
            for (String line : lines) {
                var fields = line.split("\\|", 4);
                var expected = new Parsed(new BigDecimal(fields[1]),
                        fields[2].isEmpty() ? null : java.time.LocalDate.parse(fields[2]),
                        Direction.valueOf(fields[0]), null);
                assertEquals(expected, SmsPasteInput.parse(parser, fields[3], () -> false));
            }
            String core = "Your A/C XX1234 has been credited by Rs. 3300.67";
            for (String unsafe : new String[]{"Dear Sir/Madam, OTP: 330067", "Promotional offer: receive LKR 3300.67",
                    "[Av_Bal: Rs. 3300.67 at SMS generated]", "Please send Rs. 3300.67 or Rs. 20.00",
                    core + " (Failed Transaction @12:19 25/11/2026).",
                    core + " (Pending Payment @12:19 25/11/2026)."}) {
                org.junit.Assert.assertTrue(SmsPasteInput.analyze(parser, unsafe, () -> false).rejected());
            }
            for (String suffix : new String[]{" or Rs. 20.00", ". Available Balance Rs. 4000.00. Av_Bal Rs. 4000.00.",
                    " (Transfer @25:19 25/11/2026).", " (Transfer @12:19 31/11/2026).",
                    ". [Charge Rs. 1.00 at SMS generated]", ". [Fee Rs. 1.00", " (Debit Transfer).",
                    ". Rs. 3000.00."}) {
                org.junit.Assert.assertFalse(SmsPasteInput.parse(parser, core + suffix, () -> false) instanceof Parsed);
            }
        }
    }
    @Test public void greetingNoticesAcceptMaskedPrefixesAndShortSuffixesOnly() throws IOException {
        try (var bundle = java.nio.file.Files.newInputStream(java.nio.file.Path.of("src/main/assets/sms/bank_formats.json"));
             var fixtures = getClass().getResourceAsStream("/sms/d81_greeting_notices.txt")) {
            var parser = SmsTemplateLoader.load(bundle);
            var input = new String(fixtures.readAllBytes(), StandardCharsets.UTF_8).lines().toList();
            var date = java.time.LocalDate.of(2026, 11, 25);
            String debit = input.get(0).replace("XX1234", "123-4567****89");
            String credit = input.get(1).replace("XX5678", "AB12 34 **** 89");
            assertEquals(new Parsed(new BigDecimal("7472.00"), date, Direction.DEBIT, null),
                    SmsPasteInput.analyze(parser, debit, () -> false).result());
            assertEquals(new Parsed(new BigDecimal("7472.00"), date, Direction.CREDIT, null),
                    SmsPasteInput.analyze(parser, credit, () -> false).result());
            for (String account : new String[]{"123-45670089", "123-4567*89", "123--4567****89",
                    "123-4567****8", "123-4567****89 extra", "1".repeat(40) + "****89"}) {
                assertEquals(new ManualReview(Reason.INVALID_FIELDS),
                        SmsPasteInput.parse(parser, input.get(0).replace("XX1234", account), () -> false));
            }
        }
    }
    @Test public void recognizesCompleteGreetingNoticesAfterTheBundledPrefixCollision() throws IOException {
        try (var bundle = java.nio.file.Files.newInputStream(java.nio.file.Path.of("src/main/assets/sms/bank_formats.json"));
             var fixtures = getClass().getResourceAsStream("/sms/d81_greeting_notices.txt")) {
            var parser = SmsTemplateLoader.load(bundle);
            var input = new String(fixtures.readAllBytes(), StandardCharsets.UTF_8).lines().toList();
            assertEquals(2, input.size());
            var directions = java.util.List.of(Direction.DEBIT, Direction.CREDIT);
            for (int i = 0; i < input.size(); i++) {
                assertEquals(new ManualReview(Reason.INVALID_FIELDS), parser.parse(null, null, input.get(i)));
                var analysis = SmsPasteInput.analyze(parser, input.get(i), () -> false);
                assertEquals(new Parsed(new BigDecimal("7472.00"), java.time.LocalDate.of(2026, 11, 25),
                        directions.get(i), null), analysis.result());
                org.junit.Assert.assertTrue(analysis.usesSourceHash());
            }
            String debit = input.get(0);
            for (String invalid : new String[]{debit.replace("17:28", "24:28"),
                    debit.replace("25/11/2026", "31/11/2026"), debit.replace("7472.00", "7,47.20"),
                    debit.replace("Just Pay", "Failed"), debit.replace("Just Pay", "OTP"),
                    debit.replace("Just Pay", "Credit"), debit.replace("7472.00", "7472.00 or Rs. 20.00"),
                    debit + " " + input.get(1)}) {
                assertEquals(new ManualReview(Reason.INVALID_FIELDS), SmsPasteInput.parse(parser, invalid, () -> false));
            }
            try (var nsb = getClass().getResourceAsStream("/sms/nsb_synthetic_messages.txt")) {
                String damaged = new String(nsb.readAllBytes(), StandardCharsets.UTF_8).lines().findFirst().orElseThrow()
                        .replace("21/11/2026", "31/11/2026");
                assertEquals(new ManualReview(Reason.INVALID_FIELDS), SmsPasteInput.parse(parser, damaged, () -> false));
            }
            var empty = SmsTemplateLoader.load(new ByteArrayInputStream(
                    "{\"schemaVersion\":1,\"templates\":[]}".getBytes(StandardCharsets.UTF_8)));
            assertEquals(new ManualReview(Reason.UNKNOWN_FORMAT), SmsPasteInput.parse(empty, debit, () -> false));
        }
    }
    @Test public void recognizesApprovedNoticesWithReplacedOrAbsentBankLabels() throws IOException {
        try (var templates = getClass().getResourceAsStream("/sms/fictional_formats.json");
             var fixtures = getClass().getResourceAsStream("/sms/d81_senderless_notices.txt")) {
            var parser = SmsTemplateLoader.load(templates);
            var lines = new String(fixtures.readAllBytes(), StandardCharsets.UTF_8).lines().toList();
            assertEquals(9, lines.size());
            for (String line : lines) {
                var fields = line.split("\\|", 6);
                String body = fields[5].substring(fields[5].indexOf(": ") + 2);
                var expected = new Parsed(new BigDecimal(fields[2]),
                        fields[3].isEmpty() ? null : java.time.LocalDate.parse(fields[3]),
                        Direction.valueOf(fields[1]), fields[4].isEmpty() ? null : fields[4]);
                for (String message : new String[]{fields[5], body, "Fictional Bank: " + body}) {
                    var analysis = SmsPasteInput.analyze(parser, message, () -> false);
                    assertEquals(fields[0], expected, analysis.result());
                    org.junit.Assert.assertTrue(fields[0], analysis.usesSourceHash());
                }
            }
        }
    }

    @Test public void rejectsNonTransactionsAndKeepsMalformedFinancialNoticesOutOfPrefill() throws IOException {
        try (var in = getClass().getResourceAsStream("/sms/fictional_formats.json")) {
            var parser = SmsTemplateLoader.load(in);
            for (String text : new String[]{"OTP: 123456", "Fictional Bank: Promotional offer",
                    "Bank: Online payment failed. Amount Rs. 400.00.",
                    "Bank: Available balance Rs. 400.00.",
                    "Please transfer Rs. 400.00 or LKR 800.00."}) {
                org.junit.Assert.assertTrue(SmsPasteInput.analyze(parser, text, () -> false).rejected());
            }
            for (String text : new String[]{"ATM withdrawal Rs. 500.00 from A/C XX1234 on 2026-02-30.",
                    "ATM withdrawal Rs. 500.00 from A/C XX1234 on 2026-12-01 24:15.",
                    "Transfer debit Rs. 500.00 from A/C XX1234 on 2026-12-01. Fee Rs. 3,00.00.",
                    "Purchase of LKR 500.00 at STORE LKR 200.00 using card XX1234 on 2026-12-01."}) {
                assertEquals(new ManualReview(Reason.UNKNOWN_FORMAT), SmsPasteInput.parse(parser, text, () -> false));
            }
        }
    }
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
