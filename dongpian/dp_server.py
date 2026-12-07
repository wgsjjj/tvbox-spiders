# -*- coding: utf-8 -*-
"""
懂片帝 TVBox type:1 采集器（只出官方线路）
签名算法已逆向并实测：HMAC-SHA256(secret, "{METHOD}\n{path}\n{ts}\n{nonce}")
"""
import gzip as gz
import hashlib
import hmac
import http.cookiejar
import json
import os
import re
import secrets
import sys
import threading
import time
import urllib.error
import urllib.parse
import urllib.request
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

SECRET = "8b9a908a05eac640e1ee06f52acaa741bfe4ba9e004eeffdbeb635e532e06666"
BASE = "https://dongpian2.com"
UA = ("Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
      "(KHTML, like Gecko) Chrome/158.0.0.0 Safari/537.36")
FIXED = {
    "x-ai-movie-build-version": "dongpiandi-v2026.12.06.3-visible-detail-recommendations-edcf4015d26b-web",
    "x-ai-movie-protocol-version": "2026-07-05.library-v2.playback-v1",
    "x-ai-movie-client-version": "1.0.0",
    "x-ai-movie-client-name": "movie-search-frontend",
}
ACCOUNT = os.environ.get("DP_ACCOUNT", "wgsjjj")
PASSWORD = os.environ.get("DP_PASSWORD", "a12345678")
PORT = int(sys.argv[1]) if len(sys.argv) > 1 else 18899

CACHE = {}
CACHE_TTL = 1800
_LOCK = threading.Lock()
_SESSION = {"opener": None, "ready": False, "ing": False}

OFFICIAL_KEYS = ("官方", "专享")


def _mk_opener():
    cj = http.cookiejar.CookieJar()
    return urllib.request.build_opener(urllib.request.HTTPCookieProcessor(cj))


def api(path, method="GET", body=None, timeout=40):
    with _LOCK:
        op = _SESSION["opener"]
    if op is None:
        op = _mk_opener()
        _SESSION["opener"] = op
    ts = str(int(time.time() * 1000))
    nonce = secrets.token_hex(16)
    msg = "%s\n%s\n%s\n%s" % (method.upper(), path, ts, nonce)
    sig = hmac.new(SECRET.encode(), msg.encode(), hashlib.sha256).hexdigest()
    h = {"User-Agent": UA, "Accept": "application/json, text/plain, */*",
         "Accept-Encoding": "gzip", "Referer": BASE + "/player/", "Origin": BASE,
         "x-ai-movie-timestamp": ts, "x-ai-movie-nonce": nonce,
         "x-ai-movie-signature": sig}
    h.update(FIXED)
    data = None
    if body is not None:
        data = json.dumps(body).encode()
        h["Content-Type"] = "application/json"
    rq = urllib.request.Request(BASE + path, data=data, headers=h, method=method)
    last = (None, b"")
    for attempt in range(3):
        try:
            with op.open(rq, timeout=timeout) as r:
                raw = r.read()
                code = r.status
            last = (code, raw)
            if code in (200, 201):
                break
            if code in (429, 500, 502, 503, 504):
                time.sleep(0.8 * (attempt + 1))
                continue
            break
        except urllib.error.HTTPError as e:
            body = e.read() if e.fp else b""
            last = (e.code, body)
            if e.code in (429, 500, 502, 503, 504):
                time.sleep(0.8 * (attempt + 1))
                continue
            break
        except Exception:
            last = (None, b"")
            time.sleep(1.2 * (attempt + 1))
    code, raw = last
    if code is None or not isinstance(raw, bytes):
        return None, b""
    if raw[:2] == b"\x1f\x8b":
        try:
            raw = gz.decompress(raw)
        except Exception:
            pass
    return code, raw


