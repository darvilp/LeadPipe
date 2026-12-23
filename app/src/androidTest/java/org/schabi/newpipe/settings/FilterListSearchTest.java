package org.schabi.newpipe.settings;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.SharedPreferences;
import android.view.MenuItem;
import android.view.View;
import android.view.inspector.WindowInspector;
import android.widget.EditText;

import androidx.appcompat.widget.SearchView;
import androidx.appcompat.widget.Toolbar;
import androidx.preference.PreferenceManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SdkSuppress;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.schabi.newpipe.R;
import org.schabi.newpipe.util.ServiceHelper;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

@RunWith(AndroidJUnit4.class)
@SdkSuppress(minSdkVersion = 29) // WindowInspector provides access to the real dialog windows.
public class FilterListSearchTest {
    private final Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
    private final SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(context);
    private final String key = context.getString(R.string.filter_by_keyword_key) + "_set";
    private Set<String> previous;

    @Before
    public void seedList() {
        previous = prefs.getStringSet(key, null);
        prefs.edit().putStringSet(key, Collections.singleton("alpha")).apply();
    }

    @After
    public void restoreList() {
        prefs.edit().putStringSet(key, previous).apply();
        ServiceHelper.initServices(context);
    }

    private static MenuItem searchItem(KeywordFilterListActivity activity) {
        Toolbar toolbar = activity.findViewById(R.id.toolbar);
        return toolbar.getMenu().findItem(R.id.action_search);
    }

    private static View dialog() {
        for (View root : WindowInspector.getGlobalWindowViews()) {
            if (root.findViewById(android.R.id.button1) != null) return root;
        }
        throw new AssertionError("Expected a filter dialog");
    }

    private static void add(ActivityScenario<KeywordFilterListActivity> scenario, String text) {
        scenario.onActivity(a -> a.findViewById(R.id.fab_add_filter).performClick());
        scenario.onActivity(a -> {
            View root = dialog();
            EditText input = root.findViewById(R.id.filter_input);
            input.setText(text);
            root.findViewById(android.R.id.button1).performClick();
        });
    }

    private static void deleteFirst(ActivityScenario<KeywordFilterListActivity> scenario) {
        scenario.onActivity(a -> {
            RecyclerView.ViewHolder row = a.recyclerView.findViewHolderForAdapterPosition(0);
            assertNotNull(row);
            row.itemView.performClick();
        });
        scenario.onActivity(a -> dialog().findViewById(android.R.id.button1).performClick());
    }

    @Test
    public void editFilteredListAndReturnToCollapsedSearch() {
        try (ActivityScenario<KeywordFilterListActivity> scenario =
                     ActivityScenario.launch(KeywordFilterListActivity.class)) {
            add(scenario, "beta");
            scenario.onActivity(a -> {
                MenuItem item = searchItem(a);
                assertTrue(item.expandActionView());
                ((SearchView) item.getActionView()).setQuery("ALP", false);
                assertEquals(Collections.singletonList("alpha"), a.filteredItems);
            });
            add(scenario, "alphabet");
            scenario.onActivity(a -> assertEquals(Arrays.asList("alpha", "alphabet"),
                    a.filteredItems));
            deleteFirst(scenario);
            scenario.onActivity(a -> {
                assertEquals(Collections.singletonList("alphabet"), a.filteredItems);
                assertTrue(searchItem(a).collapseActionView());
                assertEquals(Arrays.asList("beta", "alphabet"), a.filteredItems);
            });
            deleteFirst(scenario);
            add(scenario, "beta edited");
            assertEquals(new HashSet<>(Arrays.asList("alphabet", "beta edited")),
                    prefs.getStringSet(key, null));
        }
    }

    @Test
    public void activeQueryStillAppliesWhenAllOrNoEntriesMatch() {
        try (ActivityScenario<KeywordFilterListActivity> scenario =
                     ActivityScenario.launch(KeywordFilterListActivity.class)) {
            scenario.onActivity(a -> {
                MenuItem item = searchItem(a);
                assertTrue(item.expandActionView());
                ((SearchView) item.getActionView()).setQuery("alpha", false);
            });
            add(scenario, "beta");
            scenario.onActivity(a -> {
                assertEquals(Collections.singletonList("alpha"), a.filteredItems);
                ((SearchView) searchItem(a).getActionView()).setQuery("gamma", false);
                assertTrue(a.filteredItems.isEmpty());
                assertEquals(View.VISIBLE, a.findViewById(R.id.empty_view).getVisibility());
            });
            add(scenario, "gamma");
            scenario.onActivity(a -> {
                assertEquals(Collections.singletonList("gamma"), a.filteredItems);
                assertEquals(View.VISIBLE, a.recyclerView.getVisibility());
                ((SearchView) searchItem(a).getActionView()).setQuery("", false);
                assertEquals(Arrays.asList("alpha", "beta", "gamma"), a.filteredItems);
            });
        }
    }
}
