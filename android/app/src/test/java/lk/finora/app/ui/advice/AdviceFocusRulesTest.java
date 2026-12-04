package lk.finora.app.ui.advice;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import com.google.gson.Gson;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;

import org.junit.Test;

import lk.finora.app.R;
import lk.finora.app.data.repo.MonthlyRepository.Advice;
import lk.finora.app.data.repo.MonthlyRepository.Button;
import lk.finora.app.data.repo.MonthlyRepository.Fact;
import lk.finora.app.data.repo.MonthlyRepository.Focus;
import lk.finora.app.data.repo.MonthlyRepository.Item;

/** T80.7: focus card, "More tips", focus button pre-fill and the kind:"NONE" check-in state. */
public class AdviceFocusRulesTest {
    private static Item item(String id, Fact... facts) { return new Item(id, id + " text", List.of(facts)); }
    private static Fact fact(String key, String value, String unit) {
        return new Fact(key, new BigDecimal(value), unit, "2026-11");
    }
    private static Advice advice(Focus focus, Item... items) {
        return new Advice("2026-11", 5L, "AI", true, List.of(items), null, "MONTHLY", "2026-11-30", null, focus);
    }

    @Test public void opensOnTheLastCompletedMonth() {
        assertEquals(YearMonth.of(2026, 11), AdviceRules.defaultMonth(LocalDate.of(2026, 12, 4)));
        assertEquals(YearMonth.of(2026, 12), AdviceRules.defaultMonth(LocalDate.of(2027, 1, 1)));
    }

    @Test public void focusComesFirstAndTheRestAreTipsInServerOrder() {
        Item win = item("WIN"), cut = item("CUT_WANTS"), salary = item("SALARY_PLAN");
        var data = advice(new Focus("CUT_WANTS", null), win, cut, salary);
        assertSame(cut, AdviceRules.focusItem(data));
        assertEquals(List.of(win, salary), AdviceRules.tips(data));
        // An older server sends no focus: the first item is the focus.
        var old = new Advice("2026-11", 5L, "RULE", false, List.of(win, cut), null);
        assertSame(win, AdviceRules.focusItem(old));
        assertEquals(List.of(cut), AdviceRules.tips(old));
        assertNull(AdviceRules.focusItem(advice(null)));
        assertTrue(AdviceRules.tips(advice(null)).isEmpty());
    }

    @Test public void buttonsNeedAKnownTypeAnIdAndAPositiveAmount() {
        var budget = new Button("SET_BUDGET", 7L, null, new BigDecimal("25500.00"));
        assertSame(budget, AdviceRules.button(advice(new Focus("CUT_WANTS", budget), item("CUT_WANTS"))));
        var goal = new Button("GOAL_TRANSFER", null, 42L, new BigDecimal("15000.50"));
        assertSame(goal, AdviceRules.button(advice(new Focus("GOAL_PLAN", goal), item("GOAL_PLAN"))));
        for (Button bad : List.of(new Button("SET_BUDGET", null, null, BigDecimal.TEN),
                new Button("GOAL_TRANSFER", null, 42L, BigDecimal.ZERO),
                new Button("GOAL_TRANSFER", null, 42L, new BigDecimal("1.005")),
                new Button("DELETE_ACCOUNT", 7L, 42L, BigDecimal.TEN))) {
            assertNull(AdviceRules.button(advice(new Focus("CUT_WANTS", bad), item("CUT_WANTS"))));
        }
        assertNull(AdviceRules.button(advice(new Focus("CUT_WANTS", null), item("CUT_WANTS"))));
    }

    @Test public void buttonAmountIsTypedIntoTheFormAsTheUserWouldTypeIt() {
        assertEquals("25500", AdviceRules.formAmount(new BigDecimal("25500.00")));
        assertEquals("15000.50", AdviceRules.formAmount(new BigDecimal("15000.5")));
        assertEquals("100", AdviceRules.formAmount(new BigDecimal("1E+2")));
    }

