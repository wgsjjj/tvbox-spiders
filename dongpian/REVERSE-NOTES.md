# 片帝（dongpian）逆向完整笔记

> 对象：`dongpian1.com` / `dongpian2.com`（同一套后端，同一个密钥）
> 完成时间：2026-12-07
> 成果：`pian4k.jar`（type:3 csp spider `csp_PianDi`），已实测详情 1s 出 9 条官方线、8 条能播

---

## 一、结论速览

| 项目 | 值 |
|---|---|
| 站点 | `https://dongpian1.com`（备 `dongpian2.com`） |
| 后端 API | `/v1/*` REST + JSON，全部需要**请求签名** |
| 签名算法 | `HMAC-SHA256(SECRET, "{METHOD}\n{path}\n{ts}\n{nonce}")` |
| SECRET | `8b9a908a05eac640e1ee06f52acaa741bfe4ba9e004eeffdbeb635e532e06666` |
| 登录 | `POST /v1/users/password/login` `{account, password}` → 201 |
| 前端 | Vue3 + Vite SPA（`/assets/main-*.js`） |
| 特有设计 | **详情懒解析**（详情只返回线路名，点播时才换票拿地址） |

**签名串用「换行」分隔，不是空格 —— 这是整件事最容易错的地方。**

---

## 二、签名算法（核心）

### 2.1 算法公式

```python
ts    = str(int(time.time() * 1000))          # 毫秒时间戳
nonce = secrets.token_hex(16)                 # 16 随机字节 → 32 位小写 hex
msg   = f"{METHOD}\n{pathname+search}\n{ts}\n{nonce}"
sig   = hmac.new(SECRET.encode(), msg.encode(), hashlib.sha256).hexdigest()
```

**注意三点：**
1. `METHOD` 必须**大写**
2. `path` 是 **pathname + search**（含 query，如 `/v1/browse/catalog?q=宝珠&limit=24`）
3. 分隔符是 **`\n`**，不是空格、不是 `|`、不是 `:`

### 2.2 必需请求头（7 个）

```
x-ai-movie-build-version     dongpiandi-v2026.12.06.3-visible-detail-recommendations-edcf4015d26b-web
x-ai-movie-protocol-version  2026-07-05.library-v2.playback-v1
x-ai-movie-client-version    1.0.0
x-ai-movie-client-name       movie-search-frontend
x-ai-movie-timestamp         <毫秒>
x-ai-movie-nonce             <32hex>
x-ai-movie-signature         <hmac hex>
```

**另加常规头：**
```
User-Agent: Mozilla/5.0 (...) Chrome/158.0.0.0 Safari/537.36
Accept: application/json, text/plain, */*
Referer: https://dongpian1.com/player/
Origin: https://dongpian1.com
```

### 2.3 缺签名的表现

```json
HTTP 401
{"error":{"message":"Missing request signature.","type":"invalid_request_error",
 "code":"invalid_request_signature"}}
```

**注意：`/v1/runtime/bootstrap` 是唯一不需要签名的接口（我一开始就是靠它破了局）。**

### 2.4 签名验证方法（必做）

**拿页面的真实请求反推验证，4 条全部匹配才算对：**

| METHOD | path | ts | nonce | 签名 |
|---|---|---|---|---|
| GET | /v1/users/me | 1796630784768 | f6d3b75cff02bee70d2321880736e762 | 4586461e98f46b730cdb88381f9cf8b20879a57c375292002a4d9990424db46f |
| GET | /v1/runtime/bootstrap | 1796630784829 | 7549af8ac68e01c52267df335ee171b2 | 1d1653549c5802a117f6921b7b880e78afda4a2b43ade8cce8d659c0cebb0fe5 |
| GET | /v1/users/me/quota?view=summary | 1796630784988 | a773679074359b3612323d88ea366c13 | b8964f4b05bde2aa09effb76ba8bc6146ba94e7f8f14189999721bc015a953be |
| POST | /v1/sites/traffic/visits | 1796630785017 | 460a272b26fa909cfc3d043067ce8b5d | f67680060217759b720520c0fc3d0095dc2295b1d756c5a9fdec8286e08ecb72 |

**验证代码：**
```python
def sign(msg):
    return hmac.new(SECRET.encode(), msg.encode(), hashlib.sha256).hexdigest()

msg = f"{method}\n{pathname}{search}\n{ts}\n{nonce}"
assert sign(msg) == expected_sig
```

### 2.5 签名代码在哪找到的

```javascript
// assets/movie-card-runtime-*.js
const Zl = "x-ai-movie-timestamp";
const Ul = "x-ai-movie-nonce";
const Ml = "x-ai-movie-signature";
const Vo = "8b9a908a05eac640e1ee06f52acaa741bfe4ba9e004eeffdbeb635e532e06666".trim();

async function Ll(e, t) {
    const n = String(Date.now());
    const a = Vl();                              // nonce
    const r = Jo(e);                             // URL
    const i = ql(e, t);                          // method 大写
    const l = await Jl(Vo, `${i}
