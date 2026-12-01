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
    private static final String MONEY = "(?:Rs\\.?|LKR) ?";
    private static final String DECIMAL = "[0-9,]{1,17}(?:\\.[0-9]{1,2})?";
    private static final String AMOUNT = MONEY + "(?<amount>" + DECIMAL + ")";
    private static final String ACCOUNT = "(?<account>[A-Za-z0-9* -]{4,40}?)";
    private static final String CALENDAR = "(?:[0-9]{4}-[0-9]{2}-[0-9]{2}|[0-9]{2}/[0-9]{2}/[0-9]{4})";
    private static final String DATE = " on (?<date>" + CALENDAR + ")"
            + "(?: (?<time>[0-9]{2}:[0-9]{2}))?";
    private static final String OPTIONAL_DATE = "(?:" + DATE + ")?";
    private static final Pattern LABEL = Pattern.compile("^[\\p{L}][\\p{L}0-9 .&'’/-]{0,47}: ");
    private static final Pattern NON_TRANSACTION = Pattern.compile(
            "(?i)(?:\\b(?:OTP|one[- ]time password|verification code|promotional offer)\\b"
            + "|\\b(?:payment|purchase|transfer|withdrawal|deposit|transaction) (?:has |was )?(?:failed|declined|unsuccessful|pending)\\b"
            + "|\\b(?:failed|declined|pending|reversed|cancelled) (?:payment|purchase|transfer|withdrawal|deposit|transaction)\\b"
            + "|^\\[?(?:available balance|balance available|avail bal|av_bal|ledger balance|balance inquiry)\\b"
            + "|^(?:please |kindly )?(?:pay|send|transfer|deposit) " + MONEY + ")");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm")
            .withResolverStyle(ResolverStyle.STRICT);
    private static final DateTimeFormatter DAY_FIRST = DateTimeFormatter.ofPattern("dd/MM/uuuu")
            .withResolverStyle(ResolverStyle.STRICT);
    private static final Pattern ACCOUNT_SEGMENTS = Pattern.compile("[A-Za-z0-9*]+(?:[ -][A-Za-z0-9*]+)*");
    private static final Pattern MASKED_ACCOUNT = Pattern.compile("[A-Za-z0-9]{0,22}[Xx*]{2,16}[0-9]{2,4}");
    private static final Pattern GREETING = Pattern.compile(
            "^(?:Dear Sir/Madam, ?)?Your (?:A/C|account|card) " + ACCOUNT
                    + " has been (?<direction>debited|credited) by " + AMOUNT, Pattern.CASE_INSENSITIVE);
    private static final Pattern DETAIL = Pattern.compile(
            "(?<description>[A-Za-z]{1,16}(?:[ /][A-Za-z]{1,16}){0,5})?"
                    + "(?: ?@ ?(?<time>[0-9]{2}:[0-9]{2}) (?<date>" + CALENDAR + "))?");
    private static final Pattern ACCESSORY = Pattern.compile(
            "(?<open>\\[)?(?<label>Av_Bal|Avail Bal|Available Balance|Balance available|Ledger Balance|Fee|Charge)"
                    + "(?: ?: ?| )" + MONEY + "(?<value>" + DECIMAL + ")"
                    + "(?<generated> at SMS generated)?(?<close>\\])?", Pattern.CASE_INSENSITIVE);
    private static final Pattern REFERENCE = Pattern.compile(
            "Ref(?:erence)?(?: No)?(?: ?: ?| )[A-Z0-9-]{1,32}", Pattern.CASE_INSENSITIVE);
    private static final Pattern UNSAFE_DESCRIPTION = Pattern.compile(
            "(?i)\\b(?:failed|declined|reversed|reversal|pending|cancelled|canceled|unsuccessful|promotion|offer|otp"
                    + ")\\b");
    private static final Pattern CREDIT_WORD = Pattern.compile("(?i)\\bcredit(?:ed)?\\b");
    private static final Pattern DEBIT_WORD = Pattern.compile("(?i)\\bdebit(?:ed)?\\b");

    private record Grammar(Pattern structure, Direction direction, boolean merchant) {}

    private static final List<Grammar> GRAMMARS = List.of(
            grammar("Cash deposit of " + AMOUNT + " credited to A/C " + ACCOUNT + OPTIONAL_DATE, Direction.CREDIT, false),
            grammar("ATM withdrawal " + AMOUNT + " from A/C " + ACCOUNT + OPTIONAL_DATE, Direction.DEBIT, false),
            grammar("Purchase of " + AMOUNT + " at (?<merchant>[^.\\r\\n]{1,100}) using card " + ACCOUNT + OPTIONAL_DATE,
                    Direction.DEBIT, true),
            grammar("Online payment of " + AMOUNT + " from account " + ACCOUNT + OPTIONAL_DATE, Direction.DEBIT, false),
            grammar("Transfer debit " + AMOUNT + " from A/C " + ACCOUNT + OPTIONAL_DATE, Direction.DEBIT, false),
            grammar("Your account " + ACCOUNT + " has been credited with " + AMOUNT + " as salary" + OPTIONAL_DATE,
                    Direction.CREDIT, false),
            grammar("Bill payment successful\\. Amount " + AMOUNT + " debited from A/C " + ACCOUNT + OPTIONAL_DATE,
                    Direction.DEBIT, false),
            grammar("Refund of " + AMOUNT + " credited to A/C " + ACCOUNT + OPTIONAL_DATE, Direction.CREDIT, false),
            grammar("Interest credit " + AMOUNT + " to your account " + ACCOUNT + OPTIONAL_DATE, Direction.CREDIT, false));

    private SmsSenderlessNotice() {}

    private static Grammar grammar(String transaction, Direction direction, boolean merchant) {
        return new Grammar(Pattern.compile(transaction + "(?<tail>(?:[.\\[].*|"
                + " (?:Av_Bal|Avail Bal|Available Balance|Balance available|Ledger Balance|Fee|Charge|Ref|Thank You).*)?)",
                Pattern.CASE_INSENSITIVE), direction, merchant);
    }

    public static Parsed recognize(String body, BooleanSupplier cancelled) {
        if (body.length() > 2048) return null;
        String message = withoutLabel(normalize(body));
        for (var grammar : GRAMMARS) {
            if (cancelled.getAsBoolean()) return null;
            var match = grammar.structure().matcher(message);
            if (!match.matches()) continue;
            var amount = SmsFieldParser.amount(match.group("amount"), NumberStyle.COMMA_GROUPED);
            if (amount == null || !maskedAccount(match.group("account")) || !validTrailer(match.group("tail"))) {
                return null;
            }
            String merchant = grammar.merchant() ? match.group("merchant").strip() : null;
            if (merchant != null && (!SmsFieldParser.validMerchant(merchant) || merchant.isBlank()
                    || merchant.matches("(?is).*(?:\\b(?:Rs\\.?|LKR)\\s+[0-9]|[0-9]{6,}).*"))) return null;
            try {
                var date = calendarDate(match.group("date"), match.group("time"));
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
        String message = normalize(body);
        var match = GREETING.matcher(message);
        if (!match.lookingAt() || !maskedAccount(match.group("account"))) return null;
        var amount = SmsFieldParser.amount(match.group("amount"), NumberStyle.COMMA_GROUPED);
        if (amount == null) return null;
        boolean credit = "credited".equalsIgnoreCase(match.group("direction"));
        String tail = message.substring(match.end());
        String detailsStart = tail.stripLeading();
        try {
            LocalDate date = null;
            if (detailsStart.startsWith("(")) {
                int end = detailsStart.indexOf(')');
                if (end < 0 || end > 120) return null;
                var details = DETAIL.matcher(detailsStart.substring(1, end).strip());
                if (!details.matches() || details.group("description") == null && details.group("date") == null) return null;
                String description = details.group("description");
                if (description != null && (UNSAFE_DESCRIPTION.matcher(description).find()
                        || (credit ? DEBIT_WORD : CREDIT_WORD).matcher(description).find())) return null;
                date = calendarDate(details.group("date"), details.group("time"));
                tail = detailsStart.substring(end + 1);
            }
            if (cancelled.getAsBoolean() || !validTrailer(tail)) return null;
            return new Parsed(amount, date, credit ? Direction.CREDIT : Direction.DEBIT, null);
        } catch (DateTimeException invalid) {
            return null;
        }
    }

    private static LocalDate calendarDate(String date, String time) {
        if (time != null) LocalTime.parse(time, TIME);
        if (date == null) return null;
        var parsed = date.contains("/") ? LocalDate.parse(date, DAY_FIRST) : LocalDate.parse(date);
        if (parsed.getYear() < 1000) throw new DateTimeException("Date out of range");
        return parsed;
    }

    private static String normalize(String body) {
        return body.strip().replaceAll("[ \\t\\r\\n]+", " ");
    }

    private static boolean maskedAccount(String account) {
        return ACCOUNT_SEGMENTS.matcher(account).matches()
                && MASKED_ACCOUNT.matcher(account.replace("-", "").replace(" ", "")).matches();
    }

    private static boolean validTrailer(String tail) {
        if (tail.isBlank()) return true;
        boolean separated = tail.startsWith(".") || tail.startsWith(" ") || tail.startsWith("[");
        if (!separated) return false;
        String remaining = tail.strip();
        int seen = 0;
        while (!remaining.isEmpty()) {
            if (remaining.startsWith(".")) remaining = remaining.substring(1).stripLeading();
            if (remaining.isEmpty() || remaining.equalsIgnoreCase("Thank You.")) return true;
            var field = ACCESSORY.matcher(remaining);
            var reference = REFERENCE.matcher(remaining);
            int role;
            int end;
            if (field.lookingAt()) {
                String label = field.group("label").toLowerCase(java.util.Locale.ROOT);
                role = switch (label) {
                    case "fee", "charge" -> 1;
                    case "ledger balance" -> 2;
                    default -> 4;
                };
                if ((field.group("open") == null) != (field.group("close") == null)
                        || field.group("generated") != null && (role == 1 || field.group("open") == null)
                        || !validAccessory(field.group("value"))) return false;
                end = field.end();
            } else if (reference.lookingAt()) {
                role = 8;
                end = reference.end();
            } else {
                return false;
            }
            if ((seen & role) != 0) return false;
            seen |= role;
            remaining = remaining.substring(end);
            if (!remaining.isEmpty() && !remaining.startsWith(".") && !remaining.startsWith(" ")
                    && !remaining.startsWith("[")) return false;
            remaining = remaining.stripLeading();
        }
        return true;
    }

    private static String withoutLabel(String body) {
        return LABEL.matcher(body.strip()).replaceFirst("");
    }

    private static boolean validAccessory(String value) {
        return value == null || value.matches("0(?:\\.0{1,2})?")
                || SmsFieldParser.amount(value, NumberStyle.COMMA_GROUPED) != null;
    }
}
