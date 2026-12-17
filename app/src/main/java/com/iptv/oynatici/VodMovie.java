package com.iptv.oynatici;

public class VodMovie {
    public final String streamId;
    public final String name;
    public final String streamIcon;
    public final String categoryId;
    public final String containerExtension;
    public final String rating;

    public VodMovie(
            String streamId,
            String name,
            String streamIcon,
            String categoryId,
            String containerExtension,
            String rating
    ) {
        this.streamId = streamId;
        this.name = name;
        this.streamIcon = streamIcon;
        this.categoryId = categoryId;
        this.containerExtension = containerExtension;
        this.rating = rating;
    }
}