def login():
    with _LOCK:
        if _SESSION["ing"]:
            return
        _SESSION["ing"] = True
    try:
        c, raw = api("/v1/users/password/login", "POST",
                     {"account": ACCOUNT, "password": PASSWORD})
        if c in (200, 201):
            _SESSION["ready"] = True
            print("[LOGIN] ok  %d 字节" % len(raw))
        else:
            print("[LOGIN] failed HTTP %s %s" % (c, raw[:120]))
    finally:
        with _LOCK:
            _SESSION["ing"] = False


def ensure_login():
    if not _SESSION["ready"]:
        login()


def cache_get(k):
    with _LOCK:
        v = CACHE.get(k)
    if not v:
        return None
    ts, data = v
    if time.time() - ts > CACHE_TTL:
        return None
    return data


def cache_set(k, v):
    with _LOCK:
        CACHE[k] = (time.time(), v)
        if len(CACHE) > 600:
            for kk in sorted(CACHE, key=lambda x: CACHE[x][0])[:150]:
                CACHE.pop(kk, None)


# ---------- 频道 ----------
CHANNELS = [
    ("series", "电视剧"), ("movie", "电影"), ("anime", "动漫"),
    ("variety", "综艺"), ("short_drama", "短剧"),
]


def catalog_list():
    """分类列表"""
    arr = [{"type_id": "hot", "type_name": "热门推荐"},
           {"type_id": "updates", "type_name": "最近更新"}]
    for k, name in CHANNELS:
        arr.append({"type_id": k, "type_name": name})
    return {"class": arr}


def _cards_to_vods(cards):
    out = []
    for c in cards or []:
        if not isinstance(c, dict):
            continue
        vid = c.get("variant_id") or c.get("id") or ""
        title = c.get("title") or c.get("normalized_title") or ""
        if not vid or not title:
            continue
        out.append({
            "vod_id": vid,
            "vod_name": title,
            "vod_pic": c.get("poster_url") or c.get("cover_url") or "",
            "vod_remarks": c.get("remarks") or c.get("episode_progress_text") or "",
            "vod_year": str(c.get("year") or ""),
        })
    return out


def category_content(tid, page):
    key = "cat:%s:%s" % (tid, page)
    hit = cache_get(key)
    if hit:
        return hit
    ensure_login()
    vods = []
    if tid == "hot":
        code, raw = api("/v1/feed/home")
        if code == 200:
            j = json.loads(raw.decode("utf-8"))
            for sec in (j.get("sections") or []):
                vods.extend(_cards_to_vods(sec.get("cards")))
    elif tid == "updates":
        code, raw = api("/v1/browse/catalog?sort=updated_desc&limit=30&offset=0")
        if code == 200:
            j = json.loads(raw.decode("utf-8"))
            vods.extend(_cards_to_vods(j.get("cards")))
    else:
        off = (page - 1) * 24
        q = "/v1/browse/catalog?kind=%s&sort=heat_desc&limit=24&offset=%d" % (tid, off)
        code, raw = api(q)
        if code == 200:
            j = json.loads(raw.decode("utf-8"))
            vods.extend(_cards_to_vods(j.get("cards")))
    # 去重
    seen = set()
    uniq = []
    for v in vods:
        if v["vod_id"] in seen:
            continue
        seen.add(v["vod_id"])
        uniq.append(v)
    res = {"page": page, "pagecount": 999, "limit": 24, "total": len(uniq), "list": uniq}
    if uniq:
        cache_set(key, res)
    return res