${r.pathname}${r.search}
${n}
${a}`);                                          // ★ 模板字符串里有换行！
    d.set(Zl, n); d.set(Ul, a); d.set(Ml, l);
}

// Jl = 标准 HMAC-SHA256
async function Jl(e, t) {
    const a = await crypto.subtle.importKey("raw", n.encode(e),
        {name:"HMAC", hash:"SHA-256"}, false, ["sign"]);
    const r = await crypto.subtle.sign("HMAC", a, n.encode(t));
    return Array.from(new Uint8Array(r), i => i.toString(16).padStart(2,"0")).join("");
}
```

**关键：`cloudflare` 保护下浏览器会被识别（4xx），但 Python + 正确头能 200。**

---

## 三、接口清单

### 3.1 用户

```
POST /v1/users/password/login              {account, password}         → 201
POST /v1/users/password/register           {account, password}         → 201
POST /v1/users/anonymous                   {}                          → 201（匿名会话）
POST /v1/users/logout                      {}                          → 200
GET  /v1/users/me                                                      → 200（13KB）
GET  /v1/users/me/quota?view=summary                                   → 200
PUT  /v1/users/me/preferences              {adult_confirmed:true}      → 200
```

**登录返回 `Set-Cookie: ai_movie_session=ums2_...`（JWT 风格）和 `ai_movie_browser=brw_...`。后续请求带上 Cookie 即为登录态。**

```json
{
  "object": "user.session",
  "user": {
    "object": "site.user",
    "id": "user_c7b51926-fc2b-41f8-aabe-e3efdf9b92a2",
    "display_name": "白露蒲公英5258",
    "status": "active",
    "onboarding_status": "pending"
  },
  "expires_at": "...",
  "identity": "..."
}
```

### 3.2 内容

```
GET /v1/runtime/bootstrap                                             → 200（42KB，唯一免签名）
GET /v1/feed/home?scope=public&mode=preview&sections=3&cards=10        → 200（201KB）
GET /v1/browse/catalog?kind=series&sort=heat_desc&limit=24&offset=0    → 200（28KB）
GET /v1/browse/catalog?q={关键词}&limit=24&offset=0                     → 200（搜索）
GET /v1/browse/catalog?sort=updated_desc&limit=24&offset=0             → 200（最近更新）
GET /v1/catalog/{variantId}                                          → 200（19KB，详情）
GET /v1/suggest?keyword={词}                                          → 200（15KB，联想）
POST /v1/threads                          {title, metadata:{...}}      → 201（AI 搜索会话）
```

### 3.3 播放

```
GET  /v1/playback/resolve/{episode_token}                            → 200（22KB，34 条线路）
POST /v1/playback/resolve-line?view=compact    {ticket}              → 201（1.5KB，真实地址）
GET  /v1/playback/episodes/{episode_token}                           → 200（等价，稍慢）
POST /v1/playback/skip-settings/report                               → 200
```

**`{episode_token}` 是 `episodes[].token`，不是 `episodes[].id`！** 用错会得：
```json
{"statusCode":400,"code":"invalid_public_playback_id","message":"播放标识已失效，请重新打开播放页"}
```

### 3.4 弹幕

```
GET /v1/danmuku/episodes/{episode_id}/source
POST /api/danmu/client-upload
```

### 3.5 片单 / 收藏

```
GET  /v1/playlists/explore
GET  /v1/users/me/playlists
GET  /v1/users/me/favorites
GET  /v1/midnight-theater/access
POST /v1/midnight-theater/playlists
```

### 3.6 电视投屏

```
GET  /v1/tv-cast/devices?limit=20
POST /v1/tv-cast/pairings/confirm
GET  /v1/tv-cast/ws
```

---

## 四、数据结构

### 4.1 详情（`/v1/catalog/{vid}`）

```json
{
  "id": "av_2UEwqroV0T1...",
  "title": "多喜一家人",
  "content_kind": "series",
  "year": 2026,
  "episode_count": 28,
  "episode_progress_text": "更新至28集 / 共40集",
  "episodes": [
    {
      "id": "av_3g7HTFkcHewYbqTKz0RgS3ixn9xAzxpa...",   ← 别用这个
      "token": "av_8zpvYnp2_x5cGQUOJScSN7NgaPQ5...",   ← 用这个
      "number": 1,
      "key": "e-0001",
      "title": "第1集",
      "episode_track": "main"
    }
  ],
  "variants": [{"id": "...", "work_id": "aw_...", "selected": true}],
  "playback_groups": [],
  "availability": {"state": "playable", "playable": true}
}
```

### 4.2 线路（`/v1/playback/resolve/{episode_token}`）

