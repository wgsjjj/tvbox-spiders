# tvbox-spiders

TVBox / 影视仓 订阅源。

## 订阅地址

国内可用（推荐，走加速）：

    https://gh-proxy.com/https://raw.githubusercontent.com/wgsjjj/tvbox-spiders/main/WBOX.json

    https://ghfast.top/https://raw.githubusercontent.com/wgsjjj/tvbox-spiders/main/WBOX.json

直连（境外/有代理时）：

    https://raw.githubusercontent.com/wgsjjj/tvbox-spiders/main/WBOX.json

<!-- SUBSCRIPTION-BOUNDARY -->

## ⚠️ 订阅边界（重要，改配置前必读）

**仓库里有两类源，绝对不能混在一起：**

| 类型 | 订阅文件 | 装什么 | 不能装什么 |
|---|---|---|---|
| **点播 / 影视** | `WBOX.json` | 电影、剧集、动漫、综艺等**点播源**（type 3） | 直播源 |
| **直播** | `k88-1.json` / `k88-2b.json` / `k88-3b.json` | 88看球（体育直播） | **任何点播源** |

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
