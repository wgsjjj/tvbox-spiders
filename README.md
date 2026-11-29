# tvbox-spiders

TVBox / 影视仓 订阅源。

## 订阅地址

国内可用（推荐，走加速）：

    https://gh-proxy.com/https://raw.githubusercontent.com/wgsjjj/tvbox-spiders/main/WBOX.json

    https://ghfast.top/https://raw.githubusercontent.com/wgsjjj/tvbox-spiders/main/WBOX.json

直连（境外/有代理时）：

    https://raw.githubusercontent.com/wgsjjj/tvbox-spiders/main/WBOX.json

<!-- SUBSCRIPTION-BOUNDARY -->

<!-- SPORTS-SUBSCRIPTION -->

<!-- MIRROR-SPEED -->

### 镜像速度（2026-11-29 晚高峰实测）

| 镜像 | allspider.jar (2.5MB) | 结论 |
|---|---|---|
| **ghfast.top** | **3.4 秒（742KB/s）** | ✅ **jar 全走这个** |
| gh-proxy.com | 59.7 秒（43KB/s） | 备用 |
| ghproxy.net | 213 秒（12KB/s） | 仅作 JSON 兜底 |

**所以配置里 jar 字段统一写 ghfast.top**，JSON 入口保留三个镜像。
JSON 只有 7KB，从哪个镜像拉差别不大；jar 是 11KB~2.5MB，必须走快的。

如果 ghfast.top 哪天挂了，把配置里所有 `ghfast.top` 批量替换成 `gh-proxy.com` 即可。

## 体育订阅（直播）

**两个站点：📺 88看球（NBA/欧冠） + ☕ 咖啡直播（足球/篮球）**

> 三个地址任选一个，内容完全一样，只是走的加速镜像不同。
> **同一个 APP 里只导入一个**，否则会出现两份重复站点。

```
https://ghfast.top/https://raw.githubusercontent.com/wgsjjj/tvbox-spiders/main/k88-1.json
```
```
https://gh-proxy.com/https://raw.githubusercontent.com/wgsjjj/tvbox-spiders/main/k88-3b.json
```
```
https://ghproxy.net/https://raw.githubusercontent.com/wgsjjj/tvbox-spiders/main/k88-2b.json
```

| 文件 | 镜像 | 说明 |
|---|---|---|
| `k88-1.json` | gh-proxy.com | 主用 |
| `k88-2b.json` | ghproxy.net | 备用 |
| `k88-3b.json` | ghfast.top | 备用 |
| `k88-2.json` / `k88-3.json` | — | 旧同名文件，内容已同步，用带 b 的更保险（CDN 缓存） |

### 站点与 jar 对应

| 站点 | api | 站点级 jar | 分类 |
|---|---|---|---|
| 📺 88看球 | `csp_K88Sports` | `gs12.jar` | 🔴 直播中 / 🏀 NBA / 📅 NBA预告 / ⚽ 欧冠 / 📅 欧冠预告 |
| ☕ 咖啡直播 | `csp_KFZB` | `kfzb2.jar` | 🔴 直播中 / 🏀 NBA / ⚽ 英超 |

**两个 jar 都是站点级**（写在 site 的 `jar` 字段里），全局 `spider` 留空 —— 所以互不覆盖。

## ⚠️ 订阅边界（重要，改配置前必读）

**仓库里有两类源，绝对不能混在一起：**

| 类型 | 订阅文件 | 装什么 | 不能装什么 |
|---|---|---|---|
| **点播 / 影视** | `WBOX.json` | 电影、剧集、动漫、综艺等**点播源**（type 3） | 直播源 |
| **直播** | `k88-1.json` / `k88-2b.json` / `k88-3b.json` | 88看球 + 咖啡直播（体育直播） | **任何点播源** |

### 三条铁律

1. **`tvbox.json` 已弃用** —— 不要往里加任何东西，也不要再发这个地址给用户。
   现在的主配置是 **`WBOX.json`**。历史上两个文件内容曾经一样，很容易改错一个。

2. **88看球是直播站点**（`k88-*.json`）—— 它只有体育赛事直播（NBA / 欧冠），
   不是影视源。**不要往这个订阅里加点播源**（咸鱼影视、小苹果、独播库……都不行）。

3. **咸鱼影视是点播源** —— 只加进 `WBOX.json`，不要加进 `k88-*.json`。

### 当前站点归属

| 站点 | api | jar | 归属订阅 |
|---|---|---|---|
| 🐟 咸鱼影视 | `csp_Xianyu8` | `xy8.jar` | **WBOX.json**（点播） |
| 📺 88看球 | `csp_K88Sports` | `gs12.jar` | **k88-*.json**（直播） |
| ☕ 咖啡直播 | `csp_KFZB` | `kfzb2.jar` | **k88-*.json**（直播） |

> 2026-11-29：曾经把咸鱼影视合并进 k88 直播订阅，被用户纠正。
> 那次错误的原因是没区分「点播源」和「直播源」，直接往正在用的 k88 上叠。

## 文件说明

| 文件 | 说明 |
|---|---|
| WBOX.json | **主配置（25 个点播源，含咸鱼影视）** |
| tvbox.json | **已弃用**，保留备份，不要再用 |
| k88-1.json / k88-2b.json / k88-3b.json | **直播订阅**：88看球（体育赛事），不要往里加点播源 |
| xy8.jar | 咸鱼影视 spider |
| gs12.jar | 88看球 spider |
| 666.jar | 全局 spider（2,119,237 字节 md5=3c1e44eeaf4767e11a75cea90afee683） |
| xiaopingguo.jar | 小苹果·荐片 |
| spiders.jar | 独播库 / 大师兄 |
| 4kvm-spider.jar | 4K影视 |
| guazi.js | 瓜子 JS 版（备用） |
| qr/ | 公告频道素材 |
