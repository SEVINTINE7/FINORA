package lk.finora.app.ui.advice;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.google.gson.Gson;

import java.time.LocalDate;
import java.util.List;

import org.junit.Test;

import lk.finora.app.data.repo.MonthlyRepository.Advice;
import lk.finora.app.data.repo.MonthlyRepository.Notice;

/** T80.9/D87: refresh only for completed months, the copy text and the once-a-month Home notice. */
public class AdviceRefreshRulesTest {
    private static Advice advice(String kind, Long id, Integer left) {
        return new Advice("2026-11", id, "AI", true, List.of(), null, kind, "2026-11-30", null, null, left, 0);
    }

    @Test public void onlyStoredMonthlyAdviceCanBeRefreshed() {
        assertTrue(AdviceRules.refreshable(advice("MONTHLY", 5L, 3)));
        assertTrue("0 left still shows the disabled button", AdviceRules.refreshable(advice("MONTHLY", 5L, 0)));
        assertFalse(AdviceRules.refreshable(advice("CHECKIN", 5L, null)));
        assertFalse(AdviceRules.refreshable(advice("NONE", null, null)));
        assertFalse("older server without the counter", AdviceRules.refreshable(advice("MONTHLY", 5L, null)));
        assertTrue(AdviceRules.checkIn(advice("CHECKIN", 5L, null)));
        assertEquals(3, AdviceRules.REFRESH_LIMIT);
    }

    @Test public void serverFieldsAreReadAndOldRepliesStillParse() {
        var gson = new Gson();
        Advice current = gson.fromJson("{\"month\":\"2026-11\",\"id\":9,\"source\":\"RULE\",\"verified\":false,"
                + "\"items\":[],\"kind\":\"MONTHLY\",\"refreshesLeft\":2,\"earlierCount\":1}", Advice.class);
        assertEquals(Integer.valueOf(2), current.refreshesLeft());
        assertEquals(Integer.valueOf(1), current.earlierCount());
        assertEquals(Integer.valueOf(2), current.withRating(4).refreshesLeft());
        Advice old = gson.fromJson("{\"month\":\"2026-11\",\"id\":9,\"source\":\"RULE\",\"verified\":false,"
                + "\"items\":[],\"kind\":\"MONTHLY\"}", Advice.class);
        assertNull(old.refreshesLeft());
        assertFalse(AdviceRules.refreshable(old));
    }

    @Test public void copyTextIsTheTitleThenEachHeadingAndText() {
        assertEquals("FINORA advice for November 2026\n\nYour focus\nTry LKR 4,500 less on Shopping.\n\n"
                        + "What is going well\nYou have saved 40% of your goal.",
                AdviceRules.copyText("FINORA advice for November 2026", List.of(
                        new String[] {"Your focus", "Try LKR 4,500 less on Shopping."},
                        new String[] {"What is going well", "You have saved 40% of your goal."})));
        assertEquals("Title only", AdviceRules.copyText("Title only", List.of()));
    }

    @Test public void theNoticeIsOnlyForTheMonthThatJustEnded() {
        LocalDate december = LocalDate.of(2026, 12, 1);
        assertTrue(AdviceRules.showNotice(new Notice("2026-11", true), december));
        assertFalse("already shown", AdviceRules.showNotice(new Notice("2026-11", false), december));
        assertFalse("stale reply", AdviceRules.showNotice(new Notice("2026-10", true), december));
        assertFalse(AdviceRules.showNotice(null, december));
        assertTrue("January announces December", AdviceRules.showNotice(new Notice("2026-12", true), LocalDate.of(2027, 1, 3)));
    }
}
