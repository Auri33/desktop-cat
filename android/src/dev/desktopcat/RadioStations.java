package dev.desktopcat;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

final class RadioStations {
    static final String[] VOLUME_LABELS = {"0 %","25 %","50 %","75 %","100 %"};
    private static final int MAX_BYTES = 262_144;
    private static final int MAX_IMPORTED = 100;

    static final class Station {
        final String name,url;
        Station(String name,String url) { this.name=name; this.url=url; }
    }

    private RadioStations() {}

    static List<Station> stations(Context context) {
        List<Station> stations = new ArrayList<>();
        try (InputStream input = context.getAssets().open("radio/christmas.m3u")) {
            stations.addAll(parse(read(input)));
        } catch (IOException ignored) {
            // Imported playlists are still available if the sample list is missing.
        }
        stations.addAll(parse(CatView.prefs(context).getString("radio_stations","")));
        return stations;
    }

    static Station selected(Context context) {
        List<Station> stations = stations(context);
        String url = CatView.prefs(context).getString("radio_station","");
        for (Station station : stations) if (station.url.equals(url)) return station;
        return stations.isEmpty() ? null : stations.get(0);
    }

    static boolean importPlaylist(Context context,Uri uri) throws IOException {
        List<Station> incoming;
        try (InputStream input = context.getContentResolver().openInputStream(uri)) {
            if (input == null) return false;
            incoming = parse(read(input));
        }
        if (incoming.isEmpty()) return false;
        SharedPreferences prefs = CatView.prefs(context);
        List<Station> imported = parse(prefs.getString("radio_stations",""));
        Set<String> seen = new HashSet<>();
        for (Station station : stations(context)) seen.add(station.url);
        for (Station station : incoming) {
            if (imported.size() >= MAX_IMPORTED) break;
            if (seen.add(station.url)) imported.add(station);
        }
        StringBuilder text = new StringBuilder("#EXTM3U\n");
        for (Station station : imported) {
            text.append("#EXTINF:-1,").append(station.name).append('\n').append(station.url).append('\n');
        }
        prefs.edit().putString("radio_stations",text.toString()).apply();
        return true;
    }

    private static String read(InputStream input) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int count;
        while ((count=input.read(buffer)) != -1) {
            if (bytes.size()+count > MAX_BYTES) throw new IOException("Playlist too large");
            bytes.write(buffer,0,count);
        }
        return bytes.toString(StandardCharsets.UTF_8.name());
    }

    private static List<Station> parse(String text) {
        List<Station> stations = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        String name = "";
        for (String line : text.replaceFirst("^\ufeff","").split("\\r?\\n")) {
            line = line.trim();
            if (line.startsWith("#EXTINF:") && line.indexOf(',') >= 0) {
                name = line.substring(line.indexOf(',')+1).trim();
            } else if (!line.isEmpty() && !line.startsWith("#")) {
                String title = name.isEmpty() ? line : name;
                name = "";
                if (line.length() <= 4096 && (line.startsWith("https://") || line.startsWith("http://"))
                    && Uri.parse(line).getHost() != null && !line.matches(".*\\s.*") && seen.add(line)) {
                    stations.add(new Station(title.substring(0,Math.min(title.length(),100)),line));
                }
                if (stations.size() >= MAX_IMPORTED) break;
            }
        }
        return stations;
    }
}