    @Test public void decodesNoneAndTheFocusButtonFromTheApi() {
        var none = new Gson().fromJson("""
                {"month":"2026-12","id":null,"source":"RULE","verified":false,"items":[],"rating":null,
                 "kind":"NONE","dataThrough":null,"checkInFrom":"2026-12-15","focus":null}
                """, Advice.class);
        assertTrue(AdviceRules.none(none));
        assertEquals("2026-12-15", none.checkInFrom());
        assertNull(AdviceRules.focusItem(none));

        var monthly = new Gson().fromJson("""
                {"month":"2026-11","id":9,"source":"RULE","verified":false,"rating":null,"kind":"MONTHLY",
                 "dataThrough":"2026-11-30","checkInFrom":null,
                 "focus":{"actionId":"CUT_WANTS","button":{"type":"SET_BUDGET","categoryId":7,"amount":25500.00}},
                 "items":[{"actionId":"CUT_WANTS","text":"Shopping came to LKR 30,000 in November.",
                   "numbers":[{"factKey":"TOP_WANT_1_SPEND","value":30000.00,"unit":"LKR","period":"2026-11"}]}]}
                """, Advice.class);
        var button = AdviceRules.button(monthly);
        assertEquals("SET_BUDGET", button.type());
        assertEquals(Long.valueOf(7), button.categoryId());
        assertNull(button.goalId());
        assertEquals("25500", AdviceRules.formAmount(button.amount()));
        assertEquals("2026-11-30", monthly.dataThrough());
        assertEquals(monthly, monthly.withRating(null));
        assertEquals(Integer.valueOf(4), monthly.withRating(4).rating());
        assertEquals("MONTHLY", monthly.withRating(4).kind());
    }

    @Test public void countAndDaysFiguresAndTheNewSections() {
        assertEquals(R.string.advice_unit_count, AdviceRules.unitLabel("COUNT"));
        assertEquals(R.string.advice_unit_days, AdviceRules.unitLabel("DAYS"));
        assertEquals(R.string.advice_unit_percent, AdviceRules.unitLabel("PERCENT"));
        assertEquals(0, AdviceRules.unitLabel("LKR"));
        assertEquals("12", AdviceRules.plain(new BigDecimal("12.00")));
        assertEquals(R.string.advice_section_win, AdviceRules.section("WIN"));
        assertEquals(0, AdviceRules.section("BUILD_RECORDING_HABIT"));
    }

    @Test public void sinhalaCatalogueTextOnlyForTheExactV2Facts() {
        assertEquals(R.string.advice_action_habit, AdviceRules.localCatalogue(
                item("BUILD_RECORDING_HABIT", fact("RECORDED_TRANSACTIONS", "4", "COUNT"))));
        assertEquals(R.string.advice_action_keep_going, AdviceRules.localCatalogue(item("KEEP_GOING")));
        assertEquals(R.string.advice_action_reserve_start, AdviceRules.localCatalogue(item("BUILD_EMERGENCY_BUFFER",
                fact("EMERGENCY_RESERVE", "1000", "LKR"), fact("EMERGENCY_STEP_AMOUNT", "9000", "LKR"),
                fact("SAVINGS_TARGET", "5000", "LKR"))));
        // The D58 reserve item (next target, not the step) keeps its existing Sinhala string.
        assertEquals(0, AdviceRules.localCatalogue(item("BUILD_EMERGENCY_BUFFER",
                fact("EMERGENCY_RESERVE", "1000", "LKR"), fact("EMERGENCY_NEXT_TARGET", "10000", "LKR"))));
        assertEquals(0, AdviceRules.localCatalogue(new Item("REVIEW_UNMARKED_LOAN_BILLS",
                "Loan bills totaling LKR 5000.00 are not marked paid.", List.of(fact("UNMARKED_LOAN_BILLS", "5000", "LKR")))));
        assertEquals(R.string.advice_action_loan_v2, AdviceRules.localCatalogue(new Item("REVIEW_UNMARKED_LOAN_BILLS",
                "Loan bills of LKR 5,000 are not marked as paid yet.", List.of(fact("UNMARKED_LOAN_BILLS", "5000", "LKR")))));
    }
}
