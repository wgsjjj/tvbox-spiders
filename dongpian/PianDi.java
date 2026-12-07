package com.github.catvod.spider;

import android.content.Context;

import com.github.catvod.crawler.Spider;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.security.SecureRandom;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.zip.GZIPInputStream;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * 片帝（dongpian）TVBox csp spider
 * <p>
 * 协议要点：
 * 1. 签名 = HMAC-SHA256(SECRET, METHOD + "\n" + path + "\n" + ts + "\n" + nonce)
 * 2. 请求头 7 个：x-ai-movie-{build-version,protocol-version,client-version,client-name,timestamp,nonce,signature}
 * 3. 搜索参数是 q
 * 4. 详情只返回线路列表（懒解析），点播时才 POST /v1/playback/resolve-line
 * 5. playback_source_id 每集不同，必须按 label 匹配
 */
public class PianDi extends Spider {

    private static final String SECRET = "8b9a908a05eac640e1ee06f52acaa741bfe4ba9e004eeffdbeb635e532e06666";
    private static final String BUILD_VER =
            "dongpiandi-v2026.12.06.3-visible-detail-recommendations-edcf4015d26b-web";
    private static final String PROTO_VER = "2026-07-05.library-v2.playback-v1";
    private static final String CLIENT_VER = "1.0.0";
    private static final String CLIENT_NAME = "movie-search-frontend";

    private static final String UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
                    + "(KHTML, like Gecko) Chrome/158.0.0.0 Safari/537.36";
    private static final String PLAY_UA =
            "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 "
                    + "(KHTML, like Gecko) Chrome/116.0 Mobile Safari/537.36";

    private String host = "https://dongpian1.com";
    private String account = "";
    private String password = "";
    private String sessionCookie = "";
    private boolean loggedIn = false;

    private final HashMap<String, String[]> cache = new HashMap<>();

    private static final String[] CATS = {
            "hot|热门推荐", "updates|最近更新", "series|电视剧", "movie|电影",
            "anime|动漫", "variety|综艺", "short_drama|短剧"
    };

    @Override
    public void init(Context context, String extend) {
        try {
            if (extend != null && extend.trim().startsWith("{")) {
                JSONObject e = new JSONObject(extend);
                JSONArray site = e.optJSONArray("site");
                if (site != null && site.length() > 0) {
                    host = trimSlash(site.optString(0, host));
                }
                String h = e.optString("host", "");
                if (!h.isEmpty()) host = trimSlash(h);
                account = e.optString("account", account);
                password = e.optString("password", password);
                String ck = e.optString("cookie", "");
                if (!ck.isEmpty()) {
                    sessionCookie = ck;
                    loggedIn = true;
                }
            }
        } catch (Throwable ignored) {
        }
        login();
    }

    @Override
    public void init(Context context) {
        init(context, "");
    }

    @Override
    public String getName() {
        return "片帝";
    }

    // ========================= 对外方法 =========================

    @Override
    public String homeContent(boolean filter) {
        try {
            JSONObject root = new JSONObject();
            JSONArray classes = new JSONArray();
            for (String c : CATS) {
                String[] p = c.split("\\|");
                JSONObject o = new JSONObject();
                o.put("type_id", p[0]);
                o.put("type_name", p[1]);
                classes.put(o);
            }
            root.put("class", classes);
            JSONArray list = fetchCards("/v1/feed/home?scope=public&mode=preview&sections=3&cards=10");
            root.put("list", list);
            return root.toString();
        } catch (Throwable e) {
            return err();
        }
    }

    @Override
    public String homeVideoContent() {
        try {
            JSONObject root = new JSONObject();
            root.put("list", fetchCards("/v1/feed/home?scope=public&mode=preview&sections=3&cards=10"));
            return root.toString();
        } catch (Throwable e) {
            return err();
        }
    }

