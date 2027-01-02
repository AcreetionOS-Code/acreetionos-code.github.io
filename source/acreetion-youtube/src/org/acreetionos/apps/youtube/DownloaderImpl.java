package org.acreetionos.apps.youtube;

import org.schabi.newpipe.extractor.downloader.Downloader;
import org.schabi.newpipe.extractor.downloader.Request;
import org.schabi.newpipe.extractor.downloader.Response;
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** HttpURLConnection-backed NewPipeExtractor downloader. No OkHttp/AndroidX needed. */
public class DownloaderImpl extends Downloader {
    @Override
    public Response execute(Request request) throws IOException, ReCaptchaException {
        String method = request.httpMethod() == null ? "GET" : request.httpMethod();
        URL url = new URL(request.url());
        HttpURLConnection conn = (HttpURLConnection) url.openConnection();
        conn.setRequestMethod(method);
        conn.setInstanceFollowRedirects(true);
        conn.setConnectTimeout(20000);
        conn.setReadTimeout(30000);
        conn.setRequestProperty("User-Agent", YouTubeApi.DESKTOP_UA);
        if (request.headers() != null) {
            for (Map.Entry<String, List<String>> e : request.headers().entrySet()) {
                if (e.getKey() == null || e.getValue() == null) continue;
                boolean first = true;
                for (String v : e.getValue()) {
                    if (v == null) continue;
                    if (first) {
                        conn.setRequestProperty(e.getKey(), v);
                        first = false;
                    } else {
                        conn.addRequestProperty(e.getKey(), v);
                    }
                }
            }
        }
        byte[] data = request.dataToSend();
        if (data != null && data.length > 0) {
            conn.setDoOutput(true);
            try (OutputStream os = conn.getOutputStream()) {
                os.write(data);
            }
        }
        int code = conn.getResponseCode();
        String msg = conn.getResponseMessage();
        Map<String, List<String>> headers = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        for (Map.Entry<String, List<String>> e : conn.getHeaderFields().entrySet()) {
            if (e.getKey() == null) continue;
            headers.put(e.getKey(), e.getValue());
        }
        InputStream in = code >= 400 ? conn.getErrorStream() : conn.getInputStream();
        String body = "";
        if (in != null && !"HEAD".equalsIgnoreCase(method)) {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
            in.close();
            body = bos.toString("UTF-8");
        }
        String latest = conn.getURL().toString();
        conn.disconnect();
        if (code == 429) {
            throw new ReCaptchaException("HTTP 429 rate limit from YouTube", latest);
        }
        return new Response(code, msg, headers, body, latest);
    }
}
