package lk.finora.app.sms;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.ResolverStyle;
import java.util.function.BooleanSupplier;
import java.util.regex.Pattern;

import lk.finora.app.sms.SmsParseResult.Direction;
import lk.finora.app.sms.SmsParseResult.ManualReview;
import lk.finora.app.sms.SmsParseResult.Parsed;
import lk.finora.app.sms.SmsParseResult.Reason;
import lk.finora.app.sms.SmsTemplate.NumberStyle;

/**
 * HNB card alerts (T76): "HNB SMS ALERT:INTERNET", "HNB SMS ALERT: PURCHASE" and "TRANSACTION REVERSAL".
 * Senderless Paste only. The masked account, balance and time are validated and then dropped.
 * Non-LKR amounts go to manual review: the LKR charge is not in the message.
 */
public final class SmsHnbAlert {
    private static final String DECIMAL = "[0-9,]{1,17}(?:\\.[0-9]{1,2})?";
    private static final Pattern ALERT = Pattern.compile(
            "(?:HNB SMS ALERT: ?(?<kind>INTERNET|PURCHASE)|(?<reversal>TRANSACTION REVERSAL)),"
                    + " (?<label>Account|Debit account|Credit account):(?<account>[0-9]{2,6}\\*{2,8}[0-9]{2,6}),"
                    + "Location:(?<merchant>[^,\\r\\n]{1,80}), (?<country>[A-Z]{2}),"
                    + "Amount(?<approx>\\(Approx\\.\\))?:(?<amount>" + DECIMAL + ") (?<currency>[A-Z]{3}),"
                    + "Av\\.Bal:(?<balance>" + DECIMAL + ") LKR,"
                    + "Date:(?<date>[0-9]{2}\\.[0-9]{2}\\.[0-9]{2}),Time:(?<time>[0-9]{2}:[0-9]{2}),"
                    + " ?Hot ?Line:[0-9]{10}[ \\t]*\\|?[ \\t]*");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd.MM.uu")
            .withResolverStyle(ResolverStyle.STRICT);
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm")
            .withResolverStyle(ResolverStyle.STRICT);

    private SmsHnbAlert() {}

    /** Returns {@link Parsed}, a {@link ManualReview} for a recognised but unusable alert, or null. */
    public static SmsParseResult recognize(CharSequence body, BooleanSupplier cancelled) {
        if (body == null || body.length() > 512 || cancelled.getAsBoolean()) return null;
        var match = ALERT.matcher(body.toString().strip());
        if (!match.matches() || cancelled.getAsBoolean()) return null;
        boolean reversal = match.group("reversal") != null;
        String label = match.group("label");
        // A reversal credits the account; a purchase alert never does.
        if (reversal != "Credit account".equals(label)) return null;
        if (reversal == (match.group("approx") != null)) return null;
        if (!"LKR".equals(match.group("currency"))) return new ManualReview(Reason.UNSUPPORTED_CURRENCY);
        var amount = SmsFieldParser.amount(match.group("amount"), NumberStyle.COMMA_GROUPED);
        String balance = match.group("balance");
        if (amount == null || (SmsFieldParser.amount(balance, NumberStyle.COMMA_GROUPED) == null
                && !balance.matches("0(?:\\.0{1,2})?"))) return new ManualReview(Reason.INVALID_FIELDS);
        LocalDate date;
        try {
            date = LocalDate.parse(match.group("date"), DATE);
            LocalTime.parse(match.group("time"), TIME);
        } catch (DateTimeException invalid) {
            return new ManualReview(Reason.INVALID_FIELDS);
        }
        String merchant = match.group("merchant").strip().replaceAll(" {2,}", " ");
        if (merchant.isEmpty() || !SmsFieldParser.validMerchant(merchant)) {
            return new ManualReview(Reason.INVALID_FIELDS);
        }
        return new Parsed(amount, date, reversal ? Direction.CREDIT : Direction.DEBIT, merchant);
    }
}
