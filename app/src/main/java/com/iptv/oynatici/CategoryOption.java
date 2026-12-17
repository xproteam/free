package com.iptv.oynatici;

public class CategoryOption {
    public final String id;
    public final String title;

    public CategoryOption(String id, String title) {
        this.id = id;
        this.title = title;
    }

    @Override
    public String toString() {
        return title;
    }
}
