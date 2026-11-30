package com.carhome;

import android.os.SystemClock;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;

/**
 * Routes from the FOSSGIS Valhalla server, without traffic. Its terms: at most one request a second,
 * an identifying User-Agent and X-Client-Id, and the OpenStreetMap credit that Home shows.
 */
final class Router {

    interface Callback {
        /** On the main thread; null when no route could be had. */
        void onRoute(Route route);
    }

    private static final String TAG = "Router";
    private static final String SERVER = "https://valhalla1.openstreetmap.de/route?json=";
    private static final String CLIENT_ID = "carhome-headunit";
    private static final long MIN_INTERVAL_MS = 1100;

    private final Background background = new Background();
    /** Worker thread only. */
    private long lastRequest;

    /** bearing is the car's heading in degrees, or NaN; it keeps a new route from starting with a U-turn. */
    void route(double fromLat, double fromLon, float bearing, double toLat, double toLon, String name, Callback callback) {
        background.run(() -> {
            Route route = null;
            try {
                long wait = lastRequest + MIN_INTERVAL_MS - SystemClock.elapsedRealtime();
                if (wait > 0) Thread.sleep(wait);
                lastRequest = SystemClock.elapsedRealtime();
                JSONObject from = new JSONObject().put("lat", fromLat).put("lon", fromLon);
                if (!Float.isNaN(bearing)) from.put("heading", Math.round(bearing)).put("heading_tolerance", 60);
                JSONObject request = new JSONObject()
                        .put("locations", new JSONArray().put(from).put(new JSONObject().put("lat", toLat).put("lon", toLon)))
                        .put("costing", "auto")
                        .put("units", "kilometers")
                        .put("directions_options", new JSONObject().put("language", "en-US"));
                route = parse(Http.getText(SERVER + URLEncoder.encode(request.toString(), "UTF-8"),
                        "X-Client-Id", CLIENT_ID), name);
            } catch (IOException | JSONException | RuntimeException e) {
                Log.w(TAG, "route failed", e);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
            Route result = route;
            background.post(() -> callback.onRoute(result));
        });
    }

    void close() {
        background.close();
    }

    static Route parse(String json, String destination) throws JSONException {
        JSONObject leg = new JSONObject(json).getJSONObject("trip").getJSONArray("legs").getJSONObject(0);
        double[] points = Polyline.decode(leg.getString("shape"), 6);
        JSONArray raw = leg.getJSONArray("maneuvers");
        if (points.length < 4 || raw.length() == 0) throw new JSONException("route without a path");
        List<Route.Maneuver> maneuvers = new ArrayList<>(raw.length());
        for (int i = 0; i < raw.length(); i++) {
            JSONObject m = raw.getJSONObject(i);
            int begin = m.getInt("begin_shape_index");
            if (begin < 0 || begin >= points.length / 2) throw new JSONException("maneuver outside the route");
            maneuvers.add(new Route.Maneuver(m.getInt("type"), translateInstruction(m.getString("instruction")), begin, m.optDouble("time", 0)));
        }
        return new Route(points, maneuvers, destination);
    }

    private static String translateInstruction(String s) {
        if (s == null || s.isEmpty()) return "";
        String t = s;
        String[][] rules = {
            {"You have arrived at your destination, on the right.", "Anda telah tiba di tujuan, di sebelah kanan."},
            {"You have arrived at your destination, on the left.", "Anda telah tiba di tujuan, di sebelah kiri."},
            {"You have arrived at your destination.", "Anda telah tiba di tujuan."},
            {"You have arrived at ", "Anda telah tiba di "},
            {"Make a sharp right onto ", "Belok tajam ke kanan menuju "},
            {"Make a sharp left onto ", "Belok tajam ke kiri menuju "},
            {"Make a sharp right", "Belok tajam ke kanan"},
            {"Make a sharp left", "Belok tajam ke kiri"},
            {"Make a right U-turn onto ", "Putar balik ke kanan menuju "},
            {"Make a left U-turn onto ", "Putar balik ke kiri menuju "},
            {"Make a right U-turn", "Putar balik ke kanan"},
            {"Make a left U-turn", "Putar balik ke kiri"},
            {"Turn right onto ", "Belok kanan ke "},
            {"Turn left onto ", "Belok kiri ke "},
            {"Turn right to stay on ", "Belok kanan tetap di "},
            {"Turn left to stay on ", "Belok kiri tetap di "},
            {"Turn right", "Belok kanan"},
            {"Turn left", "Belok kiri"},
            {"Bear right onto ", "Serong kanan ke "},
            {"Bear left onto ", "Serong kiri ke "},
            {"Bear right", "Serong kanan"},
            {"Bear left", "Serong kiri"},
            {"Keep right onto ", "Ambil lajur kanan menuju "},
            {"Keep left onto ", "Ambil lajur kiri menuju "},
            {"Keep right to take ", "Ambil lajur kanan masuk ke "},
            {"Keep left to take ", "Ambil lajur kiri masuk ke "},
            {"Keep right", "Tetap di jalur kanan"},
            {"Keep left", "Tetap di jalur kiri"},
            {"Continue straight onto ", "Lurus terus ke "},
            {"Continue onto ", "Lanjut ke "},
            {"Continue", "Lurus terus"},
            {"Drive north on ", "Jalan ke utara di "},
            {"Drive south on ", "Jalan ke selatan di "},
            {"Drive east on ", "Jalan ke timur di "},
            {"Drive west on ", "Jalan ke barat di "},
            {"Drive northeast on ", "Jalan ke timur laut di "},
            {"Drive northwest on ", "Jalan ke barat laut di "},
            {"Drive southeast on ", "Jalan ke tenggara di "},
            {"Drive southwest on ", "Jalan ke barat daya di "},
            {"Drive north", "Jalan ke arah utara"},
            {"Drive south", "Jalan ke arah selatan"},
            {"Drive east", "Jalan ke arah timur"},
            {"Drive west", "Jalan ke arah barat"},
            {"Enter the roundabout and take the ", "Masuk bundaran dan ambil pintu keluar ke-"},
            {"Exit the roundabout onto ", "Keluar bundaran menuju "},
            {"Exit the roundabout", "Keluar dari bundaran"},
            {"Take the ramp on the right onto ", "Ambil jalan keluar kanan menuju "},
            {"Take the ramp on the left onto ", "Ambil jalan keluar kiri menuju "},
            {"Take the ramp onto ", "Ambil jalan keluar menuju "},
            {"Take the exit on the right", "Ambil pintu keluar di sebelah kanan"},
            {"Take the exit on the left", "Ambil pintu keluar di sebelah kiri"},
            {"Take exit ", "Ambil pintu keluar "},
            {"Merge onto ", "Bergabung ke "},
            {"Merge right", "Bergabung ke kanan"},
            {"Merge left", "Bergabung ke kiri"},
            {"1st exit onto ", "1 menuju "},
            {"2nd exit onto ", "2 menuju "},
            {"3rd exit onto ", "3 menuju "},
            {"4th exit onto ", "4 menuju "},
            {"5th exit onto ", "5 menuju "},
            {"1st exit", "1"},
            {"2nd exit", "2"},
            {"3rd exit", "3"},
            {"4th exit", "4"},
            {"5th exit", "5"},
            {", on the right.", ", di sebelah kanan."},
            {", on the left.", ", di sebelah kiri."},
            {" toward ", " arah "},
            {" onto ", " menuju "}
        };
        for (String[] r : rules) {
            t = t.replace(r[0], r[1]);
        }
        return t;
    }
}
