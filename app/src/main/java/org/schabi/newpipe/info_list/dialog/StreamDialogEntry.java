package org.schabi.newpipe.info_list.dialog;

import android.content.Context;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.StringRes;
import androidx.fragment.app.Fragment;

import org.schabi.newpipe.extractor.stream.StreamInfoItem;

public class StreamDialogEntry {

    @StringRes
    public final int resource;
    @DrawableRes
    public final int icon;
    @NonNull
    public final StreamDialogEntryAction action;

    public StreamDialogEntry(@StringRes final int resource, @DrawableRes final int icon,
                             @NonNull final StreamDialogEntryAction action) {
        this.resource = resource;
        this.icon = icon;
        this.action = action;
    }

    public String getString(@NonNull final Context context) {
        return context.getString(resource);
    }

    public interface StreamDialogEntryAction {
        void onClick(Fragment fragment, StreamInfoItem infoItem);
    }
}