    @Override
    public String categoryContent(String tid, String pg, boolean filter, HashMap<String, String> extend) {
        try {
            int page = 1;
            try {
                page = Integer.parseInt(pg);
            } catch (Throwable ignored) {
            }
            String path;
            if ("hot".equals(tid)) {
                path = "/v1/feed/home?scope=public&mode=preview&sections=3&cards=10";
            } else if ("updates".equals(tid)) {
                path = "/v1/browse/catalog?sort=updated_desc&limit=24&offset=0";
            } else {
                path = "/v1/browse/catalog?kind=" + pct(tid) + "&sort=heat_desc&limit=24&offset="
                        + ((page - 1) * 24);
            }
            JSONArray list = fetchCards(path);
            JSONObject root = new JSONObject();
            root.put("page", page);
            root.put("pagecount", 999);
            root.put("limit", 24);
            root.put("total", list.length());
            root.put("list", list);
            return root.toString();
        } catch (Throwable e) {
            return err();
        }
    }

    @Override
    public String searchContent(String key, boolean quick) {
        return searchContent(key, quick, "1");
    }

    @Override
    public String searchContent(String key, boolean quick, String pg) {
        try {
            int page = 1;
            try {
                page = Integer.parseInt(pg);
            } catch (Throwable ignored) {
            }
            String path = "/v1/browse/catalog?q=" + pct(key) + "&limit=24&offset=" + ((page - 1) * 24);
            JSONArray list = fetchCards(path);
            JSONObject root = new JSONObject();
            root.put("list", list);
            return root.toString();
        } catch (Throwable e) {
            return err();
        }
    }

    @Override
    public String detailContent(List<String> ids) {
        try {
            String vid = ids.get(0).trim();
            String[] ck = cache.get("cat:" + vid);
            String body;
            if (ck != null && fresh(ck)) {
                body = ck[0];
            } else {
                body = get("/v1/catalog/" + pct(vid));
                if (body == null) return err();
                cache.put("cat:" + vid, new String[]{body, now()});
            }
            JSONObject d = new JSONObject(body);
            String title = d.optString("title", "");
            JSONArray eps = d.optJSONArray("episodes");
            if (eps == null || eps.length() == 0) return err();

            // 第一集拿线路列表（只拿列表，不解析每集地址）
            String ep0Token = eps.optJSONObject(0).optString("token", "");
            String pb = get("/v1/playback/resolve/" + pct(ep0Token));
            if (pb == null) return err();
            JSONArray lineOptions = new JSONObject(pb).optJSONArray("line_options");
            if (lineOptions == null) return err();

            ArrayList<JSONObject> lines = new ArrayList<>();
            for (int i = 0; i < lineOptions.length(); i++) {
                JSONObject x = lineOptions.optJSONObject(i);
                if (x == null) continue;
                String label = x.optString("label", x.optString("provider_name", ""));
                String kind = x.optString("url_kind", "");
                String u = x.optString("url", "");
                boolean official = label.contains("官方") || label.contains("专享")
                        || label.contains("4K") || label.contains("4k")
                        || "resolve_ticket".equals(kind);
                if (official && u.length() > 0) lines.add(x);
            }
            Collections.sort(lines, new Comparator<JSONObject>() {
                @Override
                public int compare(JSONObject a, JSONObject b) {
                    return prio(b) - prio(a);
                }
            });
            if (lines.isEmpty()) return err();

            StringBuilder froms = new StringBuilder();
            StringBuilder urls = new StringBuilder();
            for (int i = 0; i < lines.size(); i++) {
                JSONObject x = lines.get(i);
                String label = x.optString("label", x.optString("provider_name", "线路" + i));
                String srcId = x.optString("playback_source_id", x.optString("id", ""));
                String kind = x.optString("url_kind", "");
                String u = x.optString("url", "");

                if (i > 0) {
                    froms.append("$$$");
                    urls.append("$$$");
                }
                froms.append(label);

                StringBuilder epsB = new StringBuilder();
                for (int k = 0; k < eps.length() && k < 60; k++) {
                    JSONObject ep = eps.optJSONObject(k);
                    if (ep == null) continue;
                    int num = ep.optInt("number", k + 1);
                    String playId;
                    if (!"resolve_ticket".equals(kind) && u.startsWith("http")) {
                        playId = u;  // 直链
                    } else {
                        // 懒解析标记：vid|srcId|label|num
                        playId = vid + "|" + srcId + "|" + label + "|" + num;
                    }
                    if (k > 0) epsB.append("#");
                    epsB.append("第").append(num).append("集$").append(playId);
                }
                urls.append(epsB);
            }

            JSONObject v = new JSONObject();
            v.put("vod_id", vid);
            v.put("vod_name", title);
            v.put("vod_pic", d.optString("poster_url", ""));
            v.put("vod_remarks", d.optString("episode_progress_text", ""));
            v.put("vod_year", d.optString("year", ""));
            v.put("vod_content", cut(d.optString("description", ""), 400));
            v.put("vod_play_from", froms.toString());
            v.put("vod_play_url", urls.toString());

            JSONArray list = new JSONArray();
            list.put(v);
            JSONObject root = new JSONObject();
            root.put("list", list);
            return root.toString();
        } catch (Throwable e) {
            return err();
        }
    }

