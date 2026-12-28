package org.schabi.newpipe.local;

import android.content.Context;
import android.graphics.drawable.ColorDrawable;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.preference.PreferenceManager;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import org.schabi.newpipe.R;
import org.schabi.newpipe.database.LocalItem;
import org.schabi.newpipe.database.playlist.PlaylistLocalItem;
import org.schabi.newpipe.database.playlist.PlaylistStreamEntry;
import org.schabi.newpipe.database.stream.StreamStatisticsEntry;
import org.schabi.newpipe.database.stream.model.StreamStateEntity;
import org.schabi.newpipe.database.playlist.PlaylistMetadataEntry;
import org.schabi.newpipe.database.playlist.model.PlaylistRemoteEntity;
import org.schabi.newpipe.extractor.stream.StreamInfoItem;
import org.schabi.newpipe.info_list.ItemViewMode;
import org.schabi.newpipe.info_list.QuickEnqueue;
import org.schabi.newpipe.local.history.HistoryRecordManager;
import org.schabi.newpipe.local.playlist.PlaylistProgress;
import org.schabi.newpipe.local.holder.*;
import org.schabi.newpipe.player.music.MusicPlaylists;
import org.schabi.newpipe.util.*;

import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

import static org.schabi.newpipe.util.ThemeHelper.isGrid;

/*
 * Created by Christian Schabesberger on 01.08.16.
 *
 * Copyright (C) Christian Schabesberger 2016 <chris.schabesberger@mailbox.org>
 * InfoListAdapter.java is part of NewPipe.
 *
 * NewPipe is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * NewPipe is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with NewPipe.  If not, see <http://www.gnu.org/licenses/>.
 */

