package org.schabi.newpipe.util;

import org.schabi.newpipe.extractor.InfoItem;
import org.schabi.newpipe.extractor.ListInfo;
import org.schabi.newpipe.extractor.linkhandler.ListLinkHandler;
import org.schabi.newpipe.extractor.stream.StreamInfo;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class RelatedItemInfo extends ListInfo<InfoItem> {
    public RelatedItemInfo(final int serviceId, final ListLinkHandler listUrlIdHandler,
                           final String name) {
        super(serviceId, listUrlIdHandler, name);
    }

    public static RelatedItemInfo getInfo(final StreamInfo info) {
        return getInfo(info, info.getRelatedItems());
    }

    public static RelatedItemInfo empty(final int serviceId, final String id,
                                        final String url, final String name) {
        final String link = url == null ? "" : url;
        final RelatedItemInfo result = new RelatedItemInfo(serviceId,
                new ListLinkHandler(link, link, id, Collections.emptyList(), null),
                name == null ? "" : name);
        result.setRelatedItems(Collections.emptyList());
        return result;
    }

    public static RelatedItemInfo getInfo(final StreamInfo info,
                                          final List<? extends InfoItem> items) {
        final ListLinkHandler handler = new ListLinkHandler(
                info.getOriginalUrl(), info.getUrl(), info.getId(), Collections.emptyList(), null);
        final RelatedItemInfo relatedItemInfo = new RelatedItemInfo(
                info.getServiceId(), handler, info.getName());
        relatedItemInfo.setRelatedItems(new ArrayList<>(items));
        return relatedItemInfo;
    }

    public RelatedItemInfo withItems(final List<? extends InfoItem> items) {
        final ListLinkHandler handler = new ListLinkHandler(getOriginalUrl(), getUrl(), getId(),
                Collections.emptyList(), null);
        final RelatedItemInfo result = new RelatedItemInfo(getServiceId(), handler, getName());
        result.setRelatedItems(new ArrayList<>(items));
        return result;
    }
}
