package lk.finora.app.sms;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.ResolverStyle;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.regex.Pattern;

import lk.finora.app.sms.SmsParseResult.Direction;
import lk.finora.app.sms.SmsParseResult.Parsed;
import lk.finora.app.sms.SmsTemplate.NumberStyle;

/** English senderless structures from the D81 synthetic fixture batch. */
public final class SmsSenderlessNotice {
    private static final String MONEY = "(?:Rs\\. |LKR )";
    private static final String DECIMAL = "[0-9,]{1,17}(?:\\.[0-9]{1,2})?";
    private static final String AMOUNT = MONEY + "(?<amount>" + DECIMAL + ")";
    private static final String MASK = "[Xx*]{2,16}[0-9]{3,4}";
    private static final String DATE = " on (?<date>[0-9]{4}-[0-9]{2}-[0-9]{2})"
            + "(?: (?<time>[0-9]{2}:[0-9]{2}))?";
    private static final String OPTIONAL_DATE = "(?:" + DATE + ")?";
    private static final String FEE = "(?: Fee " + MONEY + "(?<fee>" + DECIMAL + ")\\.)?";
    private static final String BALANCE = "(?: Available balance " + MONEY + "(?<balance>" + DECIMAL + ")\\.)?";
    private static final Pattern LABEL = Pattern.compile("^[\\p{L}][\\p{L}0-9 .&'’/-]{0,47}: ");
    private static final Pattern NON_TRANSACTION = Pattern.compile(
            "(?i)(?:\\b(?:OTP|one[- ]time password|verification code|promotional offer)\\b"
            + "|\\b(?:payment|purchase|transfer|withdrawal|deposit|transaction) (?:has |was )?(?:failed|declined|unsuccessful|pending)\\b"
            + "|^(?:available balance|balance available|balance inquiry)\\b"
            + "|^(?:please |kindly )?(?:pay|send|transfer|deposit) " + MONEY + ")");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm")
            .withResolverStyle(ResolverStyle.STRICT);
    private static final DateTimeFormatter DAY_FIRST = DateTimeFormatter.ofPattern("dd/MM/uuuu")
            .withResolverStyle(ResolverStyle.STRICT);
    private static final Pattern ACCOUNT_SEGMENTS = Pattern.compile("[A-Za-z0-9*]+(?:[ -][A-Za-z0-9*]+)*");
    private static final Pattern MASKED_ACCOUNT = Pattern.compile("[A-Za-z0-9]{0,22}[Xx*]{2,16}[0-9]{2,4}");
    private static final Pattern GREETING = Pattern.compile(
            "Dear Sir/Madam,[ \\t]{0,2}Your A/C (?<account>[A-Za-z0-9* -]{4,40})"
                    + " has been (?<direction>debited|credited) by " + AMOUNT
                    + " \\((?<description>[A-Za-z]{1,16}(?: [A-Za-z]{1,16}){0,3}) Transaction[ \\t]{0,2}"
                    + "@[ \\t]{0,2}(?<time>[0-9]{2}:[0-9]{2}) (?<date>[0-9]{2}/[0-9]{2}/[0-9]{4})"
                    + "\\)\\.[ \\t]{0,2}Thank You\\.", Pattern.CASE_INSENSITIVE);
    private static final Pattern UNSAFE_DESCRIPTION = Pattern.compile(
            "(?i)\\b(?:failed|declined|reversed|reversal|pending|cancelled|canceled|unsuccessful|promotion|offer|otp"
                    + "|credit|credited|debit|debited)\\b");

    private record Grammar(Pattern structure, Direction direction, boolean merchant) {}