```json
{
  "object": "playback.line.resolve",
  "line_options": [
    {
      "id": "playback:yj:02e1aca7e7438913c784",
      "playback_source_id": "playback:yj:02e1aca7e7438913c784",
      "provider_id": "bytevod-lv3",
      "provider_name": "1080P-官方S",
      "play_from": "lv3",
      "source_vod_id": "source:bytevod-lv3:50281",
      "label": "1080P-官方S",
      "display_label": "1080P-官方S",
      "url": "resolve://av_fKax90KzxVNBo3b4hZKDn4jk7aui4rg5...",
      "url_kind": "resolve_ticket",
      "resolved": false,
      "resolve_mode": "parse",
      "resolve_required": true,
      "token_scenario": "series_intro_zero",
      "minimum_user_level": 0
    },
    {
      "id": "playback:yj:71a239586338e37c7d8f",
      "provider_id": "xinlang",
      "provider_name": "新浪资源",
      "label": "新浪资源",
      "url": "https://play.xluuss.com/play/bo2AOzja/index.m3u8",
      "url_kind": "m3u8",
      "resolved": true,
      "resolve_mode": "direct"
    }
  ]
}
```

**两种类型：**
- **`url_kind = "m3u8"` / `resolve_mode = "direct"`** → URL 直接能播
- **`url_kind = "resolve_ticket"` / `url.startsWith("resolve://")`** → 需要**换票**

### 4.3 换票（`POST /v1/playback/resolve-line?view=compact`）

**请求：**
```json
{"ticket": "av_fKax90KzxVNBo3b4hZKDn4jk7aui4rg5rwmd-..."}
```

**响应：**
```json
{
  "object": "playback.line.resolve",
  "token": "av_8zpvYnp2...",
  "content_kind": "series",
  "episode_count": 28,
  "current_episode": {...},
  "line": {
    "url": "https://lf26-csp-sign.bytetos.com/tos-cn-v-5f73e7/ocdp3HfED...?x-expires=1796638064&x-signature=vSYV4L5IlWEsE4mNx067Qe1FGJw%3D",
    "url_kind": "mp4",
    "expires_at": 1796638064
  }
}
```

**`ticket` 是**一次性**的，且**每集独立** —— 第1集的 ticket 换不到第2集的地址。**

---

## 五、懒解析设计（性能关键）

### 5.1 错误做法（我一开始的做法）

```
详情时：9 条官方线 × 28 集 = 252 次 resolve-line 请求
耗时：300s+ 直接超时
```

**TVBox 的 detail 有超时，252 个串行请求必然挂。**

### 5.2 正确做法

```
detailContent：
  1. GET /v1/catalog/{vid}                      → episodes（每集 token）
  2. GET /v1/playback/resolve/{episodes[0].token} → 线路列表（只拿标签，不解析）
  3. vod_play_url 里每集标记成：vid|playback_source_id|label|number
  返回耗时：1.0s

playerContent（用户点某集时才跑）：
  1. GET /v1/catalog/{vid}                       → 找该集 token
  2. GET /v1/playback/resolve/{该集token}         → 该集线路（每集 ticket 不同）
  3. 按 playback_source_id 匹配（失败按 label 匹配）
  4. POST /v1/playback/resolve-line?view=compact {ticket}  → 真实地址
  返回耗时：0.7–5.2s
```

**这就是「秒加载全部线路」的实现方式。**

---

## 六、官方线路清单（实测）

| 线路 | provider_id | 类型 | CDN | 状态 |
|---|---|---|---|---|
| 1080P-官方R | official-r | m3u8 | sign.site.zshtys888.com | ✅ 208ms |
| 1080P-官方V | official-v | mp4 | p3-volc-community-sign.byteimg.com | ✅ 134ms |
| 1080P-官方Z | bytevod-lv2 | mp4 | p3-heycan-sign.byteimg.com | ✅ 231ms |
| 1080P-官方S | bytevod-lv3 | mp4 | lf26-csp-sign.bytetos.com | ✅ 140ms |
| 专享4K-Y | bytevod-lv5 | m3u8 | 110.42.52.12/doapi/m3u8/ | ✅ 337ms |
| 1080P-专享U | bytevod-yun-1080 | m3u8 | 110.42.52.12/doapi/m3u8/ | ✅ 233ms |
| 海外-官方C | bytevod-cloudflare | m3u8 | lf1.wikjdd.cn | ✅ 446ms |
| 4K海外-官方C | bytevod-cloudflare-4k | m3u8 | lf1.wikjdd.cn | ✅ 646ms |
| **高清-官方B** | **bytedance** | — | **v9-default.365yg.com** | **❌ 403** |
| 腾讯视频 | official-hot-playback | 外链 | v.qq.com | ❌ 是网页 |

**第三方线路还有 24 条**（新浪/MG/红牛/西瓜/无水印/魔都/1080zyk/索尼/极速/暴风/豪华/iqiyi/ikun/无尽/U酷/金鹰/猫眼/速播/茅台/最大/电影天堂/非凡/360/牛牛），实测 6/8 能播。

**`高清-官方B` 403 原因：`365yg.com`（西瓜视频 CDN）要 `Referer: https://www.ixigua.com/`。当前传的是 `dongpian1.com`。**

---

## 七、踩坑清单（8 个）

### 坑 1：签名串是换行分隔，不是空格

```python
# ❌ 错
msg = f"{method} {path} {ts} {nonce}"
# ✅ 对
msg = f"{method}\n{path}\n{ts}\n{nonce}"
```