public class LocalItemListAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
    private static final String TAG = LocalItemListAdapter.class.getSimpleName();
    private static final boolean DEBUG = false;

    private static final int HEADER_TYPE = 0;
    private static final int FOOTER_TYPE = 1;
    private static final int COMPOSE_HOLDER_TYPE = 2;

    private static final int STREAM_STATISTICS_HOLDER_TYPE = 0x1000;
    private static final int STREAM_PLAYLIST_HOLDER_TYPE = 0x1001;
    private static final int STREAM_STATISTICS_GRID_HOLDER_TYPE = 0x1002;
    private static final int STREAM_STATISTICS_CARD_HOLDER_TYPE = 0x1003;
    private static final int STREAM_PLAYLIST_GRID_HOLDER_TYPE = 0x1004;
    private static final int STREAM_PLAYLIST_CARD_HOLDER_TYPE = 0x1005;

    private static final int LOCAL_PLAYLIST_HOLDER_TYPE = 0x2000;
    private static final int REMOTE_PLAYLIST_HOLDER_TYPE = 0x2001;
    private static final int LOCAL_PLAYLIST_GRID_HOLDER_TYPE = 0x2002;
    private static final int REMOTE_PLAYLIST_GRID_HOLDER_TYPE = 0x2004;
    private static final int LOCAL_BOOKMARK_PLAYLIST_HOLDER_TYPE = 0x2008;
    private static final int REMOTE_BOOKMARK_PLAYLIST_HOLDER_TYPE = 0x2010;
    private static final int LOCAL_BOOKMARK_PLAYLIST_GRID_HOLDER_TYPE = 0x2011;
    private static final int REMOTE_BOOKMARK_PLAYLIST_GRID_HOLDER_TYPE = 0x2012;
    private static final int LOCAL_PLAYLIST_CARD_HOLDER_TYPE = 0x2016;
    private static final int REMOTE_PLAYLIST_CARD_HOLDER_TYPE = 0x3016;

    /** Payload used to only refresh the selection highlight of bound items. */
    public static final Object SELECTION_PAYLOAD = new Object();

    /** Tells the adapter which items are selected; null means selection is not supported. */
    public interface SelectionState {
        boolean isSelected(LocalItem item);
    }

    @Nullable
    private SelectionState selectionState;
    private boolean quickEnqueueEnabled;
    private boolean musicQueue;
    private boolean unfinishedOnly;
    private Map<Long, Integer> watchedCounts = Collections.emptyMap();

    public void setWatchedCounts(final Map<Long, Integer> counts) {
        if (!counts.equals(watchedCounts)) {
            watchedCounts = counts;
            notifySelectionChanged();
        }
    }

    public boolean isUnfinishedOnly() {
        return unfinishedOnly;
    }

    public void setUnfinishedOnly(final boolean enabled) {
        if (unfinishedOnly != enabled) {
            unfinishedOnly = enabled;
            filter(currentFilterText);
        }
    }

    public enum PlaylistFilter { ALL, MUSIC, VIDEO }
    // Null on screens that reuse playlist rows for another purpose, e.g. adding a stream.
    @Nullable
    private PlaylistFilter playlistFilter;

    public void setMusicQueue(final boolean musicQueue) {
        if (this.musicQueue != musicQueue) {
            this.musicQueue = musicQueue;
            notifySelectionChanged();
        }
    }

    @Nullable
    private Predicate<PlaylistLocalItem> folderFilter;

    public void setFolderFilter(@Nullable final Predicate<PlaylistLocalItem> filter) {
        if (filter == null && folderFilter == null) {
            return;
        }
        folderFilter = filter;
        filter(currentFilterText);
    }

    public void setPlaylistFilter(@NonNull final PlaylistFilter filter) {
        playlistFilter = filter;
        filter(currentFilterText);
    }

    public void refreshPlaylistModes() {
        if (playlistFilter == PlaylistFilter.ALL) {
            notifySelectionChanged();
        } else {
            filter(currentFilterText);
        }
    }

    public void setQuickEnqueueEnabled(final boolean enabled) {
        quickEnqueueEnabled = enabled;
    }

    private final LocalItemBuilder localItemBuilder;
    private final ArrayList<LocalItem> localItems;
    private final HistoryRecordManager recordManager;
    private final DateTimeFormatter dateTimeFormatter;

    private boolean showFooter = false;
    private boolean useGridVariant = false;
    private boolean useItemHandle = false;
    private View header = null;
    private View footer = null;
    private ArrayList<LocalItem> filteredItems = new ArrayList<>();
    public boolean isFilterEnabled = false;
    private String currentFilterText = "";
    public SortMode sortMode;
    private ItemViewMode itemViewMode = ItemViewMode.LIST;

    public LocalItemListAdapter(final Context context) {
        recordManager = new HistoryRecordManager(context);
        localItemBuilder = new LocalItemBuilder(context);
        localItems = new ArrayList<>();
        dateTimeFormatter = DateTimeFormatter.ofLocalizedDate(FormatStyle.SHORT)
                .withLocale(Localization.getAppLocale(context));
        sortMode = utils.parseSortMode(PreferenceManager.getDefaultSharedPreferences(context)
                .getString(context.getString(R.string.playlist_sort_mode_key), SortMode.ORIGIN.name()));
    }

    public void setSelectedListener(final OnClickGesture<LocalItem> listener) {
        localItemBuilder.setOnItemSelectedListener(listener);
    }

    public void unsetSelectedListener() {
        localItemBuilder.setOnItemSelectedListener(null);
    }

    public void setSelectionState(@Nullable final SelectionState selectionState) {
        this.selectionState = selectionState;
    }

    /** Refreshes selection and row actions without rebinding item content. */
    public void notifySelectionChanged() {
        notifyItemRangeChanged(0, getItemCount(), SELECTION_PAYLOAD);
    }

    private void bindSelection(final RecyclerView.ViewHolder holder, final LocalItem item) {
        final boolean selected = selectionState != null && selectionState.isSelected(item);
        if (selected) {
            final int accent = ThemeHelper.resolveColorFromAttr(holder.itemView.getContext(),
                    android.R.attr.colorAccent);
            // ~24% alpha overlay keeps the thumbnail and text readable
            holder.itemView.setForeground(new ColorDrawable((accent & 0x00FFFFFF) | 0x3D000000));
        } else {
            holder.itemView.setForeground(null);
        }
        final PlaylistModeToggle mode = playlistFilter != null
                && item instanceof PlaylistLocalItem playlist
                ? new PlaylistModeToggle(playlist, MusicPlaylists.isPinned(
                        holder.itemView.getContext(), playlist), quickEnqueueEnabled,
                        item instanceof PlaylistMetadataEntry entry ? watchedCounts.get(entry.uid) : null)
                : null;
        final boolean music = mode != null && mode.getMusic();
        final QuickEnqueue enqueue = quickEnqueueEnabled ? switch (item) {
            case PlaylistStreamEntry entry -> QuickEnqueue.actionFor(holder.itemView,
                    entry.getStreamEntity().toStreamInfoItem(), musicQueue);
            case StreamStatisticsEntry entry -> QuickEnqueue.actionFor(holder.itemView,
                    entry.getStreamEntity().toStreamInfoItem());
            case PlaylistMetadataEntry entry -> QuickEnqueue.actionForLocalPlaylist(holder.itemView,
                    entry.uid, music);
            case PlaylistRemoteEntity entry -> QuickEnqueue.actionForPlaylist(holder.itemView,
                    entry.getServiceId(), entry.getUrl(), music);
            default -> null;
        } : null;
        final String watchStatus = !musicQueue && item instanceof PlaylistStreamEntry entry
                ? PlaylistProgress.status(holder.itemView.getContext(), entry) : null;
        if (holder instanceof ComposeLocalItemHolder composeHolder) {
            composeHolder.setRowActions(enqueue, mode, watchStatus);
        } else {
            if (holder instanceof LocalPlaylistStreamItemHolder row
                    && item instanceof PlaylistStreamEntry entry) {
                row.bindWatchStatus(entry, watchStatus);
            }
            if (mode != null) {
                mode.bind(holder.itemView);
            }
            QuickEnqueue.bind(holder.itemView, enqueue);
        }
    }

    public void addItems(@Nullable final List<? extends LocalItem> data) {
        if (data == null) {
            return;
        }
        if (DEBUG) {
            Log.d(TAG, "addItems() before > localItems.size() = "
                    + localItems.size() + ", data.size() = " + data.size());
        }

        final int offsetStart = sizeConsideringHeader();
        localItems.addAll(data);
        sort(sortMode);

        if (DEBUG) {
            Log.d(TAG, "addItems() after > offsetStart = " + offsetStart + ", "
                    + "localItems.size() = " + localItems.size() + ", "
                    + "header = " + header + ", footer = " + footer + ", "
                    + "showFooter = " + showFooter);
        }
        
        notifyDataSetChanged();
    }

    public void removeItem(final LocalItem data) {
//        final int index = localItems.stream().filter(item -> ((PlaylistStreamEntry)(item)).getStreamEntity().getUrl().equals(((PlaylistStreamEntry)(data)).getStreamEntity().getUrl())).findFirst().orElse(null) != null ? localItems.indexOf(data) : -1;
        int index = -1;
        if (data instanceof PlaylistStreamEntry) {
            for (int i = 0; i < localItems.size(); i++) {
                PlaylistStreamEntry  item = (PlaylistStreamEntry) localItems.get(i);
                if (item.getJoinIndex() == ((PlaylistStreamEntry) (data)).getJoinIndex()) {
                    index = i;
                    break;
                }
            }
        } else {
            index = localItems.indexOf(data);
        }

        if (index != -1) {
            localItems.remove(index);
            if (isFilterEnabled) {
                final int localIndex = filteredItems.indexOf(data);
                if (localIndex >= 0) {
                    filteredItems.remove(localIndex);
                    notifyItemRemoved(localIndex + (header == null ? 0 : 1));
                }
            } else {
                notifyItemRemoved(index + (header != null ? 1 : 0));
            }
        } else {
            // this happens when
            // 1) removeItem is called on infoItemDuplicate as in showStreamItemDialog of
            // LocalPlaylistFragment in this case need to implement delete object by it's duplicate

            // OR

            // 2)data not in itemList and UI is still not updated so notifyDataSetChanged()
            notifyDataSetChanged();
        }
    }

    public boolean swapItems(final int fromAdapterPosition, final int toAdapterPosition) {
        final int actualFrom = adapterOffsetWithoutHeader(fromAdapterPosition);
        final int actualTo = adapterOffsetWithoutHeader(toAdapterPosition);

        final List<LocalItem> visible = getCurrentItemsList();
        if (actualFrom < 0 || actualTo < 0 || actualFrom == actualTo
                || actualFrom >= visible.size() || actualTo >= visible.size()) {
            return false;
        }
        if (isFilterEnabled) {
            if (!moveFilteredItems(actualFrom, actualTo)) {
                return false;
            }
        } else {
            localItems.add(actualTo, localItems.remove(actualFrom));
        }
        notifyItemMoved(fromAdapterPosition, toAdapterPosition);
        return true;
    }

    // Music and Video share one saved order. Only rewrite the visible slots crossed by the
    // drag, leaving hidden rows in place. Match by identity since local and remote IDs overlap.
    private boolean moveFilteredItems(final int from, final int to) {
        final int first = Math.min(from, to);
        final int[] slots = new int[Math.abs(to - from) + 1];
        int found = 0;
        for (int i = 0; i < localItems.size() && found < slots.length; i++) {
            if (localItems.get(i) == filteredItems.get(first + found)) {
                slots[found++] = i;
            }
        }
        if (found != slots.length) {
            return false;
        }
        filteredItems.add(to, filteredItems.remove(from));
        for (int i = 0; i < slots.length; i++) {
            localItems.set(slots[i], filteredItems.get(first + i));
        }
        return true;
    }

    public void clearStreamItemList() {
        if (localItems.isEmpty()) {
            return;
        }
        localItems.clear();
        filteredItems.clear();
        notifyDataSetChanged();
    }

    /** Removes several items at once, keeping the local filter consistent. */
    public void removeItems(@NonNull final Collection<? extends LocalItem> items) {
        if (items.isEmpty()) {
            return;
        }
        final Set<LocalItem> toRemove = Collections.newSetFromMap(new IdentityHashMap<>());
        toRemove.addAll(items);
        localItems.removeIf(toRemove::contains);
        reapplyFilter();
        notifyDataSetChanged();
    }

    /** Replace the full order so an active search can keep displaying only matching tracks. */
    public void setPlaylistOrder(@NonNull final List<PlaylistStreamEntry> order) {
        localItems.clear();
        localItems.addAll(order);
        reapplyFilter();
        notifyDataSetChanged();
    }

    public void setItemViewMode(final ItemViewMode itemViewMode) {
        this.itemViewMode = itemViewMode;
    }

    public void setUseItemHandle(final boolean useItemHandle) {
        this.useItemHandle = useItemHandle;
    }

    public void setHeader(final View header) {
        final boolean changed = header != this.header;
        this.header = header;
        if (changed) {
            notifyDataSetChanged();
        }
    }

    public void setFooter(final View view) {
        this.footer = view;
    }

    public void showFooter(final boolean show) {
        if (DEBUG) {
            Log.d(TAG, "showFooter() called with: show = [" + show + "]");
        }
        if (show == showFooter) {
            return;
        }

        showFooter = show;
        if (show) {
            notifyItemInserted(sizeConsideringHeader());
        } else {
            notifyItemRemoved(sizeConsideringHeader());
        }
    }

    private int adapterOffsetWithoutHeader(final int offset) {
        return offset - (header != null ? 1 : 0);
    }

    private int sizeConsideringHeader() {
        return localItems.size() + (header != null ? 1 : 0);
    }

    public ArrayList<LocalItem> getItemsList() {
        return localItems;
    }

    public List<LocalItem> getCurrentItemsList() {
        return isFilterEnabled ? filteredItems : localItems;
    }

    @Override
    public int getItemCount() {
        int count = (isFilterEnabled?filteredItems:localItems).size();
        if (header != null) {
            count++;
        }
        if (footer != null && showFooter) {
            count++;
        }

        if (DEBUG) {
            Log.d(TAG, "getItemCount() called, count = " + count + ", "
                    + "localItems.size() = " + localItems.size() + ", "
                    + "header = " + header + ", footer = " + footer + ", "
                    + "showFooter = " + showFooter);
        }
        return count;
    }

    @SuppressWarnings("FinalParameters")
    @Override
    public int getItemViewType(int position) {
        if (DEBUG) {
            Log.d(TAG, "getItemViewType() called with: position = [" + position + "]");
        }

        if (header != null && position == 0) {
            return HEADER_TYPE;
        } else if (header != null) {
            position--;
        }
        final List<LocalItem> currentItems = isFilterEnabled ? filteredItems : localItems;
        if (footer != null && position == currentItems.size() && showFooter) {
            return FOOTER_TYPE;
        }
        if (ThemeHelper.shouldUseExperimentalNewUi(localItemBuilder.getContext())) {
            return COMPOSE_HOLDER_TYPE;
        }
        final LocalItem item = currentItems.get(position);
        switch (item.getLocalItemType()) {
            case PLAYLIST_LOCAL_ITEM:
                if (useItemHandle) {
                    if (isGrid(itemViewMode)) {
                        return LOCAL_BOOKMARK_PLAYLIST_GRID_HOLDER_TYPE;
                    }
                    return LOCAL_BOOKMARK_PLAYLIST_HOLDER_TYPE;
                }
                if (itemViewMode == ItemViewMode.CARD) {
                    return LOCAL_PLAYLIST_CARD_HOLDER_TYPE;
                } else if (isGrid(itemViewMode)) {
                    return LOCAL_PLAYLIST_GRID_HOLDER_TYPE;
                } else {
                    return LOCAL_PLAYLIST_HOLDER_TYPE;
                }
            case PLAYLIST_REMOTE_ITEM:
                if (useItemHandle) {
                    if (isGrid(itemViewMode)) {
                        return REMOTE_BOOKMARK_PLAYLIST_GRID_HOLDER_TYPE;
                    }
                    return REMOTE_BOOKMARK_PLAYLIST_HOLDER_TYPE;
                }
                if (itemViewMode == ItemViewMode.CARD) {
                    return REMOTE_PLAYLIST_CARD_HOLDER_TYPE;
                } else if (isGrid(itemViewMode)) {
                    return REMOTE_PLAYLIST_GRID_HOLDER_TYPE;
                } else {
                    return REMOTE_PLAYLIST_HOLDER_TYPE;
                }
            case PLAYLIST_STREAM_ITEM:
                if (itemViewMode == ItemViewMode.CARD) {
                    return STREAM_PLAYLIST_CARD_HOLDER_TYPE;
                } else if (isGrid(itemViewMode)) {
                    return STREAM_PLAYLIST_GRID_HOLDER_TYPE;
                } else {
                    return STREAM_PLAYLIST_HOLDER_TYPE;
                }
            case STATISTIC_STREAM_ITEM:
                if (itemViewMode == ItemViewMode.CARD) {
                    return STREAM_STATISTICS_CARD_HOLDER_TYPE;
                } else if (isGrid(itemViewMode)) {
                    return STREAM_STATISTICS_GRID_HOLDER_TYPE;
                } else {
                    return STREAM_STATISTICS_HOLDER_TYPE;
                }
            default:
                Log.e(TAG, "No holder type has been considered for item: ["
                        + item.getLocalItemType() + "]");
                return -1;
        }
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull final ViewGroup parent,
                                                      final int type) {
        if (DEBUG) {
            Log.d(TAG, "onCreateViewHolder() called with: "
                    + "parent = [" + parent + "], type = [" + type + "]");
        }
        switch (type) {
            case HEADER_TYPE:
                return new HeaderFooterHolder(header);
            case FOOTER_TYPE:
                return new HeaderFooterHolder(footer);
            case COMPOSE_HOLDER_TYPE:
                return new ComposeLocalItemHolder(localItemBuilder, parent, itemViewMode,
                        useItemHandle);
            case LOCAL_PLAYLIST_HOLDER_TYPE:
                return new LocalPlaylistItemHolder(localItemBuilder, parent);
            case LOCAL_PLAYLIST_GRID_HOLDER_TYPE:
                return new LocalPlaylistGridItemHolder(localItemBuilder, parent);
            case LOCAL_BOOKMARK_PLAYLIST_HOLDER_TYPE:
                return new LocalBookmarkPlaylistItemHolder(localItemBuilder, parent);
            case LOCAL_BOOKMARK_PLAYLIST_GRID_HOLDER_TYPE:
                return new LocalBookmarkPlaylistGridItemHolder(localItemBuilder, parent);
            case LOCAL_PLAYLIST_CARD_HOLDER_TYPE:
                return new LocalPlaylistCardItemHolder(localItemBuilder, parent);
            case REMOTE_PLAYLIST_HOLDER_TYPE:
                return new RemotePlaylistItemHolder(localItemBuilder, parent);
            case REMOTE_PLAYLIST_GRID_HOLDER_TYPE:
                return new RemotePlaylistGridItemHolder(localItemBuilder, parent);
            case REMOTE_BOOKMARK_PLAYLIST_HOLDER_TYPE:
                return new RemoteBookmarkPlaylistItemHolder(localItemBuilder, parent);
            case REMOTE_BOOKMARK_PLAYLIST_GRID_HOLDER_TYPE:
                return new RemoteBookmarkPlaylistGridItemHolder(localItemBuilder, parent);
            case REMOTE_PLAYLIST_CARD_HOLDER_TYPE:
                return new RemotePlaylistCardItemHolder(localItemBuilder, parent);
            case STREAM_PLAYLIST_HOLDER_TYPE:
                return new LocalPlaylistStreamItemHolder(localItemBuilder, parent);
            case STREAM_PLAYLIST_GRID_HOLDER_TYPE:
                return new LocalPlaylistStreamGridItemHolder(localItemBuilder, parent);
            case STREAM_PLAYLIST_CARD_HOLDER_TYPE:
                return new LocalPlaylistStreamCardItemHolder(localItemBuilder, parent);
            case STREAM_STATISTICS_HOLDER_TYPE:
                return new LocalStatisticStreamItemHolder(localItemBuilder, parent);
            case STREAM_STATISTICS_GRID_HOLDER_TYPE:
                return new LocalStatisticStreamGridItemHolder(localItemBuilder, parent);
            case STREAM_STATISTICS_CARD_HOLDER_TYPE:
                return new LocalStatisticStreamCardItemHolder(localItemBuilder, parent);
            default:
                Log.e(TAG, "No view type has been considered for holder: [" + type + "]");
                return new FallbackViewHolder(new View(parent.getContext()));
        }
    }

    @SuppressWarnings("FinalParameters")
    @Override
    public void onBindViewHolder(@NonNull final RecyclerView.ViewHolder holder, int position) {
        if (DEBUG) {
            Log.d(TAG, "onBindViewHolder() called with: "
                    + "holder = [" + holder.getClass().getSimpleName() + "], "
                    + "position = [" + position + "]");
        }

        if (holder instanceof LocalItemHolder) {
            // If header isn't null, offset the items by -1
            if (header != null) {
                position--;
            }

            final LocalItem item = (isFilterEnabled ? filteredItems : localItems).get(position);
            ((LocalItemHolder) holder)
                    .updateFromItem(item, recordManager, dateTimeFormatter);
            bindSelection(holder, item);
        } else if (holder instanceof HeaderFooterHolder && position == 0 && header != null) {
            ((HeaderFooterHolder) holder).view = header;
        } else if (holder instanceof HeaderFooterHolder && position == sizeConsideringHeader()
                && footer != null && showFooter) {
            ((HeaderFooterHolder) holder).view = footer;
        }
    }

    @Override
    public void onBindViewHolder(@NonNull final RecyclerView.ViewHolder holder, final int position,
                                 @NonNull final List<Object> payloads) {
        if (!payloads.isEmpty() && holder instanceof LocalItemHolder) {
            for (final Object payload : payloads) {
                if (payload == SELECTION_PAYLOAD) {
                    final List<LocalItem> currentItems =
                            isFilterEnabled ? filteredItems : localItems;
                    final int index = header == null ? position : position - 1;
                    if (index >= 0 && index < currentItems.size()) {
                        bindSelection(holder, currentItems.get(index));
                    }
                } else if (payload instanceof StreamStateEntity) {
                    ((LocalItemHolder) holder).updateState(localItems
                            .get(header == null ? position : position - 1), recordManager);
                } else if (payload instanceof Boolean) {
                    ((LocalItemHolder) holder).updateState(localItems
                            .get(header == null ? position : position - 1), recordManager);
                }
            }
        } else {
            onBindViewHolder(holder, position);
        }
    }

    public GridLayoutManager.SpanSizeLookup getSpanSizeLookup(final int spanCount) {
        return new GridLayoutManager.SpanSizeLookup() {
            @Override
            public int getSpanSize(final int position) {
                final int type = getItemViewType(position);
                return type == HEADER_TYPE || type == FOOTER_TYPE ? spanCount : 1;
            }
        };
    }

    public void filter(final String text) {
        currentFilterText = text;
        reapplyFilter();
        notifyDataSetChanged();
    }

    public void clearFilter() {
        filter("");
    }

    private void reapplyFilter() {
        final boolean byMode = playlistFilter != null && playlistFilter != PlaylistFilter.ALL;
        final String query = currentFilterText.toLowerCase(Locale.ROOT);
        isFilterEnabled = unfinishedOnly || folderFilter != null || byMode || !query.isEmpty();
        filteredItems.clear();
        if (!isFilterEnabled) {
            return;
        }
        for (final LocalItem item : localItems) {
            if (unfinishedOnly && item instanceof PlaylistStreamEntry entry
                    && PlaylistProgress.finished(entry)) {
                continue;
            }
            if (folderFilter != null && item instanceof PlaylistLocalItem playlist
                    && !folderFilter.test(playlist)) {
                continue;
            }
            if (byMode && item instanceof PlaylistLocalItem playlist
                    && MusicPlaylists.isPinned(localItemBuilder.getContext(), playlist)
                            != (playlistFilter == PlaylistFilter.MUSIC)) {
                continue;
            }
            if (query.isEmpty() || matchesText(item, query)) {
                filteredItems.add(item);
            }
        }
    }

    private static boolean matchesText(final LocalItem item, final String query) {
        if (item instanceof PlaylistLocalItem playlist) {
            final String name = playlist.getOrderingName();
            return name != null && name.toLowerCase(Locale.ROOT).contains(query);
        }
        final var stream = switch (item) {
            case PlaylistStreamEntry entry -> entry.getStreamEntity();
            case StreamStatisticsEntry entry -> entry.getStreamEntity();
            default -> null;
        };
        return stream != null && (stream.getTitle().toLowerCase(Locale.ROOT).contains(query)
                || stream.getUploader().toLowerCase(Locale.ROOT).contains(query));
    }

    public void sort(SortMode sortMode) {
        switch (sortMode) {
            case SORT_NAME:
                Collections.sort(localItems, (o1, o2) -> {
                    if (o1 instanceof PlaylistStreamEntry && o2 instanceof PlaylistStreamEntry) {
                        return utils.compareNames(((PlaylistStreamEntry) o1).getStreamEntity().getTitle(), ((PlaylistStreamEntry) o2).getStreamEntity().getTitle());
                    } else {
                        return 0;
                    }
                });
                break;
            case SORT_NAME_REVERSE:
                Collections.sort(localItems, (o1, o2) -> {
                    if (o1 instanceof PlaylistStreamEntry && o2 instanceof PlaylistStreamEntry) {
                        return utils.compareNames(((PlaylistStreamEntry) o2).getStreamEntity().getTitle(), ((PlaylistStreamEntry) o1).getStreamEntity().getTitle());
                    } else {
                        return 0;
                    }
                });
                break;
            case CHANNEL:
            case CHANNEL_REVERSE:
                localItems.sort((first, second) -> {
                    if (first instanceof PlaylistStreamEntry a
                            && second instanceof PlaylistStreamEntry b) {
                        final String left = a.getStreamEntity().getUploader();
                        final String right = b.getStreamEntity().getUploader();
                        final int byChannel = sortMode == SortMode.CHANNEL
                                ? utils.compareNames(left, right) : utils.compareNames(right, left);
                        return byChannel != 0 ? byChannel
                                : Integer.compare(a.getJoinIndex(), b.getJoinIndex());
                    }
                    return 0;
                });
                break;
            case DURATION:
            case DURATION_REVERSE:
                final boolean durAsc = sortMode == SortMode.DURATION;
                Collections.sort(localItems, (o1, o2) -> {
                    if (o1 instanceof PlaylistStreamEntry && o2 instanceof PlaylistStreamEntry) {
                        final int c = Long.compare(
                                ((PlaylistStreamEntry) o1).getStreamEntity().getDuration(),
                                ((PlaylistStreamEntry) o2).getStreamEntity().getDuration());
                        return durAsc ? c : -c;
                    }
                    return 0;
                });
                break;
            case ORIGIN:
                Collections.sort(localItems, (o1, o2) -> {
                    if (o1 instanceof PlaylistStreamEntry && o2 instanceof PlaylistStreamEntry) {
                        return ((PlaylistStreamEntry) o1).getJoinIndex() - ((PlaylistStreamEntry) o2).getJoinIndex();
                    } else {
                        return 0;
                    }
                });
                break;
            case ORIGIN_REVERSE:
                Collections.sort(localItems, (o1, o2) -> {
                    if (o1 instanceof PlaylistStreamEntry && o2 instanceof PlaylistStreamEntry) {
                        return ((PlaylistStreamEntry) o2).getJoinIndex() - ((PlaylistStreamEntry) o1).getJoinIndex();
                    } else {
                        return 0;
                    }
                });
                break;
        }
        reapplyFilter();
        notifyDataSetChanged();
    }
}
