package lk.finora.api.support;

import java.text.Normalizer;
import java.util.regex.Pattern;
import lk.finora.api.common.error.ApiException;
import lk.finora.api.common.error.ErrorCodes;
import org.springframework.http.HttpStatus;

/**
 * T79 free-text guard for support chat (D84). Text that looks like an account or card number, a one-time code,
 * a password or a pasted bank SMS is rejected, never stored or redacted: the user edits and sends again.
 * Rules 1 and 4: staff must not receive SMS text or financial identifiers.
 */
final class SupportText {
    static final int MAX_SUBJECT = 120;
    static final int MAX_BODY = 1000;

    /** Eight or more digits, allowing single spaces, hyphens or dots between them. */
    private static final Pattern LONG_NUMBER = Pattern.compile("\\d(?:[ .-]?\\d){7,}");
    /** A short code next to a word that names a secret. */
    private static final Pattern SECRET_CODE = Pattern.compile(
            "(?i)\\b(?:otp|pin|cvv|cvc|one[- ]?time (?:password|code)|verification code|security code)\\b"
                    + "[^\\n\\d]{0,12}\\d{3,}"
                    + "|\\d{3,}[^\\n\\d]{0,6}\\b(?:is (?:my|the) )?(?:otp|pin)\\b");
    private static final Pattern PASSWORD = Pattern.compile(
            "(?i)\\b(?:password|passcode|pwd)\\b\\s*(?:is|:|=|-)\\s*\\S+");
    /** Bank alert wording: an amount plus balance or account words. */
    private static final Pattern SMS_AMOUNT = Pattern.compile("(?i)(?:\\b(?:rs|lkr)\\.?\\s?\\d|\\d\\s?(?:lkr)\\b)");
    private static final Pattern SMS_WORDS = Pattern.compile(
            "(?i)\\b(?:av(?:ai)?l?\\.?\\s?bal|balance|a/c|acc(?:oun)?t\\s?(?:no|number)?|debited|credited)\\b");

    private SupportText() {}

    static String subject(String value) {
        return check(value, MAX_SUBJECT, false);
    }

    static String body(String value) {
        return check(value, MAX_BODY, true);
    }

    private static String check(String value, int max, boolean multiline) {
        if (value == null) throw ApiException.badRequest("Write a message");
        String text = Normalizer.normalize(value, Normalizer.Form.NFKC).strip();
        if (text.isEmpty()) throw ApiException.badRequest("Write a message");
        if (text.codePointCount(0, text.length()) > max) {
            throw ApiException.badRequest("Keep it under " + max + " characters");
        }
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (Character.isISOControl(c) && !(multiline && c == '\n')) {
                throw ApiException.badRequest("Remove special characters");
            }
        }
        if (LONG_NUMBER.matcher(text).find() || SECRET_CODE.matcher(text).find() || PASSWORD.matcher(text).find()
                || (SMS_AMOUNT.matcher(text).find() && SMS_WORDS.matcher(text).find())) {
            throw new ApiException(ErrorCodes.SENSITIVE_TEXT, HttpStatus.BAD_REQUEST,
                    "Remove account or card numbers, codes, passwords and SMS text");
        }
        return text;
    }
}