**我最初用空格，4 条真实数据全部不匹配，以为算法是自定义的，绕了很久。看到 JS 里的模板字符串是**多行**才发现。**

### 坑 2：搜索参数是 `q`

```
/v1/browse/catalog?q=多喜      → 12 条 ✅   request.label = "「多喜」结果"
/v1/browse/catalog?keyword=多喜 → 20 条 ❌   request.label = "最新结果"（参数被忽略）
/v1/browse/catalog?search=多喜  → 同上（忽略）
/v1/browse/catalog?query=多喜   → 同上（忽略）
```

**判断参数是否生效：看响应里的 `request.label` 和 `request.params`。** 被忽略时 `params` 里不会出现你传的键。

**同理 `q=` 也会返回默认列表。但我实测 `q` 是生效的，`keyword/search/query` 全被忽略（可能后端只认 `q`）。**

### 坑 3：`playback_source_id` 每集都会变

```
第1集 官方S: playback:yj:02e1aca7e7438913c784
第2集 官方S: playback:yj:cba416a6d0e6c0ea766e   ← 完全不同！
第3集 官方S: playback:yj:4979af2b8cfc015bb090
```

**所以不能拿 detail 时的 `srcId` 去点播第2集 —— 必须按 `label` 匹配，或者重新拉该集的 line_options。**

### 坑 4：详情不能解析所有集

**9 线 × 28 集 = 252 请求 → 300s+ 超时。必须懒解析（见第五节）。**

### 坑 5：`episodes[].id` 不能用来请求 playback

```
GET /v1/playback/episodes/av_3g7HTFkcHewY...  → 400 invalid_public_playback_id
GET /v1/playback/episodes/av_8zpvYnp2_x5c...  → 200 ✅  （这是 token 字段）
```

**必须用 `episodes[].token`，不是 `episodes[].id`。**

### 坑 6：服务器限流很凶

**连续快速请求会 60s 超时。需要重试 + 退避（`0.8s × 尝试次数`）。**

**我实测第 5 集超时、等 3s 重试就通了。**

### 坑 7：浏览器会被识别

**用 Playwright/Edge 打开页面，document 请求直接 4xx。用 Python + 完整头能 200。**

**所以别用浏览器自动化去调接口，用 HTTP 客户端。**

### 坑 8：一次成功登录长什么样

```http
POST /v1/users/password/login HTTP/1.1
Content-Type: application/json

{"account":"wgsjjj","password":"a12345678"}

← HTTP/1.1 201 Created
Set-Cookie: ai_movie_browser=brw_qqhNE5Q7z7TIjl0XZeD9; ...
Set-Cookie: ai_movie_session=ums2_2026-08.eyJ2IjoxLC...; ...

{"object":"user.session","user":{"id":"user_c7b51926-...","display_name":"白露蒲公英5258"},...}
```

**注意是 **201** 不是 200。** 判断成功要看 `Set-Cookie` 里的 `ai_movie_session`。

---

## 八、jar 编译与合并（完整工程手册）

> 这一章是纯工程内容：怎么写 csp spider、怎么编译成 dex、怎么合并进现有 jar、怎么验证。
> 从零到 `pian4k.jar`（358 KB）全过程可复制。

### 8.1 先搞清楚 csp spider 是什么

**TVBox 的 `type:3` 站点本质是「一个继承 `com.github.catvod.crawler.Spider` 的 Java 类，编译成 dex 打在 jar 里」。**

**宿主（TVBox / WBOX）会：**
1. 从 `spider` 字段下载 jar
2. 把 `classes.dex` / `classes2.dex` / ... 全部加载进 ClassLoader
3. **宿主自己已经提供了 `com.github.catvod.crawler.Spider` 这个基类**
4. 按 `api` 字段（如 `csp_PianDi`）反射找类：`com.github.catvod.spider.<api去掉csp_前缀>` 或按 jar 内 Manifest
5. 调 `init(context, ext)` → 之后调 `homeContent` / `categoryContent` / `detailContent` / `playerContent` 等

**最关键的一条：`Spider` 基类**不能**打包进你的 jar，否则和宿主的同名类冲突（`NoClassDefFoundError` 或 `ClassCastException`）。**

### 8.2 Spider 基类的完整方法签名

**不同 TVBox 分支略有差异，但主流 FongMi/WBOX 内核是这套：**

```java
package com.github.catvod.crawler;

import android.content.Context;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public abstract class Spider {
    public void init(Context context) {}
    public void init(Context context, String extend) {}

    public String homeContent(boolean filter) { return ""; }        // 首页分类+推荐
    public String homeVideoContent() { return ""; }                 // 首页视频（可空）
    public String categoryContent(String tid, String pg, boolean filter,
                                  HashMap<String, String> extend) { return ""; }
    public String detailContent(List<String> ids) { return ""; }
    public String searchContent(String key, boolean quick) { return ""; }
    public String searchContent(String key, boolean quick, String pg) { return ""; }
    public String playerContent(String flag, String id, List<String> vipFlags) { return ""; }

    public boolean isVideoFormat(String url) { return false; }
    public boolean manualVideoCheck() { return false; }
    public String getName() { return ""; }

    public Object[] proxyLocal(Map<String, String> params) { return null; }
    public Object[] proxy(Map<String, String> params) { return null; }
}
```

