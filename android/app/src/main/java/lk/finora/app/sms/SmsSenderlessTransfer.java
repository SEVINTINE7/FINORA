package lk.finora.app.sms;

import java.util.function.BooleanSupplier;
import java.util.regex.Pattern;

import lk.finora.app.sms.SmsParseResult.Direction;
import lk.finora.app.sms.SmsParseResult.Parsed;
import lk.finora.app.sms.SmsTemplate.NumberStyle;

/** Strict senderless transfer grammar. The bank name in the body is an inference. */
public final class SmsSenderlessTransfer {
    private static final String MONEY = "([0-9,]{1,17}(?:\\.[0-9]{1,2})?)";
    private static final Pattern TRANSFER = Pattern.compile(
            "Transfer (Credit|Debit) Rs " + MONEY
                    + " (To|From) A/C No [Xx*]{4,16}([0-9]{3,4})\\. Balance available Rs " + MONEY
                    + " - Thank you for banking with ([A-Z][A-Z0-9]{1,11})");

    private SmsSenderlessTransfer() {}

    public record Match(Parsed transaction, String inferredBank, String maskedSuffix) {
        @Override public String toString() { return "SenderlessTransferMatch"; }
    }

    public static Match recognize(CharSequence body, BooleanSupplier cancelled) {
        if (body == null || body.length() > 2048 || cancelled.getAsBoolean()) return null;
        var match = TRANSFER.matcher(body);
        if (!match.matches() || cancelled.getAsBoolean()) return null;
        boolean credit = "Credit".equals(match.group(1));
        if (credit != "To".equals(match.group(3))) return null;
        var amount = SmsFieldParser.amount(match.group(2), NumberStyle.COMMA_GROUPED);
        var balance = match.group(5);
        if (amount == null || (SmsFieldParser.amount(balance, NumberStyle.COMMA_GROUPED) == null
                && !balance.matches("0(?:\\.0{1,2})?"))) return null;
        return new Match(new Parsed(amount, null, credit ? Direction.CREDIT : Direction.DEBIT, null),
                match.group(6), match.group(4));
    }
}