    @Override
    public String playerContent(String flag, String id, List<String> vipFlags) {
        try {
            if (id == null) return play(1, "", "id 为空");
            String t = id.trim();
            if (t.startsWith("http")) return play(0, t, null);
            String[] p = t.split("\\|");
            if (p.length < 4) return play(1, "", "id 格式错误");
            String vid = p[0];
            String srcId = p[1];
            String label = p[2];
            int num = 1;
            try {
                num = Integer.parseInt(p[3]);
            } catch (Throwable ignored) {
            }

            // 1) 拿详情找该集 token
            String catBody = get("/v1/catalog/" + pct(vid));
            if (catBody == null) return play(1, "", "详情失败");
            JSONArray eps = new JSONObject(catBody).optJSONArray("episodes");
            if (eps == null) return play(1, "", "无剧集");
            String epToken = "";
            for (int i = 0; i < eps.length(); i++) {
                JSONObject ep = eps.optJSONObject(i);
                if (ep != null && ep.optInt("number", -1) == num) {
                    epToken = ep.optString("token", "");
                    break;
                }
            }
            if (epToken.isEmpty()) return play(1, "", "找不到第" + num + "集");

            // 2) 该集线路列表（每集 ticket 不同）
            String pbBody = get("/v1/playback/resolve/" + pct(epToken));
            if (pbBody == null) return play(1, "", "线路加载失败");
            JSONArray lo = new JSONObject(pbBody).optJSONArray("line_options");
            if (lo == null) return play(1, "", "无线路列表");

            JSONObject line = null;
            // 先按 playback_source_id
            for (int i = 0; i < lo.length(); i++) {
                JSONObject x = lo.optJSONObject(i);
                if (x == null) continue;
                String sid = x.optString("playback_source_id", x.optString("id", ""));
                if (!sid.isEmpty() && sid.equals(srcId)) {
                    line = x;
                    break;
                }
            }
            // 再按 label
            if (line == null) {
                for (int i = 0; i < lo.length(); i++) {
                    JSONObject x = lo.optJSONObject(i);
                    if (x == null) continue;
                    String lb = x.optString("label", x.optString("provider_name", ""));
                    if (lb.equals(label)) {
                        line = x;
                        break;
                    }
                }
            }
            if (line == null) return play(1, "", "线路不存在");

            String u = line.optString("url", "");
            String kind = line.optString("url_kind", "");
            if (!"resolve_ticket".equals(kind) && !u.startsWith("resolve://")) {
                if (u.startsWith("http")) return play(0, u, null);
                return play(1, "", "线路类型不支持");
            }

            // 3) 换票
            String ticket = u.replace("resolve://", "");
            JSONObject body = new JSONObject();
            body.put("ticket", ticket);
            String rb = post("/v1/playback/resolve-line?view=compact", body.toString());
            if (rb == null) return play(1, "", "换票失败");
            JSONObject line2 = new JSONObject(rb).optJSONObject("line");
            String real = line2 == null ? "" : line2.optString("url", "");
            if (real.isEmpty()) return play(1, "", "「" + label + "」解析失败");
            return play(0, real, null);
        } catch (Throwable e) {
            return play(1, "", "播放异常");
        }
    }

    @Override
    public boolean isVideoFormat(String url) {
        return url != null && (url.contains(".m3u8") || url.contains(".mp4"));
    }

    @Override
    public boolean manualVideoCheck() {
        return false;
    }

    // ========================= 内部实现 =========================

