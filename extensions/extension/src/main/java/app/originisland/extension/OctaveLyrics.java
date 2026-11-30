package app.originisland.extension;

import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Loads the synced lyrics (LRC) of the song that plays from LRCLIB, for the lyrics of the music card.
 * Octave loads lyrics for its own player from several sources, and keeps them in classes that are
 * obfuscated, so the card gets its lyrics from here instead.
 */
final class OctaveLyrics {

    private static final String TAG = "OriginIslandOctave";
    private static final String API = "https://lrclib.net/api/";
    private static final String USER_AGENT = "OctaveOriginIslandPatch (https://github.com/JacksonJones2003/origin-island-patches)";
    private static final int MAX_CACHED = 24;

    private static final ExecutorService loader = Executors.newSingleThreadExecutor();

    /**
     * Lyrics by the media id of the song, and an empty text for a song that has none.
     */
    private static final Map<String, String> cache = new LinkedHashMap<String, String>() {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, String> eldest) {
            return size() > MAX_CACHED;
        }
    };

    private static volatile String latestMediaId = "";

    private OctaveLyrics() {
    }

    /**
     * Loads the lyrics of the song in the background, and passes them on to the card.
     */
    static void load(String mediaId, String title, String artist, String album, long durationMs) {
        latestMediaId = mediaId;
        if (title == null || title.isEmpty()) {
            return;
        }

        String cached;
        synchronized (cache) {
            cached = cache.get(mediaId);
        }
        if (cached != null) {
            if (!cached.isEmpty()) {
                OctaveMusicCardPatch.onLyricsChanged(mediaId, cached);
            }
            return;
        }

        loader.execute(() -> {
            // Songs can change quickly, and only the one that plays is worth a request.
            if (!mediaId.equals(latestMediaId)) {
                return;
            }

            String lrc = "";
            try {
                lrc = fetch(title, artist, album, durationMs);
            } catch (Exception ex) {
                Log.e(TAG, "Lyrics failure", ex);
                // Not cached, so it is tried again the next time the song plays.
                return;
            }

            synchronized (cache) {
                cache.put(mediaId, lrc);
            }
            Log.i(TAG, "Lyrics loaded: " + lrc.length() + " characters");
            if (!lrc.isEmpty() && mediaId.equals(latestMediaId)) {
                OctaveMusicCardPatch.onLyricsChanged(mediaId, lrc);
            }
        });
    }

    private static String fetch(String title, String artist, String album, long durationMs) throws Exception {
        StringBuilder get = new StringBuilder(API).append("get?track_name=").append(encode(title));
        if (artist != null && !artist.isEmpty()) {
            get.append("&artist_name=").append(encode(artist));
        }
        if (album != null && !album.isEmpty()) {
            get.append("&album_name=").append(encode(album));
        }
        if (durationMs > 0) {
            get.append("&duration=").append(Math.round(durationMs / 1000.0));
        }

        String body = request(get.toString());
        if (body != null) {
            String synced = new JSONObject(body).optString("syncedLyrics", "");
            if (!synced.trim().isEmpty() && !"null".equals(synced)) {
                return synced;
            }
        }

        // Not found by all of it, so the closest synced match by name is taken.
        StringBuilder search = new StringBuilder(API).append("search?track_name=").append(encode(title));
        if (artist != null && !artist.isEmpty()) {
            search.append("&artist_name=").append(encode(artist));
        }
        body = request(search.toString());
        if (body == null) {
            return "";
        }

        JSONArray results = new JSONArray(body);
        for (int i = 0; i < results.length(); i++) {
            JSONObject result = results.optJSONObject(i);
            if (result == null) {
                continue;
            }
            String synced = result.optString("syncedLyrics", "");
            double duration = result.optDouble("duration", -1);
            boolean sameLength = durationMs <= 0 || duration < 0 || Math.abs(duration * 1000 - durationMs) <= 5000;
            if (sameLength && !synced.trim().isEmpty() && !"null".equals(synced)) {
                return synced;
            }
        }
        return "";
    }

    /**
     * @return The body of the answer, or null if there is none for it (such as a song that is not known).
     */
    private static String request(String address) throws Exception {
        HttpURLConnection connection = (HttpURLConnection) new URL(address).openConnection();
        connection.setConnectTimeout(10_000);
        connection.setReadTimeout(10_000);
        connection.setRequestProperty("User-Agent", USER_AGENT);
        try {
            if (connection.getResponseCode() != 200) {
                return null;
            }
            try (InputStream stream = connection.getInputStream()) {
                ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                byte[] buffer = new byte[8192];
                int read;
                while ((read = stream.read(buffer)) != -1) {
                    bytes.write(buffer, 0, read);
                }
                return bytes.toString("UTF-8");
            }
        } finally {
            connection.disconnect();
        }
    }

    private static String encode(String text) throws Exception {
        return URLEncoder.encode(text, "UTF-8");
    }
}
