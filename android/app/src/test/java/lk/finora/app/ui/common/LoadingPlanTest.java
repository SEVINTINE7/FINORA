package lk.finora.app.ui.common;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.Test;

public final class LoadingPlanTest {
    @Test public void fastAnswersNeverShow() {
        assertFalse(LoadingPlan.at(0, 1).visible());
        assertFalse(LoadingPlan.at(299, 2).visible());
        assertTrue(LoadingPlan.at(300, 1).visible());
    }

    @Test public void stillWorkingJoinsAfterFiveSeconds() {
        assertFalse(LoadingPlan.at(4_999, 1).stillWorking());
        assertTrue(LoadingPlan.at(5_000, 1).stillWorking());
        assertTrue(LoadingPlan.at(60_000, 1).stillWorking());
    }

    @Test public void stagesAdvanceAndTheLastOneStays() {
        assertEquals(0, LoadingPlan.at(300, 2).stage());
        assertEquals(0, LoadingPlan.at(2_799, 2).stage());
        assertEquals(1, LoadingPlan.at(2_800, 2).stage());
        assertEquals(1, LoadingPlan.at(30_000, 2).stage());
        assertEquals(0, LoadingPlan.at(30_000, 1).stage());
        assertEquals(0, LoadingPlan.at(30_000, 0).stage());
    }

    @Test public void nextChangeVisitsEveryBoundaryThenStops() {
        assertEquals(300, LoadingPlan.next(0, 2));
        assertEquals(2_800, LoadingPlan.next(300, 2));
        assertEquals(5_000, LoadingPlan.next(2_800, 2));
        assertEquals(-1, LoadingPlan.next(5_000, 2));
        assertEquals(5_000, LoadingPlan.next(300, 1));
        assertEquals(-1, LoadingPlan.next(10_000, 1));
    }

    /** D67: wait messages never contain amounts or other figures, in either language. */
    @Test public void waitMessagesHoldNoAmounts() throws Exception {
        for (String folder : new String[]{"values", "values-si"}) {
            List<String> texts = loadingStrings(new File("src/main/res/" + folder + "/strings.xml"));
            assertTrue(folder, texts.size() >= 7);
            for (String text : texts) {
                assertFalse(folder + ": " + text, text.matches(".*[0-9].*"));
                assertFalse(folder + ": " + text, text.contains("Rs") || text.contains("LKR") || text.contains("%"));
            }
        }
    }

    private static List<String> loadingStrings(File file) throws Exception {
        String xml = new String(java.nio.file.Files.readAllBytes(file.toPath()), java.nio.charset.StandardCharsets.UTF_8);
        Matcher match = Pattern.compile("<string name=\"loading_[a-z_]+\">([^<]*)</string>").matcher(xml);
        List<String> texts = new ArrayList<>();
        while (match.find()) texts.add(match.group(1));
        return texts;
    }
}