    private static final List<Grammar> GRAMMARS = List.of(
            grammar("Cash deposit of " + AMOUNT + " credited to A/C " + MASK + DATE, Direction.CREDIT, false),
            grammar("ATM withdrawal " + AMOUNT + " from A/C " + MASK + DATE, Direction.DEBIT, false),
            grammar("Purchase of " + AMOUNT + " at (?<merchant>[^.\\r\\n]{1,100}) using card " + MASK + DATE,
                    Direction.DEBIT, true),
            grammar("Online payment of " + AMOUNT + " from account " + MASK + OPTIONAL_DATE, Direction.DEBIT, false),
            grammar("Transfer debit " + AMOUNT + " from A/C " + MASK + DATE, Direction.DEBIT, false),
            grammar("Your account " + MASK + " has been credited with " + AMOUNT + " as salary" + DATE,
                    Direction.CREDIT, false),
            grammar("Bill payment successful\\. Amount " + AMOUNT + " debited from A/C " + MASK + OPTIONAL_DATE,
                    Direction.DEBIT, false),
            grammar("Refund of " + AMOUNT + " credited to A/C " + MASK + DATE, Direction.CREDIT, false),
            grammar("Interest credit " + AMOUNT + " to your account " + MASK + DATE, Direction.CREDIT, false));

    private SmsSenderlessNotice() {}

    private static Grammar grammar(String transaction, Direction direction, boolean merchant) {
        return new Grammar(Pattern.compile(transaction + "\\." + FEE + BALANCE), direction, merchant);
    }

    public static Parsed recognize(String body, BooleanSupplier cancelled) {
        if (body.length() > 2048) return null;
        String message = withoutLabel(body);
        for (var grammar : GRAMMARS) {
            if (cancelled.getAsBoolean()) return null;
            var match = grammar.structure().matcher(message);
            if (!match.matches()) continue;
            var amount = SmsFieldParser.amount(match.group("amount"), NumberStyle.COMMA_GROUPED);
            if (amount == null || !validAccessory(match.group("fee")) || !validAccessory(match.group("balance"))) {
                return null;
            }
            String merchant = grammar.merchant() ? match.group("merchant").strip() : null;
            if (merchant != null && (!SmsFieldParser.validMerchant(merchant) || merchant.isBlank()
                    || merchant.matches("(?is).*(?:\\b(?:Rs\\.?|LKR)\\s+[0-9]|[0-9]{6,}).*"))) return null;
            try {
                var date = match.group("date") == null ? null : LocalDate.parse(match.group("date"));
                if (date != null && date.getYear() < 1000) return null;
                if (match.group("time") != null) LocalTime.parse(match.group("time"), TIME);
                return new Parsed(amount, date, grammar.direction(), merchant);
            } catch (DateTimeException invalid) {
                return null;
            }
        }
        return null;
    }

    public static boolean isNonTransaction(String body) {
        return body.length() <= 2048 && (NON_TRANSACTION.matcher(body.strip()).find()
                || NON_TRANSACTION.matcher(withoutLabel(body)).find());
    }

    /** A complete, disjoint structure that can share the bundled templates' "Dear " prefix. */
    public static Parsed recognizeGreeting(String body, BooleanSupplier cancelled) {
        if (body.length() > 2048 || cancelled.getAsBoolean()) return null;
        var match = GREETING.matcher(body.strip());
        if (!match.matches() || UNSAFE_DESCRIPTION.matcher(match.group("description")).find()
                || cancelled.getAsBoolean()) return null;
        String account = match.group("account");
        if (!ACCOUNT_SEGMENTS.matcher(account).matches()
                || !MASKED_ACCOUNT.matcher(account.replace("-", "").replace(" ", "")).matches()) return null;
        var amount = SmsFieldParser.amount(match.group("amount"), NumberStyle.COMMA_GROUPED);
        if (amount == null) return null;
        try {
            LocalTime.parse(match.group("time"), TIME);
            var date = LocalDate.parse(match.group("date"), DAY_FIRST);
            if (date.getYear() < 1000) return null;
            return new Parsed(amount, date, "credited".equalsIgnoreCase(match.group("direction"))
                    ? Direction.CREDIT : Direction.DEBIT, null);
        } catch (DateTimeException invalid) {
            return null;
        }
    }

    private static String withoutLabel(String body) {
        return LABEL.matcher(body.strip()).replaceFirst("");
    }

    private static boolean validAccessory(String value) {
        return value == null || value.matches("0(?:\\.0{1,2})?")
                || SmsFieldParser.amount(value, NumberStyle.COMMA_GROUPED) != null;
    }
}
