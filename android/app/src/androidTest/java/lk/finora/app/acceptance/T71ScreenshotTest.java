package lk.finora.app.acceptance;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatDelegate;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.function.Predicate;

import lk.finora.app.BuildConfig;
import lk.finora.app.R;
import lk.finora.app.data.local.TokenStore;
import lk.finora.app.data.repo.AdminDirectoryRepository;
import lk.finora.app.data.repo.StaffProvisioningRepository.AdminCounts;
import lk.finora.app.ui.accounts.AccountListViewModel.Work;
import lk.finora.app.ui.admin.AdminDirectoryActivity;
import lk.finora.app.ui.admin.AdminHomeActivity;

/**
 * T71/T72 review run: Admin home (counts unavailable, then sample counts) and the four directory screens filled with
 * made-up rows. Uses a throwaway local ADMIN session and no API: run it without adb reverse, so no request reaches a
 * server and no real account is shown. Never runs by default, and it refuses to replace a session on the device.
 */
@RunWith(AndroidJUnit4.class)
public final class T71ScreenshotTest {
    @Test public void adminScreens() throws Exception {
        var args = InstrumentationRegistry.getArguments();
        assumeTrue("Explicit T71 run only", "true".equals(args.getString("finoraT71Shots")));
        assertEquals("http://127.0.0.1:8080/", BuildConfig.API_BASE_URL);
        var instrumentation = InstrumentationRegistry.getInstrumentation();
        var app = instrumentation.getTargetContext();
        String language = args.getString("finoraShotLanguage", "en");
        boolean dark = "dark".equals(args.getString("finoraShotTheme"));
        String tag = args.getString("finoraShotTag", language + (dark ? "-dark" : "-light"));
        File out = app.getExternalFilesDir("t71");
        assertNotNull(out);
        TokenStore store = TokenStore.open(app);
        assertTrue("Sign out on the device first", store.session() == null);
        store.save("t71-local-only", "t71-local-only", "ADMIN", "si".equals(language) ? "SI" : "EN");
        instrumentation.runOnMainSync(() -> {
            AppCompatDelegate.setDefaultNightMode(dark ? AppCompatDelegate.MODE_NIGHT_YES : AppCompatDelegate.MODE_NIGHT_NO);
            T62ScreenshotTest.setLocales(app, language);
        });
        try {
            try (var screen = ActivityScenario.launch(AdminHomeActivity.class)) {
                await(screen, a -> {
                    View problem = a.findViewById(R.id.admin_counts_problem);
                    return problem != null && problem.getVisibility() == View.VISIBLE;
                }, "counts unavailable");
                screen.onActivity(a -> T62ScreenshotTest.capture(a, new File(out, "t71-admin-home-offline-" + tag + ".png")));
                screen.onActivity(a -> {
                    set(a, "counts", new AdminCounts(128L, 4L, 3L, 6L, 2L));
                    refresh((Work) get(a, "countsWork"));
                });
                T62ScreenshotTest.settle();
                screen.onActivity(a -> {
                    assertEquals("128", ((TextView) a.findViewById(R.id.admin_count_active)).getText().toString());
                    assertEquals(View.GONE, a.findViewById(R.id.admin_counts_problem).getVisibility());
                    T62ScreenshotTest.capture(a, new File(out, "t71-admin-home-" + tag + ".png"));
                    drawWhole(a.findViewById(R.id.admin_home), new File(out, "t71-admin-home-full-" + tag + ".png"));
                });
            }
            directory(out, "users", tag, false, false, false, a -> set(a, "users", List.of(
                    new AdminDirectoryRepository.User(1, "user1@example.test", "Synthetic user one", "ACTIVE"),
                    new AdminDirectoryRepository.User(2, "user2@example.test", "Synthetic user two", "ACTIVE"),
                    new AdminDirectoryRepository.User(3, "user3@example.test", "Synthetic user three", "DISABLED"))));
            directory(out, "admins", tag, true, false, false, a -> set(a, "adminRows", List.of(
                    new AdminDirectoryRepository.Admin(1, "admin1@example.test", "Synthetic admin one", true),
                    new AdminDirectoryRepository.Admin(2, "admin2@example.test", "Synthetic admin two", false))));
            directory(out, "staff", tag, false, false, true, a -> set(a, "staffRows", List.of(
                    new lk.finora.app.data.repo.StaffProvisioningRepository.Staff(1, "staff1@example.test",
                            "Synthetic staff one", "ACTIVE"),
                    new lk.finora.app.data.repo.StaffProvisioningRepository.Staff(2, "staff2@example.test",
                            "Synthetic staff two", "DISABLED"))));
            directory(out, "categories", tag, false, true, false, a -> set(a, "defaults", List.of(
                    new AdminDirectoryRepository.Category(1, "Food", "ආහාර", "EXPENSE", true),
                    new AdminDirectoryRepository.Category(2, "Transport", "ප්‍රවාහනය", "EXPENSE", true),
                    new AdminDirectoryRepository.Category(3, "Salary", "වැටුප", "INCOME", true),
                    new AdminDirectoryRepository.Category(4, "Old category", "පැරණි කාණ්ඩය", "EXPENSE", false))));
        } finally {
            var session = store.session();
            if (session != null) store.clear(session);
            instrumentation.runOnMainSync(() -> {
                T62ScreenshotTest.setLocales(app, "");
                AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM);
            });
        }
    }

    /** Opens one directory, waits for its offline error, then shows the sample rows the way a load would. */
    private static void directory(File out, String name, String tag, boolean admins, boolean categories,
            boolean staff, Consumer<Activity> rows) {
        var app = InstrumentationRegistry.getInstrumentation().getTargetContext();
        var intent = new Intent(app, AdminDirectoryActivity.class).putExtra("admins", admins)
                .putExtra("categories", categories).putExtra("staff", staff);
        try (var screen = ActivityScenario.<Activity>launch(intent)) {
            await(screen, a -> a.findViewById(R.id.staff_list_retry).getVisibility() == View.VISIBLE, name + " offline");
            screen.onActivity(a -> T62ScreenshotTest.capture(a, new File(out, "t71-" + name + "-offline-" + tag + ".png")));
            screen.onActivity(a -> {
                rows.accept(a);
                refresh((Work) get(a, "work"));
            });
            await(screen, a -> ((ViewGroup) a.findViewById(R.id.staff_list)).getChildCount() > 1, name + " rows");
            screen.onActivity(a -> {
                T62ScreenshotTest.capture(a, new File(out, "t71-" + name + "-" + tag + ".png"));
                drawWhole(a.findViewById(R.id.staff_list_scroll), new File(out, "t71-" + name + "-full-" + tag + ".png"));
            });
        }
    }

    private static void refresh(Work work) {
        work.error = 0;
        work.changes.setValue(work.changes.getValue() + 1);
    }

    private static java.lang.reflect.Field field(Object target, String name) throws NoSuchFieldException {
        var field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private static Object get(Object target, String name) {
        try {
            return field(target, name).get(target);
        } catch (ReflectiveOperationException failure) {
            throw new AssertionError(failure);
        }
    }

    private static void set(Object target, String name, Object value) {
        try {
            field(target, name).set(target, value);
        } catch (ReflectiveOperationException failure) {
            throw new AssertionError(failure);
        }
    }

    private static <A extends Activity> void await(ActivityScenario<A> scenario, Predicate<A> ready, String name) {
        long end = SystemClock.uptimeMillis() + 30_000;
        var done = new AtomicBoolean();
        while (SystemClock.uptimeMillis() < end) {
            scenario.onActivity(activity -> done.set(ready.test(activity)));
            if (done.get()) break;
            SystemClock.sleep(300);
        }
        assertTrue(name, done.get());
        T62ScreenshotTest.settle();
    }

    /** Draws the whole scrolling page on the window background (navy for Admin home). */
    private static void drawWhole(View root, File file) {
        View page = root instanceof ScrollView scroll ? scroll.getChildAt(0) : root;
        Bitmap bitmap = Bitmap.createBitmap(page.getWidth(), page.getHeight(), Bitmap.Config.ARGB_8888);
        var canvas = new Canvas(bitmap);
        canvas.drawColor(page.getContext().getColor(root.getId() == R.id.admin_home ? R.color.finora_navy
                : R.color.finora_surface));
        page.draw(canvas);
        try (var stream = new FileOutputStream(file)) {
            assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream));
        } catch (java.io.IOException failure) {
            throw new AssertionError(failure);
        }
    }
}
