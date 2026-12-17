package com.iptv.oynatici;

import android.util.JsonReader;
import android.util.JsonToken;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

public class XtreamVodLoader {

    private static final int CONNECT_TIMEOUT_MS = 15_000;
    private static final int READ_TIMEOUT_MS = 30_000;

    /**
     * Büyük JSON yanıtlarını bellekte String olarak biriktirmeden
     * InputStream -> JsonReader ile akış (streaming) halinde okur.
     * OutOfMemoryError hatasını önler.
     */
    public static List<VodMovie> fetchVodStreams(String vodApiUrl) throws IOException {
        HttpURLConnection conn = null;
        try {
            URL url = new URL(vodApiUrl);
            conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
            conn.setReadTimeout(READ_TIMEOUT_MS);
            conn.setRequestProperty("Accept", "application/json");
            conn.setRequestProperty("Connection", "close");

            int code = conn.getResponseCode();
            if (code != HttpURLConnection.HTTP_OK) {
                throw new IOException("HTTP hata kodu: " + code);
            }

            try (InputStream rawIn = new BufferedInputStream(conn.getInputStream(), 32 * 1024);
                 InputStreamReader isr = new InputStreamReader(rawIn, StandardCharsets.UTF_8);
                 JsonReader reader = new JsonReader(isr)) {

                reader.setLenient(true);
                return parseRoot(reader);
            }
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }

    private static List<VodMovie> parseRoot(JsonReader reader) throws IOException {
        List<VodMovie> result = new ArrayList<>();
        JsonToken token = reader.peek();

        if (token == JsonToken.BEGIN_ARRAY) {
            reader.beginArray();
            while (reader.hasNext()) {
                VodMovie movie = readMovieObject(reader);
                if (movie != null) {
                    result.add(movie);
                }
            }
            reader.endArray();
        } else if (token == JsonToken.BEGIN_OBJECT) {
            reader.beginObject();
            while (reader.hasNext()) {
                String name = reader.nextName();
                if (("vod_streams".equals(name) || "streams".equals(name) || "data".equals(name))
                        && reader.peek() == JsonToken.BEGIN_ARRAY) {
                    reader.beginArray();
                    while (reader.hasNext()) {
                        VodMovie movie = readMovieObject(reader);
                        if (movie != null) {
                            result.add(movie);
                        }
                    }
                    reader.endArray();
                } else {
                    reader.skipValue();
                }
            }
            reader.endObject();
        } else {
            reader.skipValue();
        }

        return result;
    }

    private static VodMovie readMovieObject(JsonReader reader) throws IOException {
        if (reader.peek() != JsonToken.BEGIN_OBJECT) {
            reader.skipValue();
            return null;
        }

        String streamId = "";
        String name = "";
        String streamIcon = "";
        String categoryId = "";
        String containerExtension = "";
        String rating = "";

        reader.beginObject();
        while (reader.hasNext()) {
            String key = reader.nextName();
            if (reader.peek() == JsonToken.NULL) {
                reader.nextNull();
                continue;
            }

            switch (key) {
                case "stream_id":
                    streamId = readScalarAsString(reader);
                    break;
                case "name":
                    name = readScalarAsString(reader);
                    break;
                case "stream_icon":
                    streamIcon = readScalarAsString(reader);
                    break;
                case "category_id":
                    categoryId = readScalarAsString(reader);
                    break;
                case "container_extension":
                    containerExtension = readScalarAsString(reader);
                    break;
                case "rating":
                    rating = readScalarAsString(reader);
                    break;
                default:
                    reader.skipValue();
                    break;
            }
        }
        reader.endObject();

        if (streamId.isEmpty() && name.isEmpty()) {
            return null;
        }
        return new VodMovie(streamId, name, streamIcon, categoryId, containerExtension, rating);
    }

    private static String readScalarAsString(JsonReader reader) throws IOException {
        JsonToken peek = reader.peek();
        if (peek == JsonToken.STRING || peek == JsonToken.NUMBER || peek == JsonToken.BOOLEAN) {
            return reader.nextString();
        }
        reader.skipValue();
        return "";
    }
}
