package org.schabi.newpipe.fragments.list.videos;

import android.content.SharedPreferences;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.preference.PreferenceManager;

import org.schabi.newpipe.R;
import org.schabi.newpipe.databinding.RelatedItemsHeaderBinding;
import org.schabi.newpipe.error.UserAction;
import org.schabi.newpipe.extractor.InfoItem;
import org.schabi.newpipe.extractor.ListExtractor;
import org.schabi.newpipe.extractor.stream.StreamInfo;
import org.schabi.newpipe.extractor.stream.StreamInfoItem;
import org.schabi.newpipe.fragments.list.BaseListInfoFragment;
import org.schabi.newpipe.info_list.ItemViewMode;
import org.schabi.newpipe.ktx.ViewUtils;
import org.schabi.newpipe.player.music.MusicMode;
import org.schabi.newpipe.player.music.MusicRecommendations;
import org.schabi.newpipe.util.Constants;
import org.schabi.newpipe.util.ExtractorHelper;
import org.schabi.newpipe.util.RelatedItemInfo;

import java.util.Collections;
import java.util.Queue;
import java.util.function.Supplier;

import io.reactivex.rxjava3.core.Single;

public class RelatedItemsFragment extends BaseListInfoFragment<InfoItem, RelatedItemInfo>
        implements SharedPreferences.OnSharedPreferenceChangeListener {
    private static final String MUSIC_ARTIST = "music_artist";
    private static final String STREAM_ID = "stream_id";
    @Nullable
    private RelatedItemInfo relatedItemInfo;

    /*//////////////////////////////////////////////////////////////////////////
    // Views
    //////////////////////////////////////////////////////////////////////////*/

    private RelatedItemsHeaderBinding headerBinding;

    public static RelatedItemsFragment getInstance(final StreamInfo info,
                                                    @Nullable final String musicArtist) {
        final RelatedItemsFragment instance = new RelatedItemsFragment();
        final Bundle args = new Bundle();
        args.putString(MUSIC_ARTIST, musicArtist);
        args.putInt(Constants.KEY_SERVICE_ID, info.getServiceId());
        args.putString(Constants.KEY_URL, info.getUrl());
        args.putString(Constants.KEY_TITLE, info.getName());
        args.putString(STREAM_ID, info.getId());
        instance.setArguments(args);
        instance.setInitialData(info.getServiceId(), info.getUrl(), info.getName());
        instance.relatedItemInfo = musicArtist == null ? RelatedItemInfo.getInfo(info)
                : RelatedItemInfo.getInfo(info, Collections.emptyList());
        return instance;
    }

    public RelatedItemsFragment() {
        super(UserAction.REQUESTED_STREAM);
    }

    /*//////////////////////////////////////////////////////////////////////////
    // LifeCycle
    //////////////////////////////////////////////////////////////////////////*/

    @Override
    public void onCreate(@Nullable final Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // Android can restore the tab without StateSaver's separate list of objects.
        // Older tabs have the stream identity in BaseListInfoFragment's saved state only.
        final Bundle args = getArguments();
        if (args != null && args.containsKey(Constants.KEY_URL)) {
            setInitialData(args.getInt(Constants.KEY_SERVICE_ID, Constants.NO_SERVICE_ID),
                    args.getString(Constants.KEY_URL), args.getString(Constants.KEY_TITLE));
        }
        if (relatedItemInfo == null) {
            relatedItemInfo = currentInfo;
        }
    }

    @Override
    public View onCreateView(@NonNull final LayoutInflater inflater,
                             @Nullable final ViewGroup container,
                             @Nullable final Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_related_items, container, false);
    }

    @Override
    public void onDestroyView() {
        headerBinding = null;
        super.onDestroyView();
    }

    @Override
    protected void initViews(final View rootView, final Bundle savedInstanceState) {
        super.initViews(rootView, savedInstanceState);
        infoListAdapter.setMusicQueue(musicArtist() != null);
    }

    @Override
    public boolean isMusicMode() {
        return musicArtist() != null;
    }

    @Nullable
    private String musicArtist() {
        return getArguments() == null ? null : getArguments().getString(MUSIC_ARTIST);
    }

    @Override
    protected Supplier<View> getListHeaderSupplier() {
        headerBinding = RelatedItemsHeaderBinding
                .inflate(activity.getLayoutInflater(), itemsList, false);

        final SharedPreferences pref = PreferenceManager
                .getDefaultSharedPreferences(requireContext());
        final boolean music = musicArtist() != null;
        if (music) {
            headerBinding.autoplaySwitch.setText(R.string.music_auto_queue);
            headerBinding.autoplaySwitch.setChecked(MusicMode.INSTANCE.autoQueueEnabled(requireContext()));
            headerBinding.autoplaySwitch.setOnCheckedChangeListener((button, enabled) ->
                    MusicMode.INSTANCE.setAutoQueueEnabled(requireContext(), enabled));
        } else {
            headerBinding.autoplaySwitch.setChecked(pref.getBoolean(getString(R.string.auto_queue_key), false));
            headerBinding.autoplaySwitch.setOnCheckedChangeListener((button, enabled) ->
                    pref.edit().putBoolean(getString(R.string.auto_queue_key), enabled).apply());
        }

        return headerBinding::getRoot;
    }

    @Override
    protected Single<ListExtractor.InfoItemsPage<InfoItem>> loadMoreItemsLogic() {
        return Single.fromCallable(ListExtractor.InfoItemsPage::emptyPage);
    }

    /*//////////////////////////////////////////////////////////////////////////
    // Contract
    //////////////////////////////////////////////////////////////////////////*/

    @Override
    protected Single<RelatedItemInfo> loadResult(final boolean forceLoad) {
        final String artist = musicArtist();
        final boolean hasStream = serviceId != Constants.NO_SERVICE_ID && !TextUtils.isEmpty(url);
        if (artist == null && relatedItemInfo == null && hasStream) {
            return ExtractorHelper.getStreamInfo(serviceId, url, forceLoad)
                    .map(RelatedItemInfo::getInfo);
        }
        // Music needs only the artist and the URL to exclude the current song.
        final RelatedItemInfo seed = relatedItemInfo != null ? relatedItemInfo
                : RelatedItemInfo.empty(serviceId, getArguments() == null ? ""
                        : getArguments().getString(STREAM_ID, ""), url, name);
        if (artist == null || !hasStream) {
            return Single.just(seed);
        }
        return MusicRecommendations.songsForPanel(artist, seed.getUrl())
                .map(seed::withItems)
                .onErrorReturn(error -> {
                    Log.d(TAG, "Could not load related songs", error);
                    return seed;
                });
    }

    @Override
    public void showLoading() {
        super.showLoading();
        if (headerBinding != null) {
            headerBinding.getRoot().setVisibility(View.INVISIBLE);
        }
    }

    @Override
    public void handleResult(@NonNull final RelatedItemInfo result) {
        super.handleResult(result);

        if (headerBinding != null) {
            headerBinding.getRoot().setVisibility(View.VISIBLE);
            if (musicArtist() != null) {
                headerBinding.nextLabel.setText(result.getRelatedItems().isEmpty()
                        ? R.string.music_up_next_empty : R.string.exo_controls_next_description);
            }
        }
        ViewUtils.slideUp(requireView(), 120, 96, 0.06f);

    }

    @Override
    public void showEmptyState() {
        if (musicArtist() != null) {
            hideLoading();
        } else {
            super.showEmptyState();
        }
    }

    @Override
    protected void onStreamSelected(final StreamInfoItem item) {
        if (musicArtist() != null) {
            MusicMode.playTrack(requireContext(), item);
        } else {
            super.onStreamSelected(item);
        }
    }

    /*//////////////////////////////////////////////////////////////////////////
    // Utils
    //////////////////////////////////////////////////////////////////////////*/

    @Override
    public void setTitle(final String title) {
        // Nothing to do - override parent
    }

    @Override
    public void onCreateOptionsMenu(@NonNull final Menu menu,
                                    @NonNull final MenuInflater inflater) {
        // Nothing to do - override parent
    }

    @Override
    public void writeTo(final Queue<Object> objectsToSave) {
        super.writeTo(objectsToSave);
        objectsToSave.add(relatedItemInfo);
    }

    @Override
    public void readFrom(@NonNull final Queue<Object> savedObjects) throws Exception {
        super.readFrom(savedObjects);
        relatedItemInfo = (RelatedItemInfo) savedObjects.poll();
    }

    @Override
    public void onSharedPreferenceChanged(final SharedPreferences sharedPreferences,
                                          final String s) {
        if (headerBinding != null) {
            headerBinding.autoplaySwitch.setChecked(musicArtist() != null
                    ? MusicMode.INSTANCE.autoQueueEnabled(requireContext())
                    : sharedPreferences.getBoolean(getString(R.string.auto_queue_key), false));
        }
    }

    @Override
    protected ItemViewMode getItemViewMode() {
        ItemViewMode mode = super.getItemViewMode();
        // Only list mode is supported. Either List or card will be used.
        if (mode != ItemViewMode.LIST && mode != ItemViewMode.CARD) {
            mode = ItemViewMode.LIST;
        }
        return mode;
    }
}
