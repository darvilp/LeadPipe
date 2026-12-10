package org.schabi.newpipe.fragments.list.comments;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import androidx.fragment.app.FragmentManager;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.schabi.newpipe.MainActivity;
import org.schabi.newpipe.R;
import org.schabi.newpipe.extractor.InfoItem;
import org.schabi.newpipe.extractor.Page;
import org.schabi.newpipe.extractor.ServiceList;
import org.schabi.newpipe.extractor.comments.CommentsInfo;
import org.schabi.newpipe.extractor.comments.CommentsInfoItem;
import org.schabi.newpipe.util.InfoCache;

import java.util.List;

@RunWith(AndroidJUnit4.class)
public class CommentReplyRestorationTest {
    private static final String TAG = "reply-restoration-test";
    private static final String URL = "https://www.youtube.com/watch?v=aqz-KE-bpKQ";
    private static final String REPLY_ID = "reply-restoration-test-page";

    @Test
    public void recreatingTheActivityKeepsOneCommentAndOneRepliesList() throws Exception {
        final int serviceId = ServiceList.YouTube.getServiceId();
        final String replyCacheKey = URL + "?reply_placeholder_id=" + REPLY_ID;
        final InfoCache cache = InfoCache.getInstance();

        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
            final CommentsInfoItem parent = new CommentsInfoItem(serviceId, URL, "Parent comment");
            parent.setCommentId("parent");
            parent.setReplies(new Page(URL, REPLY_ID));
            final CommentsInfoItem reply = new CommentsInfoItem(serviceId, URL, "Reply");
            reply.setCommentId("reply");

            final CommentsInfo comments = CommentsInfo.getInfoTemplate(
                    ServiceList.YouTube.getCommentsExtractor(URL));
            comments.setRelatedItems(List.of(parent));
            final CommentsInfo replies = CommentsInfo.getInfoTemplate(
                    ServiceList.YouTube.getCommentsExtractor(URL));
            replies.setRelatedItems(List.of(reply));
            cache.putInfo(serviceId, URL, comments, InfoItem.InfoType.COMMENT);
            cache.putInfo(serviceId, replyCacheKey, replies, InfoItem.InfoType.COMMENT);

            scenario.onActivity(activity -> {
                final CommentsFragmentContainer container = CommentsFragmentContainer.getInstance(
                        serviceId, URL, "Comments");
                activity.getSupportFragmentManager().beginTransaction()
                        .replace(R.id.fragment_holder, container, TAG).commitNow();
                container.getChildFragmentManager().executePendingTransactions();
                try {
                    container.openReplies(parent);
                } catch (final Exception error) {
                    throw new AssertionError("Could not open replies", error);
                }
            });
            assertSingleReplyScreen(scenario);

            scenario.recreate();
            assertSingleReplyScreen(scenario);
            scenario.recreate();
            assertSingleReplyScreen(scenario);

            scenario.onActivity(activity -> {
                final FragmentManager manager = findContainer(activity).getChildFragmentManager();
                final CommentReplyFragment screen = (CommentReplyFragment)
                        manager.findFragmentById(R.id.fragment_container_view);
                assertNotNull(screen);
                assertTrue(screen.onBackPressed());
                manager.executePendingTransactions();
                assertTrue(manager.findFragmentById(R.id.fragment_container_view)
                        instanceof CommentsFragment);
                assertEquals(0, manager.getBackStackEntryCount());
            });
        } finally {
            cache.removeInfo(serviceId, URL, InfoItem.InfoType.COMMENT);
            cache.removeInfo(serviceId, replyCacheKey, InfoItem.InfoType.COMMENT);
        }
    }

    private static void assertSingleReplyScreen(final ActivityScenario<MainActivity> scenario) {
        InstrumentationRegistry.getInstrumentation().waitForIdleSync();
        scenario.onActivity(activity -> {
            final FragmentManager manager = findContainer(activity).getChildFragmentManager();
            final CommentReplyFragment screen = (CommentReplyFragment)
                    manager.findFragmentById(R.id.fragment_container_view);
            assertNotNull(screen);
            final FragmentManager children = screen.getChildFragmentManager();
            children.executePendingTransactions();
            assertEquals("Parent-comment fragments", 1L, children.getFragments().stream()
                    .filter(fragment -> fragment.getId() == R.id.commentFragment).count());
            assertEquals("Reply-list fragments", 1L, children.getFragments().stream()
                    .filter(fragment -> fragment.getId() == R.id.commentReplyFragment).count());
        });
    }

    private static CommentsFragmentContainer findContainer(final MainActivity activity) {
        final CommentsFragmentContainer container = (CommentsFragmentContainer)
                activity.getSupportFragmentManager().findFragmentByTag(TAG);
        assertNotNull(container);
        return container;
    }
}
