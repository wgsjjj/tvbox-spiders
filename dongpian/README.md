# 懂片帝 TVBox 接口

> HMAC-SHA256 签名逆向 + 懒解析（详情秒出，点播时按需解析）

## 实测数据（2026-12-07）

| 项目 | 结果 |
|---|---|
| 分类 | 7 个（热门/最近更新/电视剧/电影/动漫/综艺/短剧） |
| 列表 | 1.07s  24 条 |
| 搜索 | 2.12s  12 条（搜「多喜」） |
| 详情 | 1.0s   26 集全出  9 条官方线 |
| 播放解析 | 0.7–5.2s  实测 8/9 条能播 |

## 签名算法

```
signature = HMAC-SHA256(SECRET, "{METHOD}\n{pathname+search}\n{timestamp}\n{nonce}")
SECRET    = 8b9a908a05eac640e1ee06f52acaa741bfe4ba9e004eeffdbeb635e532e06666
nonce     = 16 随机字节 → 32 hex 小写
```

**注意：签名串用**换行**分隔，不是空格。** 这是最容易算错的地方。

## 请求头

```
x-ai-movie-build-version    dongpiandi-v2026.12.06.3-visible-detail-recommendations-edcf4015d26b-web
x-ai-movie-protocol-version 2026-07-05.library-v2.playback-v1
x-ai-movie-client-version   1.0.0
x-ai-movie-client-name      movie-search-frontend
x-ai-movie-timestamp        <ms>
x-ai-movie-nonce            <32hex>
x-ai-movie-signature        <hmac>
```

## 接口

```
POST /v1/users/password/login                     {account,password} → 201
GET  /v1/browse/catalog?q={kw}&limit=24&offset=0  搜索（参数是 q 不是 keyword）
GET  /v1/browse/catalog?kind=series&sort=heat_desc&limit=24&offset=0
GET  /v1/feed/home                                热门
GET  /v1/catalog/{variantId}                      详情 + episodes（每集带 token）
GET  /v1/playback/resolve/{episode_token}         该集 34 条线路
POST /v1/playback/resolve-line?view=compact       {ticket} → 真实播放地址
```

## 关键坑

1. **签名串是换行分隔**：`METHOD\npath\nts\nnonce`
2. **搜索参数是 `q`**，不是 `keyword` / `search` / `query`（这些会被忽略返回默认列表）
3. **`playback_source_id` 每集都不同**（如第1集 `playback:yj:02e1aca7...`、第2集 `playback:yj:cba416a6...`）
   → 必须按 `label` 匹配，不能按 ID
4. **详情不能解析所有集**：9 线 × 26 集 = 234 请求会超时
   → 详情只返回线路列表，点播时 `/play` 按需解析
5. **服务器限流**：连续快速请求会 60s 超时，需要重试退避
6. **`高清-官方B`** 指向 365yg.com，实测 403（需 ixigua Referer）

## 官方线路（宝珠实测 9 条，8 条能播）

| 线路 | 类型 | CDN | 状态 |
|---|---|---|---|
| 1080P-官方R | m3u8 | sign.site.zshtys888.com | ✅ 208ms |
| 1080P-官方V | mp4 | p3-volc-community-sign.byteimg.com | ✅ 134ms |
| 高清-官方B | — | v9-default.365yg.com | ❌ 403 |
| 1080P-官方Z | mp4 | p3-heycan-sign.byteimg.com | ✅ 231ms |
| 1080P-官方S | mp4 | lf26-csp-sign.bytetos.com | ✅ 140ms |
| 专享4K-Y | m3u8 | 110.42.52.12 | ✅ 337ms |
| 1080P-专享U | m3u8 | 110.42.52.12 | ✅ 233ms |
| 海外-官方C | m3u8 | lf1.wikjdd.cn | ✅ 446ms |
| 4K海外-官方C | m3u8 | lf1.wikjdd.cn | ✅ 646ms |

## 用法

```bash
# 改这两个环境变量（默认已写死）
export DP_ACCOUNT=你的账号
export DP_PASSWORD=你的密码

python3 dp_server.py 18900
```

TVBox 订阅填：

```
http://你的IP:18900/api.php/provide/vod/
```

或用 `dp.json`。

## 依赖

仅 Python 3 标准库，无第三方包。
