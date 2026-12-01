package lk.finora.app.ui.sms;

import java.util.function.BooleanSupplier;

import lk.finora.app.sms.SmsParseResult;
import lk.finora.app.sms.SmsParser;
import lk.finora.app.sms.SmsSenderlessTransfer;

final class SmsPasteInput {
    private SmsPasteInput() {}

    static SmsParseResult parse(SmsParser parser, CharSequence message, BooleanSupplier cancelled) {
        // Clipboard text carries neither a trusted sender nor a receipt timestamp.
        var parsed = parser.parse(null, null, message, cancelled);
        if (parser.approvedSenderIds().isEmpty()
                || !(parsed instanceof SmsParseResult.ManualReview review)
                || review.reason() != SmsParseResult.Reason.UNKNOWN_FORMAT) return parsed;
        var transfer = SmsSenderlessTransfer.recognize(message, cancelled);
        return cancelled.getAsBoolean() ? new SmsParseResult.ManualReview(SmsParseResult.Reason.CANCELLED)
                : transfer == null ? parsed : transfer.transaction();
    }
}