**你只要 override 需要的那几个（至少 `init` + `homeContent` + `categoryContent` + `detailContent` + `searchContent` + `playerContent`）。**

**每个方法返回的都是 `String`（JSON 字符串），格式见下：**

```jsonc
// homeContent
{"class": [{"type_id":"1","type_name":"电影"}], "list": [{"vod_id":"","vod_name":"","vod_pic":"","vod_remarks":""}], "filters": {}}

// categoryContent
{"page": 1, "pagecount": 999, "limit": 24, "total": 24, "list": [...]}

// searchContent
{"list": [...]}

// detailContent
{"list": [{
  "vod_id":"", "vod_name":"", "vod_pic":"", "vod_year":"", "vod_remarks":"",
  "vod_content":"", 
  "vod_play_from":"线路A$$$线路B",           // 用 $$$ 分隔线路
  "vod_play_url":"第1集$url1#第2集$url2$$$第1集$url3#第2集$url4"  // $$$ 分线路，# 分集，$ 分集名和地址
}]}

// playerContent
{"parse": 0, "url": "https://...m3u8", "header": {"User-Agent":"...","Referer":"..."}}
// 或 {"parse": 1, "url": "", "msg": "错误原因"}
```

### 8.3 项目目录结构

```
pd_src/
└── com/
    └── github/
        └── catvod/
            ├── crawler/
            │   └── Spider.java          ← stub，只用来编译，不打包
            └── spider/
                └── PianDi.java          ← 你的实现
```

**`Spider.java` stub 就是 8.2 那段，方法体全空。它的作用只是让 `PianDi extends Spider` 能编译通过。**

### 8.4 工具链（三个东西）

| 工具 | 用途 | 我的版本 | 大小 |
|---|---|---|---|
| `javac` | Java → .class | JDK 1.8 语法目标 | - |
| `android-all-13.jar` | 提供 `android.content.Context` / `org.json.*` / `HttpURLConnection` 等 | Robolectric 13 | 170 MB |
| `r8.jar` | .class → .dex（D8 dexer） | 9.6.0-alpha17 | 20 MB |

**`android-all-13.jar` 从 Robolectric 拿：**
```
https://repo1.maven.org/maven2/org/robolectric/android-all/13-robolectric-9030017/android-all-13-robolectric-9030017.jar
```

**`r8.jar` 从 Google Maven 拿：**
```
https://maven.google.com/com/android/tools/r8/9.6.0-alpha17/r8-9.6.0-alpha17.jar
```

### 8.5 第一步：javac 编译

```bash
javac -nowarn -encoding UTF-8 -source 8 -target 8 \
      -cp android-all-13.jar \
      -d out \
      pd_src/com/github/catvod/crawler/Spider.java \
      pd_src/com/github/catvod/spider/PianDi.java
```

**参数逐个说：**

| 参数 | 为什么必须 |
|---|---|
| `-encoding UTF-8` | 源码里有中文（线路名、错误消息），不加会乱码 |
| `-source 8 -target 8` | Android 的 dex 不支持 Java 9+ 的新特性（模块系统等）；用 8 最保险 |
| `-cp android-all-13.jar` | 不加会报 `package android.content does not exist` |
| `-nowarn` | 屏蔽 deprecation 警告（`HttpURLConnection` 在 Android 里被标记 deprecated 但完全可用） |

**编译产物：**
```
out/com/github/catvod/crawler/Spider.class       1,847 字节
out/com/github/catvod/spider/PianDi.class       17,905 字节
out/com/github/catvod/spider/PianDi$1.class        919 字节   ← 匿名内部类（Comparator）
```

### 8.6 第二步：D8 编译成 dex

**⚠️ 关键：只传 `PianDi` 的 class，**绝对不要传 `Spider.class`**。**

```bash
# 把所有要打包的 class 路径写进文件（避免命令行过长）
ls out/com/github/catvod/spider/*.class > classes.txt

java -cp r8.jar com.android.tools.r8.D8 \
     --min-api 21 \
     --lib android-all-13.jar \
     --output dexout \
     @classes.txt
```

**参数解释：**

| 参数 | 说明 |
|---|---|
| `--min-api 21` | Android 5.0 最低版本。TVBox 盒子基本都是 5.0+ |
| `--lib android-all-13.jar` | 告诉 D8 「这些类由运行时提供，不要打包也不要报错」 |
| `--output dexout` | 输出目录，里面会生成 `classes.dex` |
| `@classes.txt` | 从文件读 class 列表（Windows 命令行有长度限制） |

**产物：`dexout/classes.dex` 17,104 字节**

