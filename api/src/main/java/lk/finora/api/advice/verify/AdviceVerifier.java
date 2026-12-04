package lk.finora.api.advice.verify;

import java.math.BigDecimal;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import lk.finora.api.advice.ai.AdviceItem;
import lk.finora.api.advice.ai.FactKey;
import lk.finora.api.advice.ai.FactSheet;
import lk.finora.api.advice.rules.RuleAdviceEngine;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * T25 catalogue actions must match the eligible rule text exactly. D58 coaching sections may be worded freely, but
 * every number in their text must, in order, equal a listed fact that the server calculated (same key, unit and
 * period), all eligible sections must be present, and unsafe phrasing is rejected. Semantic accuracy of free wording
 * is not claimed beyond these checks.
 */
public final class AdviceVerifier {
    public enum Reason { ACCEPTED, MALFORMED_JSON, INVALID_SHAPE, UNKNOWN_ACTION, DUPLICATE_ACTION,
        UNSUPPORTED_CLAIM, FACT_MISMATCH, WRONG_UNIT_OR_PERIOD, TEXT_NUMBER_MISMATCH, PROVIDER_FAILURE,
        MISSING_SECTION, UNSAFE_TEXT }
    public record Verdict(boolean verified, Reason reason, List<AdviceItem> advice) {
        static Verdict reject(Reason reason) { return new Verdict(false, reason, List.of()); }
    }
    /**
     * T80.6 result: advice = the eligible items in order, each the verified provider section or, when that
     * section failed or was missing, its rule template. failedSections maps an action id to its reason.
     */
    public record PlanVerdict(boolean verified, Reason reason, List<AdviceItem> advice, Map<String, Reason> failedSections) {
        public PlanVerdict { failedSections = Map.copyOf(failedSections); advice = List.copyOf(advice); }
        static PlanVerdict reject(Reason reason) { return new PlanVerdict(false, reason, List.of(), Map.of()); }
    }
    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger(AdviceVerifier.class);
    /** T80.6 soft tone check: logged only, never a fallback. */
    private static final Pattern BLAME = Pattern.compile("(?i)overspen|failure|\\bfail(?:ed)?\\b|waste|\\bbad\\b|\\bmust\\b|should have");
    private final JsonMapper mapper = JsonMapper.builder().enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS).build();
    private static final Pattern NUMBER = Pattern.compile("[0-9]+(?:\\.[0-9]+)?");
    /** Free-text numbers may use thousands separators: 9,625 or 54,900.00. */
    private static final Pattern FREE_NUMBER = Pattern.compile(
            "(?:([\\p{Pd}\\u2212+])[\\p{Z}\\p{Cf}]*)?([0-9]{1,3}(?:,[0-9]{3})+(?:\\.[0-9]+)?|[0-9]+(?:\\.[0-9]+)?)");
    private static final int MAX_SECTION_TEXT = 1200;
    /** Products, borrowing, guarantees, links and cuts to essential (need) categories are never allowed. */
    private static final Pattern UNSAFE = Pattern.compile("(?i)guarantee|risk[- ]free|crypto|stock|shares|invest|"
            + "borrow|take (?:out )?a loan|new loan|credit card|lottery|gambl|https?:|www\\.|@|"
            + "\\b(?:cut|reduce|lower|stop|skip|drop)\\b[^.,;]{0,30}\\b(?:food(?! delivery)|groceries|transport|rent|"
            + "utilities|mobile/internet|health|medicine|education|loan payment)\\b");

    public Verdict verify(String reply, FactSheet facts) {
        if (reply == null || reply.length() > 16000) return Verdict.reject(Reason.INVALID_SHAPE);
        try {
            JsonNode root = mapper.readTree(reply);
            if (root != null && root.isObject()) {
                if (!root.propertyNames().equals(Set.of("advice"))) return Verdict.reject(Reason.INVALID_SHAPE);
                root = root.get("advice");
            }
            if (root == null || !root.isArray() || root.isEmpty() || root.size() > 12) return Verdict.reject(Reason.INVALID_SHAPE);
            List<AdviceItem> ordered = RuleAdviceEngine.generate(facts);
            Map<String, AdviceItem> eligible = ordered.stream().collect(Collectors.toMap(AdviceItem::actionId, a -> a));
            Set<String> seen = new HashSet<>();
            List<AdviceItem> accepted = new ArrayList<>();
            for (JsonNode item : root) {
                if (!item.isObject() || !item.propertyNames().equals(Set.of("actionId", "text", "numbers"))
                        || !item.path("actionId").isString() || !item.path("text").isString()
                        || !item.path("numbers").isArray()) return Verdict.reject(Reason.INVALID_SHAPE);
                String id = item.get("actionId").asString();
                AdviceItem expected = eligible.get(id);
                if (expected == null) return Verdict.reject(Reason.UNKNOWN_ACTION);
                if (!seen.add(id)) return Verdict.reject(Reason.DUPLICATE_ACTION);
                if (RuleAdviceEngine.SECTIONS.contains(id)) {
                    Object section = section(id, item.get("text").asString(), item.get("numbers"), facts);
                    if (section instanceof Reason failure) return Verdict.reject(failure);
                    accepted.add((AdviceItem) section);
                    continue;
                }
                // Provisional claim verification is deliberately exact; a new guarantee/forecast cannot slip through.
                if (!expected.text().equals(item.get("text").asString())) return Verdict.reject(Reason.UNSUPPORTED_CLAIM);
                JsonNode numbers = item.get("numbers");
                if (numbers.size() != expected.numbers().size()) return Verdict.reject(Reason.FACT_MISMATCH);
                List<BigDecimal> tokens = NUMBER.matcher(expected.text()).results().map(r -> new BigDecimal(r.group())).toList();
                if (tokens.size() != numbers.size()) return Verdict.reject(Reason.TEXT_NUMBER_MISMATCH);
                for (int j = 0; j < numbers.size(); j++) {
                    JsonNode n = numbers.get(j);
                    var canonical = expected.numbers().get(j);
                    if (!n.isObject() || !n.propertyNames().equals(Set.of("factKey", "value", "unit", "period"))
                            || !n.path("factKey").isString() || !n.path("value").isNumber()
                            || !n.path("unit").isString() || !n.path("period").isString()) return Verdict.reject(Reason.INVALID_SHAPE);
                    if (!"LKR".equals(n.get("unit").asString()) || !facts.month().equals(n.get("period").asString()))
                        return Verdict.reject(Reason.WRONG_UNIT_OR_PERIOD);
                    if (!canonical.factKey().name().equals(n.get("factKey").asString())) return Verdict.reject(Reason.FACT_MISMATCH);
                    BigDecimal amount = n.get("value").decimalValue();
                    try { amount.setScale(2, java.math.RoundingMode.UNNECESSARY); }
                    catch (ArithmeticException precision) { return Verdict.reject(Reason.FACT_MISMATCH); }
                    if (amount.compareTo(canonical.value()) != 0 || amount.compareTo(facts.facts().get(canonical.factKey())) != 0)
                        return Verdict.reject(Reason.FACT_MISMATCH);
                    if (amount.compareTo(tokens.get(j)) != 0) return Verdict.reject(Reason.TEXT_NUMBER_MISMATCH);
                }
                // Return trusted canonical objects, never provider-created text or number objects.
                accepted.add(expected);
            }
            for (AdviceItem expected : ordered) {
                if (RuleAdviceEngine.SECTIONS.contains(expected.actionId()) && !seen.contains(expected.actionId()))
                    return Verdict.reject(Reason.MISSING_SECTION);
            }
            return new Verdict(true, Reason.ACCEPTED, List.copyOf(accepted));
        } catch (RuntimeException invalid) {
            return Verdict.reject(Reason.MALFORMED_JSON);
        }
    }

    /**
     * T80.6: eligible = the server plan (focus first). A failed or missing section is replaced by its rule template;
     * a failed focus, or a structural error, rejects the whole reply. Catalogue items must match exactly.
     */
    public PlanVerdict verifyPlan(String reply, FactSheet facts, List<AdviceItem> eligible) {
        if (eligible.isEmpty()) return PlanVerdict.reject(Reason.INVALID_SHAPE);
        if (reply == null || reply.length() > 16000) return PlanVerdict.reject(Reason.INVALID_SHAPE);
        try {
            JsonNode root = mapper.readTree(reply);
            if (root != null && root.isObject()) {
                if (!root.propertyNames().equals(Set.of("advice"))) return PlanVerdict.reject(Reason.INVALID_SHAPE);
                root = root.get("advice");
            }
            if (root == null || !root.isArray() || root.isEmpty() || root.size() > 12) return PlanVerdict.reject(Reason.INVALID_SHAPE);
            Map<String, AdviceItem> canonical = new LinkedHashMap<>();
            for (AdviceItem item : eligible) canonical.put(item.actionId(), item);
            Map<String, AdviceItem> accepted = new LinkedHashMap<>();
            Map<String, Reason> failed = new LinkedHashMap<>();
            Set<String> seen = new HashSet<>();
            for (JsonNode item : root) {
                if (!item.isObject() || !item.propertyNames().equals(Set.of("actionId", "text", "numbers"))
                        || !item.path("actionId").isString() || !item.path("text").isString()
                        || !item.path("numbers").isArray()) return PlanVerdict.reject(Reason.INVALID_SHAPE);
                String id = item.get("actionId").asString();
                AdviceItem expected = canonical.get(id);
                if (expected == null) return PlanVerdict.reject(Reason.UNKNOWN_ACTION);
                if (!seen.add(id)) return PlanVerdict.reject(Reason.DUPLICATE_ACTION);
                String text = item.get("text").asString();
                Object result = RuleAdviceEngine.SECTIONS.contains(id)
                        ? section(id, text, item.get("numbers"), facts)
                        : catalogue(expected, text, item.get("numbers"), facts);
                if (result instanceof Reason failure) failed.put(id, failure);
                else accepted.put(id, (AdviceItem) result);
            }
            for (AdviceItem expected : eligible) {
                if (RuleAdviceEngine.SECTIONS.contains(expected.actionId()) && !seen.contains(expected.actionId()))
                    failed.put(expected.actionId(), Reason.MISSING_SECTION);
            }
            String focus = eligible.get(0).actionId();
            if (failed.containsKey(focus)) return PlanVerdict.reject(failed.get(focus));
            List<AdviceItem> merged = eligible.stream().map(e -> accepted.getOrDefault(e.actionId(), e)).toList();
            toneCheck(List.copyOf(accepted.values()), eligible);
            return new PlanVerdict(true, Reason.ACCEPTED, merged, failed);
        } catch (RuntimeException invalid) {
            return PlanVerdict.reject(Reason.MALFORMED_JSON);
        }
    }

    /** Exact copy of a fixed item; numbers may be written with thousands separators. */
    private static Object catalogue(AdviceItem expected, String text, JsonNode numbers, FactSheet facts) {
        if (!expected.text().equals(text)) return Reason.UNSUPPORTED_CLAIM;
        if (numbers.size() != expected.numbers().size()) return Reason.FACT_MISMATCH;
        List<BigDecimal> tokens = tokens(Normalizer.normalize(text, Normalizer.Form.NFKC));
        if (tokens.size() != numbers.size()) return Reason.TEXT_NUMBER_MISMATCH;
        for (int j = 0; j < numbers.size(); j++) {
            JsonNode n = numbers.get(j);
            var fact = expected.numbers().get(j);
            if (!n.isObject() || !n.propertyNames().equals(Set.of("factKey", "value", "unit", "period"))
                    || !n.path("factKey").isString() || !n.path("value").isNumber()
                    || !n.path("unit").isString() || !n.path("period").isString()) return Reason.INVALID_SHAPE;
            if (!fact.unit().equals(n.get("unit").asString()) || !facts.month().equals(n.get("period").asString()))
                return Reason.WRONG_UNIT_OR_PERIOD;
            if (!fact.factKey().name().equals(n.get("factKey").asString())) return Reason.FACT_MISMATCH;
            BigDecimal value = n.get("value").decimalValue();
            if (value.compareTo(fact.value()) != 0 || value.compareTo(facts.facts().get(fact.factKey())) != 0)
                return Reason.FACT_MISMATCH;
            if (value.compareTo(tokens.get(j)) != 0) return Reason.TEXT_NUMBER_MISMATCH;
        }
        return expected;
    }

    private static List<BigDecimal> tokens(String normalized) {
        return FREE_NUMBER.matcher(normalized).results().map(r -> {
            String sign = r.group(1);
            return new BigDecimal((sign != null && !sign.equals("+") ? "-" : "") + r.group(2).replace(",", ""));
        }).toList();
    }

    /** Checks the provider-written items; logs only the action id and which checks failed, never the text. */
    private static void toneCheck(List<AdviceItem> written, List<AdviceItem> eligible) {
        for (AdviceItem item : written) {
            List<String> notes = new ArrayList<>();
            if (BLAME.matcher(item.text()).find()) notes.add("BLAME_WORD");
            if (item.text().split("(?<=[.!?])\\s+").length > 5) notes.add("OVER_FIVE_SENTENCES");
            if (!notes.isEmpty()) LOG.info("Advice tone actionId={} checks={}", item.actionId(), notes);
        }
        boolean winEligible = eligible.stream().anyMatch(i -> "WIN".equals(i.actionId()));
        if (winEligible && written.stream().noneMatch(i -> "WIN".equals(i.actionId())))
            LOG.info("Advice tone actionId=WIN checks=[MISSING_WIN]");
    }

    /** Returns the trusted section (provider wording, server-built number facts) or the rejection reason. */
    private static Object section(String id, String text, JsonNode numbers, FactSheet facts) {
        if (text.isBlank() || text.length() > MAX_SECTION_TEXT || text.chars().anyMatch(ch -> ch < 0x20))
            return Reason.INVALID_SHAPE;
        String normalized = Normalizer.normalize(text, Normalizer.Form.NFKC);
        String phraseText = normalized.replaceAll("[\\p{Z}\\p{Pd}]+", " ");
        if (UNSAFE.matcher(phraseText).find()) return Reason.UNSAFE_TEXT;
        List<BigDecimal> tokens = FREE_NUMBER.matcher(normalized).results()
                .map(r -> {
                    String sign = r.group(1);
                    return new BigDecimal((sign != null && !sign.equals("+") ? "-" : "")
                            + r.group(2).replace(",", ""));
                }).toList();
        if (tokens.size() != numbers.size()) return Reason.TEXT_NUMBER_MISMATCH;
        List<AdviceItem.NumberFact> trusted = new ArrayList<>();
        for (int j = 0; j < numbers.size(); j++) {
            JsonNode n = numbers.get(j);
            if (!n.isObject() || !n.propertyNames().equals(Set.of("factKey", "value", "unit", "period"))
                    || !n.path("factKey").isString() || !n.path("value").isNumber()
                    || !n.path("unit").isString() || !n.path("period").isString()) return Reason.INVALID_SHAPE;
            FactKey key;
            try { key = FactKey.valueOf(n.get("factKey").asString()); }
            catch (IllegalArgumentException unknown) { return Reason.FACT_MISMATCH; }
            BigDecimal fact = facts.facts().get(key);
            if (fact == null) return Reason.FACT_MISMATCH;
            if (!key.unit().equals(n.get("unit").asString()) || !facts.month().equals(n.get("period").asString()))
                return Reason.WRONG_UNIT_OR_PERIOD;
            if (n.get("value").decimalValue().compareTo(fact) != 0) return Reason.FACT_MISMATCH;
            if (tokens.get(j).compareTo(fact) != 0) return Reason.TEXT_NUMBER_MISMATCH;
            trusted.add(new AdviceItem.NumberFact(key, fact.setScale(2), key.unit(), facts.month()));
        }
        return new AdviceItem(id, text.strip(), trusted);
    }
}
