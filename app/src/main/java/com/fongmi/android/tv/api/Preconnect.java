package com.fongmi.android.tv.api;

import java.io.IOException;
import java.net.URI;
import java.util.Collections;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

import com.github.catvod.crawler.SpiderDebug;
import com.github.catvod.net.OkHttp;

import okhttp3.Call;
import okhttp3.Callback;
import okhttp3.Request;
import okhttp3.Response;

public final class Preconnect {

    private static final int MAX_TRACKED_HOSTS = 64;

    private static final Set<String> warmedHosts = Collections.newSetFromMap(new ConcurrentHashMap<>());
    private static final AtomicInteger warmedCount = new AtomicInteger();

    private Preconnect() {
    }

    public static void warm(String url, Map<String, String> headers) {
        if (url == null || url.trim().isEmpty()) return;
        String link = url;
        String host = hostOf(link);
        if (host == null) return;
        if (!warmedHosts.add(host)) return;
        if (warmedCount.incrementAndGet() > MAX_TRACKED_HOSTS) {
            warmedHosts.clear();
            warmedCount.set(1);
            warmedHosts.add(host);
        }
        try {
            Request.Builder builder = new Request.Builder().url(link).head();
            if (headers != null) {
                for (Map.Entry<String, String> entry : headers.entrySet()) {
                    String name = entry.getKey();
                    String value = entry.getValue();
                    if (name == null || name.trim().isEmpty() || value == null || value.trim().isEmpty()) continue;
                    builder.header(name, value);
                }
            }
            OkHttp.client().newCall(builder.build()).enqueue(new Callback() {
                @Override
                public void onFailure(Call call, IOException e) {
                }

                @Override
                public void onResponse(Call call, Response response) {
                    response.close();
                }
            });
            SpiderDebug.log("csp-warmup", "echo-preconnect %s", host);
        } catch (Throwable t) {
            SpiderDebug.log("csp-warmup", "echo-preconnect failed %s", t.getMessage());
        }
    }

    private static String hostOf(String url) {
        if (!url.startsWith("http://") && !url.startsWith("https://")) return null;
        try {
            String host = URI.create(url).getHost();
            if (host == null) return null;
            if ("127.0.0.1".equals(host) || "localhost".equals(host) || "::1".equals(host)) return null;
            return host;
        } catch (Throwable t) {
            return null;
        }
    }
}