**你会看到两个 Warning，**都是正常的**：**
```
Warning in ...PianDi$1.class:
  Type `java.util.Comparator` was not found, it is required for default or static interface methods desugaring
Warning in ...PianDi.class:
  Type `com.github.catvod.crawler.Spider` was not found, it is required for default or static interface methods desugaring
```

**意思是「这两个类我没找到，如果它们有 default 方法我可能 desugar 不对」。**
**但 `Comparator` 是 Android 运行时自带的，`Spider` 是宿主提供的 —— 都是 `--lib` 的本意。不影响运行。**

### 8.7 第三步：合并成 multidex jar

**你面临的典型情况：现有的 `ours13.jar` 里已经有 9 个 spider（622 KB 的 `classes.dex`），你要加第 10 个。**

**方案 A（推荐）：multidex 双 dex**

```
pian4k.jar
├── classes.dex       622,116 字节   ← 原 ours13 的，一个字节不改
└── classes2.dex       17,104 字节   ← 你新编译的
```

**Python 打包脚本：**

```python
import zipfile, io, os, hashlib

# 原有 jar 的 classes.dex
ours = zipfile.ZipFile('ours13.jar').read('classes.dex')
# 你新编译的
mine = io.open('dexout/classes.dex', 'rb').read()

OUT = 'pian4k.jar'
with zipfile.ZipFile(OUT, 'w', zipfile.ZIP_DEFLATED) as z:
    for name, data in (('classes.dex', ours), ('classes2.dex', mine)):
        info = zipfile.ZipInfo(name)
        info.compress_type = zipfile.ZIP_DEFLATED
        z.writestr(info, data)

data = io.open(OUT, 'rb').read()
print('大小 %d 字节  md5=%s' % (len(data), hashlib.md5(data).hexdigest()))
```

**方案 B：D8 直接合并（如果你有全部源码）**

```bash
# 把所有 spider 的 class 一起传给 D8，它会自动分 dex
java -cp r8.jar com.android.tools.r8.D8 \
     --min-api 21 --lib android-all-13.jar \
     --output out_dex \
     @all_classes.txt
```

**但如果你只有别人编译好的 jar 没有源码，用方案 A。**

**方案 C：dexmerge（dexlib2）**

```python
# 需要 dexlib2 库
from org.jf.dexlib2.writer.pool import DexPool
# ... 代码略，方案 A 更简单
```

### 8.8 第四步：验证（必做，不做会踩坑）

**验证 1：`class_defs` 里不能有 `Spider`**

**dex 头偏移：**
```
0x38 string_ids_size   0x3C string_ids_off
0x40 type_ids_size     0x44 type_ids_off
0x60 class_defs_size   0x64 class_defs_off
```

**验证脚本：**

```python
import struct, io

d = io.open('dexout/classes.dex', 'rb').read()
cds = struct.unpack_from('<I', d, 0x60)[0]   # class_defs_size
cdo = struct.unpack_from('<I', d, 0x64)[0]   # class_defs_off
tids_off = struct.unpack_from('<I', d, 0x44)[0]
sids_off = struct.unpack_from('<I', d, 0x3C)[0]

def get_string(i):
    off = struct.unpack_from('<I', d, sids_off + i*4)[0]
    p = off
    while d[p] & 0x80: p += 1        # 跳过 uleb128 长度
    p += 1
    end = d.find(b'\x00', p)
    return d[p:end].decode('utf-8', 'replace')

def type_string(ti):
    si = struct.unpack_from('<I', d, tids_off + ti*4)[0]
    return get_string(si)

print('class_defs_size =', cds)
for i in range(cds):
    o = cdo + i*32
    cls_idx = struct.unpack_from('<I', d, o)[0]
    print('  [%d] %s' % (i, type_string(cls_idx)))
```

**期望输出：**
```
class_defs_size = 2
  [0] Lcom/github/catvod/spider/PianDi$1;
  [1] Lcom/github/catvod/spider/PianDi;
```

**如果看到 `Lcom/github/catvod/crawler/Spider;` → **编译错了**，重新检查 javac 有没有把 `Spider.class` 传给 D8。**

**验证 2：类型引用里有 Spider 是**正常**的**

```python
print(b'Lcom/github/catvod/crawler/Spider;' in d)   # True 是正常的
```

**区别：**
- **`class_defs` 里的 = 定义**（会冲突，要避免）
- **`type_ids` 里的 = 引用**（`PianDi extends Spider` 必然产生引用，正常）

**验证 3：jar 能正常解压、两个 dex 都在**

```python
z = zipfile.ZipFile('pian4k.jar')
for n in z.namelist():
    print('%-16s %8d 字节' % (n, z.getinfo(n).file_size))
# classes.dex       622116 字节
# classes2.dex       17104 字节
```

**验证 4：md5 要写进 `spider` 字段**

```python
import hashlib, io
print(hashlib.md5(io.open('pian4k.jar','rb').read()).hexdigest())
# 939c442dec84ff43dc76a712523c0ba3
```

**TVBox 会校验 md5，错了会拒绝加载。**

### 8.9 第五步：写进 TVBox 订阅

