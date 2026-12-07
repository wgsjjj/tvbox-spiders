# tvbox-spiders

TVBox csp spider jars + 订阅配置（纯静态文件，无构建）

## 订阅

| 用途 | 链接 |
|---|---|
| WBOX 全量订阅 | `https://ghfast.top/https://raw.githubusercontent.com/wgsjjj/tvbox-spiders/main/WBOX.json` |
| 88看球 + 嗨球 + 咖啡直播 | `k88-1.json` |
| 片帝（含 jar） | `WBOX.json` 里第 1 项 `piandi4k` |

## Cloudflare Workers 部署

本仓库是**纯静态资源**，无需构建。

### 配置（已在仓库内）

- `wrangler.jsonc` — `assets.directory: "./"`，直接部署根目录所有文件
- `.assetsignore` — 排除 `.git` / `*.py` / 日志
- `package.json` — 锁定 `wrangler@^4.171.1`，避免每次临时下载最新版

### Dashboard 构建设置

| 项 | 值 |
|---|---|
| **构建命令** | `npm install`（或留空） |
| **部署命令** | `npx wrangler deploy` |
| **根目录** | `/`（仓库根，非 monorepo） |

### 或本地部署

```bash
npm install
npx wrangler deploy
```

### 部署后的地址

```
https://tvbox-spiders.<你的子域>.workers.dev/WBOX.json
https://tvbox-spiders.<你的子域>.workers.dev/pian4k.jar
```

**注意：Workers 免费版单文件最大 25 MB、单次部署总量 25 MB（压缩后）。本仓库 18.9 MB 未压缩，可以过。**

## 目录说明

```
.
├── wrangler.jsonc          部署配置
├── .assetsignore           部署排除规则
├── package.json            wrangler 版本锁定
├── WBOX.json               ★ 主订阅（10 个站，含片帝）
├── pian4k.jar              ★ 片帝 type:3 spider（csp_PianDi）
├── yingtan_1205.jar        影探（WBOX.json 引用）
├── ours13.jar              pian4k.jar 的 classes.dex 来源（重编译用）
├── k88-1.json              88看球 + 嗨球 + 咖啡直播订阅
├── sports_v6.jar           上面订阅用的 jar
├── dongpian/
│   ├── PianDi.java         片帝 spider 源码
│   └── Spider.java         基类 stub（编译用，不打包）
└── qr/                     m3u8 测试资源
```

## 片帝 spider 要点

详见 `tvbox-notes` 私有仓库的《经验与踩坑库.md》第 18 章，摘要：

- **签名**：`HMAC-SHA256(SECRET, "{METHOD}\n{path}\n{ts}\n{nonce}")` — 换行分隔，不是空格
- **搜索参数**：`q`（`keyword`/`search`/`query` 都被忽略）
- **详情懒解析**：只请求 `catalog`，线路名用预置常量，点播时才换票
- **`playback_source_id` 每集不同**：必须按 `label` 匹配
- **分类必须带 `sort=heat_desc`**：不带返回空
- **「最近更新」分类不存在**：`updated_desc`/`update_desc`/`latest` 全是空
