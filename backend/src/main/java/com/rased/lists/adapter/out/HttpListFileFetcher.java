package com.rased.lists.adapter.out;

import com.rased.lists.domain.ListSource;
import com.rased.lists.port.ListFileFetcher;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.springframework.stereotype.Component;

/** Downloads list files over HTTPS with the JDK HTTP client, timeouts and a size limit. */
@Component
class HttpListFileFetcher implements ListFileFetcher {

    private final ListsProperties properties;
    private final HttpClient client;

    HttpListFileFetcher(ListsProperties properties) {
        this.properties = properties;
        this.client = HttpClient.newBuilder()
                .connectTimeout(properties.connectTimeout())
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
    }

    @Override
    public FetchedFile fetch(ListSource source) {
        String url = properties.urls().get(source);
        if (url == null || url.isBlank()) {
            throw new ListFetchException("no URL configured for " + source);
        }
        var request = HttpRequest.newBuilder(URI.create(url))
                .timeout(properties.readTimeout())
                .header("Accept", "application/xml, text/xml")
                .GET()
                .build();
        try {
            HttpResponse<InputStream> response = client.send(request, HttpResponse.BodyHandlers.ofInputStream());
            try (InputStream body = response.body()) {
                if (response.statusCode() != 200) {
                    throw new ListFetchException(source + " answered HTTP " + response.statusCode());
                }
                byte[] content = body.readNBytes((int) Math.min(Integer.MAX_VALUE - 8, properties.maxFileBytes() + 1));
                if (content.length > properties.maxFileBytes()) {
                    throw new ListFetchException(
                            source + " file is larger than " + properties.maxFileBytes() + " bytes");
                }
                return new FetchedFile(content, url);
            }
        } catch (IOException e) {
            throw new ListFetchException(source + " download failed: " + e.getMessage(), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ListFetchException(source + " download interrupted", e);
        }
    }
}