def category_detail(ids):
    """详情：只输出官方线路"""
    vid = ids.split(",")[0].strip()
    key = "det:" + vid
    hit = cache_get(key)
    if hit:
        return hit
    ensure_login()
    code, raw = api("/v1/catalog/" + urllib.parse.quote(vid, safe=""))
    if code != 200:
        return {"list": []}
    d = json.loads(raw.decode("utf-8"))
    title = d.get("title") or d.get("normalized_title") or ""
    eps = d.get("episodes") or []
    if not eps:
        return {"list": []}

    # 用第一集拿线路
    ep0 = eps[0]
    eptok = ep0.get("token") or ""
    c2, r2 = api("/v1/playback/episodes/" + urllib.parse.quote(eptok, safe=""))
    lines = []
    if c2 == 200:
        p = json.loads(r2.decode("utf-8"))
        for x in (p.get("line_options") or []):
            lbl = x.get("label") or x.get("provider_name") or ""
            if not any(k in lbl for k in OFFICIAL_KEYS):
                continue
            lines.append(x)

    # ★ 懒解析：只返回线路列表，地址在 /play 时按需解析（秒加载）
    SELF = "http://%s:%d" % (os.environ.get("DP_PUBLIC_HOST", "192.168.100.222"), PORT)
    froms, urls = [], []
    for li, ln in enumerate(lines):
        lbl = ln.get("label") or ln.get("provider_name") or "官方%d" % li
        src_id = ln.get("playback_source_id") or ln.get("id") or ""
        if not src_id:
            continue
        u = ln.get("url") or ""
        # 直链 m3u8 直接用
        if u.startswith("http") and ".m3u8" in u:
            eps_urls = []
            for ep in eps[:60]:
                num = ep.get("number") or 0
                eps_urls.append("第%d集$%s" % (num, u))
            froms.append(lbl)
            urls.append("#".join(eps_urls))
            continue
        # resolve:// 懒解析
        eps_urls = []
        for ep in eps[:60]:
            num = ep.get("number") or 0
            pu = "%s/play?vid=%s&src=%s&lbl=%s&n=%d" % (
                SELF, urllib.parse.quote(vid, safe=""),
                urllib.parse.quote(src_id, safe=""),
                urllib.parse.quote(lbl, safe=""), num)
            eps_urls.append("第%d集$%s" % (num, pu))
        froms.append(lbl)
        urls.append("#".join(eps_urls))

    if not froms:
        return {"list": []}
    v = {
        "vod_id": vid,
        "vod_name": title,
        "vod_pic": "",
        "vod_remarks": d.get("episode_progress_text") or "",
        "vod_year": str(d.get("year") or ""),
        "vod_content": (d.get("description") or "")[:400],
        "vod_play_from": "$$$".join(froms),
        "vod_play_url": "$$$".join(urls),
    }
    res = {"list": [v]}
    cache_set(key, res)
    return res



def resolve_play(vid, src_id, number, label=""):
    """按需解析某一集的真实播放地址"""
    ensure_login()
    c, raw = api("/v1/catalog/" + urllib.parse.quote(vid, safe=""))
    if c != 200:
        return ""
    try:
        d = json.loads(raw.decode("utf-8"))
    except Exception:
        return ""
    eps = d.get("episodes") or []
    eptok = ""
    for ep in eps:
        if (ep.get("number") or 0) == number:
            eptok = ep.get("token") or ""
            break
    if not eptok:
        return ""
    # 拿线路列表
    c2, r2 = api("/v1/playback/resolve/" + urllib.parse.quote(eptok, safe=""))
    if c2 != 200:
        c2, r2 = api("/v1/playback/episodes/" + urllib.parse.quote(eptok, safe=""))
    if c2 != 200:
        return ""
    try:
        p = json.loads(r2.decode("utf-8"))
    except Exception:
        return ""
    lines = p.get("line_options") or []
    line = None
    # 先按 playback_source_id 匹配
    for x in lines:
        sid = x.get("playback_source_id") or x.get("id") or ""
        if sid and sid == src_id:
            line = x
            break
    # 再按 label 匹配
    if line is None and label:
        for x in lines:
            lb = x.get("label") or x.get("provider_name") or ""
            if lb == label:
                line = x
                break
    # 最后按 provider_id 匹配（src_id 常是 playback:yj:xxx，用序号兜底）
    if line is None and src_id.startswith("playback:yj:"):
        for x in lines:
            if (x.get("label") or "").find("官方") >= 0:
                line = x
                break
    if line is None:
        return ""
    u = line.get("url") or ""
    kind = line.get("url_kind") or ""
    if kind != "resolve_ticket" and not u.startswith("resolve://"):
        return u if u.startswith("http") else ""
    ticket = u.replace("resolve://", "")
    c3, r3 = api("/v1/playback/resolve-line?view=compact", "POST", {"ticket": ticket})
    if c3 not in (200, 201):
        return ""
    try:
        j3 = json.loads(r3.decode("utf-8"))
        return ((j3.get("line") or {}).get("url") or "")
    except Exception:
        return ""