    private static int prio(JSONObject o) {
        String lb = o.optString("label", o.optString("provider_name", ""));
        int p = 0;
        if (lb.contains("4K") || lb.contains("4k")) p += 100;
        if (lb.contains("专享")) p += 60;
        if (lb.contains("官方")) p += 40;
        if (lb.contains("海外")) p += 10;
        String kind = o.optString("url_kind", "");
        if ("m3u8".equals(kind)) p += 5;
        return p;
    }

    private JSONArray fetchCards(String path) {
        JSONArray out = new JSONArray();
        try {
            String body = get(path);
            if (body == null) return out;
            JSONObject j = new JSONObject(body);
            JSONArray cards = j.optJSONArray("cards");
            if (cards == null) {
                JSONArray secs = j.optJSONArray("sections");
                if (secs != null) {
                    for (int i = 0; i < secs.length(); i++) {
                        JSONObject s = secs.optJSONObject(i);
                        if (s == null) continue;
                        JSONArray cs = s.optJSONArray("cards");
                        if (cs == null) continue;
                        for (int k = 0; k < cs.length(); k++) {
                            JSONObject v = card(cs.optJSONObject(k));
                            if (v != null) out.put(v);
                        }
                    }
                }
                return out;
            }
            for (int i = 0; i < cards.length(); i++) {
                JSONObject v = card(cards.optJSONObject(i));
                if (v != null) out.put(v);
            }
        } catch (Throwable ignored) {
        }
        return out;
    }

    private JSONObject card(JSONObject c) {
        if (c == null) return null;
        try {
            String vid = c.optString("selected_variant_id", "");
            if (vid.isEmpty()) vid = c.optString("variant_id", "");
            if (vid.isEmpty()) vid = c.optString("id", "");
            String title = c.optString("title", c.optString("normalized_title", ""));
            if (vid.isEmpty() || title.isEmpty()) return null;
            JSONObject v = new JSONObject();
            v.put("vod_id", vid);
            v.put("vod_name", title);
            v.put("vod_pic", c.optString("poster_url", ""));
            v.put("vod_remarks", c.optString("remarks",
                    c.optString("episode_progress_text", "")));
            v.put("vod_year", c.optString("year", ""));
            return v;
        } catch (Throwable e) {
            return null;
        }
    }

    private void login() {
        if (loggedIn) return;
        if (account.isEmpty() || password.isEmpty()) return;
        try {
            JSONObject b = new JSONObject();
            b.put("account", account);
            b.put("password", password);
            String r = post("/v1/users/password/login", b.toString());
            if (r != null) {
                loggedIn = true;
            }
        } catch (Throwable ignored) {
        }
    }

    private String get(String path) {
        return http("GET", path, null, 3);
    }

    private String post(String path, String body) {
        return http("POST", path, body, 3);
    }

    private String http(String method, String path, String body, int retry) {
        for (int att = 0; att < retry; att++) {
            HttpURLConnection conn = null;
            try {
                String ts = String.valueOf(System.currentTimeMillis());
                String nonce = randomHex(16);
                String msg = method.toUpperCase() + "\n" + path + "\n" + ts + "\n" + nonce;
                String sig = hmacHex(msg);

                URL u = new URL(host + path);
                conn = (HttpURLConnection) u.openConnection();
                conn.setRequestMethod(method);
                conn.setConnectTimeout(15000);
                conn.setReadTimeout(35000);
                conn.setInstanceFollowRedirects(true);
                conn.setRequestProperty("User-Agent", UA);
                conn.setRequestProperty("Accept", "application/json, text/plain, */*");
                conn.setRequestProperty("Accept-Encoding", "gzip");
                conn.setRequestProperty("Referer", host + "/player/");
                conn.setRequestProperty("Origin", host);
                conn.setRequestProperty("x-ai-movie-build-version", BUILD_VER);
                conn.setRequestProperty("x-ai-movie-protocol-version", PROTO_VER);
                conn.setRequestProperty("x-ai-movie-client-version", CLIENT_VER);
                conn.setRequestProperty("x-ai-movie-client-name", CLIENT_NAME);
                conn.setRequestProperty("x-ai-movie-timestamp", ts);
                conn.setRequestProperty("x-ai-movie-nonce", nonce);
                conn.setRequestProperty("x-ai-movie-signature", sig);
                if (!sessionCookie.isEmpty()) {
                    conn.setRequestProperty("Cookie", sessionCookie);
                }
                if (body != null) {
                    conn.setDoOutput(true);
                    conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                    OutputStream os = conn.getOutputStream();
                    os.write(body.getBytes("UTF-8"));
                    os.flush();
                    os.close();
                }
                int code = conn.getResponseCode();
                InputStream is = (code >= 200 && code < 300)
                        ? conn.getInputStream() : conn.getErrorStream();
                if (is == null) return null;
                String enc = conn.getContentEncoding();
                if (enc != null && enc.toLowerCase().contains("gzip")) {
                    is = new GZIPInputStream(is);
                }
                String txt = readAll(is);
                is.close();
                // 收集 cookie
                String sc = conn.getHeaderField("Set-Cookie");
                if (sc != null && !sc.isEmpty()) {
                    StringBuilder sb = new StringBuilder();
                    for (String part : sc.split(",")) {
                        String kv = part.split(";")[0].trim();
                        if (kv.contains("=")) {
                            if (sb.length() > 0) sb.append("; ");
                            sb.append(kv);
                        }
                    }
                    if (sb.length() > 0) sessionCookie = sb.toString();
                }
                if (code >= 200 && code < 300 && txt != null && txt.length() > 1) {
                    return txt;
                }
                if (code == 429 || code >= 500) {
                    Thread.sleep(800L * (att + 1));
                    continue;
                }
                return null;
            } catch (Throwable e) {
                try {
                    Thread.sleep(1000L * (att + 1));
                } catch (Throwable ignored) {
                }
            } finally {
                if (conn != null) conn.disconnect();
            }
        }
        return null;
    }

