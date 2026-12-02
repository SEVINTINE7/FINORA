package lk.finora.app.ui.sms;

import java.util.function.BooleanSupplier;

import lk.finora.app.sms.SmsHnbAlert;
import lk.finora.app.sms.SmsParseResult;
import lk.finora.app.sms.SmsParser;
import lk.finora.app.sms.SmsSenderlessTransfer;
import lk.finora.app.sms.SmsSenderlessNotice;

final class SmsPasteInput {
    private SmsPasteInput() {}

    static SmsParseResult parse(SmsParser parser, CharSequence message, BooleanSupplier cancelled) {
        return analyze(parser, message, cancelled).result();
    }

    record Analysis(SmsParseResult result, boolean usesSourceHash, boolean rejected) {}

    static Analysis analyze(SmsParser parser, CharSequence message, BooleanSupplier cancelled) {
        // Clipboard text carries neither a trusted sender nor a receipt timestamp.
        var parsed = parser.parse(null, null, message, cancelled);
        if (parser.approvedSenderIds().isEmpty()
                || !(parsed instanceof SmsParseResult.ManualReview review)) return new Analysis(parsed, false, false);
        boolean unknown = review.reason() == SmsParseResult.Reason.UNKNOWN_FORMAT;
        if (!unknown && review.reason() != SmsParseResult.Reason.INVALID_FIELDS) {
            return new Analysis(parsed, false, false);
        }
        String text = message.toString();
        if (unknown) {
            var hnb = SmsHnbAlert.recognize(text, cancelled);
            if (hnb instanceof SmsParseResult.Parsed) return new Analysis(hnb, true, false);
            if (hnb != null) return new Analysis(hnb, false, false);
        }
        if (SmsSenderlessNotice.isNonTransaction(text)) return new Analysis(parsed, false, true);
        var recognized = SmsSenderlessNotice.recognizeGreeting(text, cancelled);
        if (unknown && recognized == null) {
            var transfer = SmsSenderlessTransfer.recognize(text, cancelled);
            recognized = transfer == null ? SmsSenderlessNotice.recognize(text, cancelled) : transfer.transaction();
        }
        if (cancelled.getAsBoolean()) {
            return new Analysis(new SmsParseResult.ManualReview(SmsParseResult.Reason.CANCELLED), false, false);
        }
        return recognized == null ? new Analysis(parsed, false, false) : new Analysis(recognized, true, false);
    }
}