def do_search(wd, page=1):
    key = "s:%s:%s" % (wd, page)
    hit = cache_get(key)
    if hit:
        return hit
    ensure_login()
    vods = []
    q2 = "/v1/browse/catalog?q=%s&limit=24&offset=%d" % (
        urllib.parse.quote(wd, safe=""), (page - 1) * 24)
    code, raw = api(q2)
    if code == 200:
        try:
            j = json.loads(raw.decode("utf-8"))
            vods = _cards_to_vods(j.get("cards"))
        except Exception:
            pass
    res = {"page": page, "pagecount": 1, "limit": 24, "total": len(vods), "list": vods}
    if vods:
        cache_set(key, res)
    return res


class H(BaseHTTPRequestHandler):
    def log_message(self, *a):
        pass

    def _send(self, obj):
        b = json.dumps(obj, ensure_ascii=False).encode("utf-8")
        self.send_response(200)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(b)))
        self.end_headers()
        self.wfile.write(b)

    def do_GET(self):
        try:
            u = urllib.parse.urlparse(self.path)
            p = u.path
            q = urllib.parse.parse_qs(u.query)
            if p.endswith("/api.php/provide/vod/") or p.endswith("/api.php/provide/vod"):
                ac = (q.get("ac") or [""])[0]
                wd0 = (q.get("wd") or [""])[0]
                # ★ 搜索优先（?wd=xxx 的 ac 是空）
                if wd0:
                    pg = int((q.get("pg") or ["1"])[0])
                    self._send(do_search(wd0, pg))
                    return
                if ac == "list" or ac == "":
                    self._send(catalog_list())
                    return
                if ac == "videolist":
                    t = (q.get("t") or [""])[0]
                    pg = int((q.get("pg") or ["1"])[0])
                    self._send(category_content(t, pg))
                    return
                if ac == "detail":
                    ids = (q.get("ids") or [""])[0]
                    self._send({"list": []} if not ids else category_detail(ids))
                    return
                wd = (q.get("wd") or [""])[0]
                if wd:
                    pg = int((q.get("pg") or ["1"])[0])
                    self._send(do_search(wd, pg))
                    return
                self._send({"list": []})
                return
            if p == "/play":
                vid = (q.get("vid") or [""])[0]
                src = (q.get("src") or [""])[0]
                n = int((q.get("n") or ["1"])[0])
                lbl = (q.get("lbl") or [""])[0]
                real = resolve_play(vid, src, n, lbl)
                if real:
                    self.send_response(302)
                    self.send_header("Location", real)
                    self.send_header("Content-Length", "0")
                    self.end_headers()
                else:
                    self._send({"error": "解析失败"})
                return
            if p == "/debug/cache":
                with _LOCK:
                    n = len(CACHE)
                self._send({"count": n, "ttl": CACHE_TTL,
                            "login": _SESSION["ready"]})
                return
            self._send({"error": "not found"})
        except Exception as e:
            try:
                self._send({"list": [], "error": str(e)[:120]})
            except Exception:
                pass


def main():
    print("[BOOT] 懂片帝采集器  port=%d  账号=%s" % (PORT, ACCOUNT))
    threading.Thread(target=login, daemon=True).start()
    srv = ThreadingHTTPServer(("0.0.0.0", PORT), H)
    print("[BOOT] 监听 http://0.0.0.0:%d/api.php/provide/vod/" % PORT)
    srv.serve_forever()


if __name__ == "__main__":
    main()