```json
{
  "spider": "https://你的域名/pian4k.jar;md5;939c442dec84ff43dc76a712523c0ba3;https://你的域名/yingtan_1205.jar;md5;e027af46fa34dda9660f47a213e03fd7",
  "sites": [
    {
      "key": "piandi4k",
      "name": "🎥WBOX片帝 4K🎥",
      "type": 3,
      "api": "csp_PianDi",
      "searchable": 1,
      "quickSearch": 1,
      "filterable": 1,
      "timeout": 90,
      "ext": {
        "site": ["https://dongpian1.com"],
        "account": "wgsjjj",
        "password": "a12345678"
      }
    }
  ]
}
```

**`api` 字段和类名的对应关系：**

| `api` 值 | 宿主找的类 |
|---|---|
| `csp_PianDi` | `com.github.catvod.spider.PianDi` |
| `csp_Juzi` | `com.github.catvod.spider.Juzi` |
| `csp_HeTun` | `com.github.catvod.spider.HeTun` |

**即：去掉 `csp_` 前缀，在前加 `com.github.catvod.spider.`。**

**也有分支支持 jar 内 `META-INF/services/...` 或 Manifest 声明，但主流是这套命名约定。**

`ext` 字段会被序列化成 JSON 字符串传给 `init(Context, String extend)` —— 所以 `init` 里要自己 `new JSONObject(extend)` 解析。

### 8.10 踩坑（jar 专属）

#### 坑 A：`spider` 字段最多 2 个 jar

```jsonc
// ✅ 2 个正常
"spider": "a.jar;md5;xxx;b.jar;md5;yyy"

// ❌ 3 个 → 所有站全挂（实测，不是部分挂，是全部）
"spider": "a.jar;md5;xxx;b.jar;md5;yyy;c.jar;md5;zzz"
```

**所以加新 spider 必须**合并进现有 jar**，不能追加第三个。**

**我踩过：一开始直接在 spider 末尾加了 `666.jar`，结果 9 个原有站点全部加载失败。**

#### 坑 B：`Spider` 打包进 dex → 冲突

**症状：** 站点能出现在列表里，但点进去空白 / `NoClassDefFoundError` / `ClassCastException`。

**原因：** 宿主的 ClassLoader 先加载了自己那份 `Spider`，你的那份被忽略或触发校验失败。

**修法：** javac 时可以带 `Spider.java`，但 D8 的输入列表里**只能有 `spider/*.class`**。

#### 坑 C：`-source/-target` 不设 8 → 编译失败

```
error: module system is not supported in -source 8 (use -source 9 or higher)
```

**Android 的 dx/d8 不支持 Java 9+ 的 module-info 等特性。**

#### 坑 D：忘了 `--lib android-all-13.jar`

```
Error: java.lang.Object is defined multiple times
Error: android.content.Context is missing
```

**`--lib` 的意思是「运行时提供」，和 `-cp`（编译时提供）不是一回事。**

#### 坑 E：md5 写错 / 不更新

**症状：TVBox 提示「spider 加载失败」或直接跳过该源。**

**每次重新打包都必须重算 md5 并写进 `spider`。**

#### 坑 F：jar 里放了多余的资源文件

**只要 `classes*.dex`。** 把 `src/`、`.class`、`.txt` 一起打进去不会报错，但会让 md5 变化且增大体积，还可能被某些内核的完整性校验拒绝。

#### 坑 G：类名写错

**`api: "csp_PianDi"` 但类名是 `PianDi4K` → 宿主找不到类，站点空白。**

**一定要对齐：`api` 去掉 `csp_` = 类名（区分大小写）。**

### 8.11 一键脚本（可复制直接用）

**`build_spider.sh`（Linux/macOS，Windows 用 Git Bash）：**

```bash
#!/usr/bin/env bash
set -e

ANDROID_JAR="android-all-13.jar"
R8_JAR="r8.jar"
SRC="pd_src"
OUT="build/out"
DEX="build/dex"
JAR="build/pian4k.jar"
BASE_JAR="ours13.jar"          # 要合并的现有 jar（没有就设成空）

rm -rf build && mkdir -p "$OUT" "$DEX"

echo "[1/5] javac"
javac -nowarn -encoding UTF-8 -source 8 -target 8 -cp "$ANDROID_JAR" -d "$OUT" \
    "$SRC/com/github/catvod/crawler/Spider.java" \
    "$SRC/com/github/catvod/spider/PianDi.java"

echo "[2/5] D8"
# 只传 spider 下的 class
find "$OUT/com/github/catvod/spider" -name '*.class' > build/classes.txt
java -cp "$R8_JAR" com.android.tools.r8.D8 \
     --min-api 21 --lib "$ANDROID_JAR" \
     --output "$DEX" @build/classes.txt

echo "[3/5] 打包 jar"
python3 - "$BASE_JAR" "$DEX/classes.dex" "$JAR" <<'PY'
import sys, zipfile, io, hashlib
base, mine_path, out = sys.argv[1], sys.argv[2], sys.argv[3]
mine = io.open(mine_path,'rb').read()
with zipfile.ZipFile(out,'w',zipfile.ZIP_DEFLATED) as z:
    if base:
        try:
            b = zipfile.ZipFile(base).read('classes.dex')
            z.writestr(zipfile.ZipInfo('classes.dex'), b)
            print('  classes.dex  <- %s (%d 字节)' % (base, len(b)))
        except Exception as e:
            print('  跳过 base jar: %s' % e)
    z.writestr(zipfile.ZipInfo('classes2.dex'), mine)
    print('  classes2.dex <- 新编译 (%d 字节)' % len(mine))
d = io.open(out,'rb').read()
print('[4/5] 大小 %d 字节' % len(d))
print('[5/5] md5 = %s' % hashlib.md5(d).hexdigest())
PY

echo "完成: $JAR"
```