    private static String readAll(InputStream is) throws Exception {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = is.read(buf)) > 0) {
            bos.write(buf, 0, n);
            if (bos.size() > 16 * 1024 * 1024) break;
        }
        return new String(bos.toByteArray(), "UTF-8");
    }

    private static String hmacHex(String msg) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(SECRET.getBytes("UTF-8"), "HmacSHA256"));
        byte[] r = mac.doFinal(msg.getBytes("UTF-8"));
        StringBuilder sb = new StringBuilder(r.length * 2);
        for (byte b : r) {
            sb.append(String.format(Locale.US, "%02x", b & 0xFF));
        }
        return sb.toString();
    }

    private static String randomHex(int n) {
        byte[] b = new byte[n];
        new SecureRandom().nextBytes(b);
        StringBuilder sb = new StringBuilder(n * 2);
        for (byte x : b) {
            sb.append(String.format(Locale.US, "%02x", x & 0xFF));
        }
        return sb.toString();
    }

    private static String pct(String s) {
        if (s == null) return "";
        try {
            return URLEncoder.encode(s, "UTF-8").replace("+", "%20");
        } catch (Throwable e) {
            return s;
        }
    }

    private static String trimSlash(String s) {
        if (s == null) return "";
        String t = s.trim();
        while (t.endsWith("/")) t = t.substring(0, t.length() - 1);
        return t;
    }

    private static String cut(String s, int n) {
        if (s == null) return "";
        return s.length() <= n ? s : s.substring(0, n);
    }

    private static String now() {
        return new SimpleDateFormat("yyyyMMddHHmmss", Locale.US).format(new Date());
    }

    private static boolean fresh(String[] ck) {
        // 缓存 10 分钟
        try {
            long t = Long.parseLong(ck[1]);
            long nowT = Long.parseLong(now());
            return (nowT - t) < 1000L;  // yyyyMMddHHmmss 差值近似
        } catch (Throwable e) {
            return false;
        }
    }

    private static String play(int parse, String url, String msg) {
        JSONObject o = new JSONObject();
        try {
            o.put("parse", parse);
            if (msg != null && !msg.isEmpty()) {
                o.put("url", "");
                o.put("msg", msg);
            } else {
                o.put("url", url);
                JSONObject h = new JSONObject();
                h.put("User-Agent", PLAY_UA);
                h.put("Referer", "https://dongpian1.com/");
                o.put("header", h);
            }
        } catch (Throwable ignored) {
        }
        return o.toString();
    }

    private static String err() {
        JSONObject o = new JSONObject();
        try {
            o.put("list", new JSONArray());
        } catch (Throwable ignored) {
        }
        return o.toString();
    }
}
