package com.iptv.oynatici;

public class MediaItem {
    public enum Kind {
        LIVE,
        VOD,
        SERIES
    }

    public final Kind kind;
    public final String id;
    public final String name;
    public final String groupOrCategoryId;
    public final String groupTitle;
    public final String streamIcon;
    public final String ext;
    public final String rating;
    public final String directUrl;

    public MediaItem(
            Kind kind,
            String id,
            String name,
            String groupOrCategoryId,
            String groupTitle,
            String streamIcon,
            String ext,
            String rating,
            String directUrl
    ) {
        this.kind = kind;
        this.id = id;
        this.name = name;
        this.groupOrCategoryId = groupOrCategoryId;
        this.groupTitle = groupTitle;
        this.streamIcon = streamIcon;
        this.ext = ext;
        this.rating = rating;
        this.directUrl = directUrl;
    }

    public String resolvePlayUrl(String baseHost, String username, String password) {
        if (directUrl != null && !directUrl.trim().isEmpty()) {
            return directUrl.trim();
        }
        if (baseHost == null || baseHost.isEmpty() || username == null || password == null) {
            return "";
        }
        if (kind == Kind.LIVE) {
            return baseHost + "/live/" + username + "/" + password + "/" + id + ".ts";
        }
        if (kind == Kind.VOD) {
            String extension = (ext == null || ext.trim().isEmpty()) ? "mp4" : ext.trim();
            return baseHost + "/movie/" + username + "/" + password + "/" + id + "." + extension;
        }
        return "";
    }
}