**Windows PowerShell 版核心三行：**

```powershell
javac -nowarn -encoding UTF-8 -source 8 -target 8 -cp android-all-13.jar -d build\out `
  pd_src\com\github\catvod\crawler\Spider.java pd_src\com\github\catvod\spider\PianDi.java

$classes = Get-ChildItem build\out\com\github\catvod\spider -Filter *.class | % { $_.FullName }
java -cp r8.jar com.android.tools.r8.D8 --min-api 21 --lib android-all-13.jar --output build\dex @classes

# 打包（用 python3 上面那段）
python build\pack.py ours13.jar build\dex\classes.dex build\pian4k.jar
```

---

## 九、Type1 JSON 版（备选方案）

**如果不想用 jar，也可以用 Python 起 type:1 采集器（`dp_server.py`），同样逻辑，但**播放地址必须在详情时就解析好****（type:1 没有 `playerContent`）。

**折中方案：详情返回 `/play?vid=xxx&src=yyy&lbl=zzz&n=1` 形式的本地代理 URL，`/play` 端点 302 到真实地址。这样也能懒解析。**

**实测：**
```
详情 4.3s（9 条线 × 28 集标记，不解析）
/play 第1集 3.6s → 302 到 bytetos.com
```

---

## 十、实测数据汇总

### 详情（宝珠 `av_HkPjnxWOG3qSGnInUyaSl7ueaN_...`）

```
catalog HTTP 200  966ms   17,827 字节   26 集   全26集
resolve HTTP 200  1054ms  21,946 字节   总 34 条线路，官方/专享 9 条
```

### 逐条官方线实测

```
[0] 1080P-官方R     ✅ 解析 2157ms  实测 200 m3u8  208ms  sign.site.zshtys888.com
[1] 1080P-官方V     ✅ 解析 5225ms  实测 200 mp4   134ms  p3-volc-community-sign.byteimg.com
[2] 高清-官方B      ❌ 解析  658ms  实测 403       212ms  v9-default.365yg.com
[3] 1080P-官方Z     ✅ 解析 3679ms  实测 200 mp4   231ms  p3-heycan-sign.byteimg.com
[4] 1080P-官方S     ✅ 解析  818ms  实测 200 mp4   140ms  lf26-csp-sign.bytetos.com
[5] 专享4K-Y        ✅ 解析  794ms  实测 200 m3u8  337ms  110.42.52.12
[6] 1080P-专享U     ✅ 解析 2449ms  实测 200 m3u8  233ms  110.42.52.12
[7] 海外-官方C      ✅ 解析 3416ms  实测 200 m3u8  446ms  lf1.wikjdd.cn
[8] 4K海外-官方C    ✅ 解析  702ms  实测 200 m3u8  646ms  lf1.wikjdd.cn

结论：9 条官方线，8 条能播
```

### 其它接口

```
分类      7 个（热门/最近更新/电视剧/电影/动漫/综艺/短剧）
列表      1.07s   24 条
搜索「多喜」 2.12s   12 条   首个「多喜一家人」
搜索「宝珠」 3.51s   14 条   2 个「宝珠」+ 李宝珠/错赏鱼目误宝珠/皇城有宝珠
```

---

## 十一、文件索引

| 文件 | 说明 |
|---|---|
| `dongpian/PianDi.java` | type:3 spider 源码（本仓库） |
| `pian4k.jar` | 编译产物（classes.dex + classes2.dex） |
| `dongpian/dp_server.py` | type:1 采集器（备选） |
| `dongpian/dp.json` | type:1 TVBox 订阅 |

---

## 十二、复用价值

**这套方法论可以套到同类 SPA 站点：**

1. **`/v1/runtime/bootstrap` 或类似「启动配置」接口往往**免签名** —— 先从这里破局**
2. **签名代码在 `assets/movie-card-runtime-*.js` 这类 chunk 里，关键词是 `x-ai-movie-signature` / `hmacHex` / `crypto.subtle`**
3. **签名串格式看模板字符串的**换行**，别看压缩后的单行显示**
4. **参数名要看响应里的 `request.params` 回显，不要猜**
5. **懒解析是所有「线路多 + 集数多」站点的通用解法**
6. **`playback_source_id` 这类 ID 可能在每集都变，稳定的是 `label`**
