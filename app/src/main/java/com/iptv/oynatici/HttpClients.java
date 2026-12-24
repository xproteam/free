package com.iptv.oynatici;

import java.util.concurrent.TimeUnit;

import okhttp3.OkHttpClient;

/** Oynatıcılar arasında paylaşılan tek OkHttp istemcisi (bağlantı havuzu yeniden kullanılır). */
final class HttpClients {

    private static OkHttpClient client;

    private HttpClients() {
    }

    static synchronized OkHttpClient get() {
        if (client == null) {
            client = new OkHttpClient.Builder()
                    .connectTimeout(15, TimeUnit.SECONDS)
                    .readTimeout(30, TimeUnit.SECONDS)
                    .followRedirects(true)
                    .followSslRedirects(true)
                    .retryOnConnectionFailure(true)
                    .build();
        }
        return client;
    }
}
