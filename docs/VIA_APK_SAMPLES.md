# Via APK 样本下载记录（豌豆荚）

数据来源：豌豆荚 Via 历史版本页（appId 6609177）

- 版本列表：`https://m.wandoujia.com/apps/6609177/history`（离线页面）

- 详情页：`https://m.wandoujia.com/apps/6609177/history_v<versionCode>`

- 旧版本（详情页无 apk 直链）：`https://wap.25pp.com/xiazai/6609177/history_v<versionCode>/`

  → 页面内嵌 JSON 的 `downloadUrl` 字段


豌豆荚一共提供 189 个 Via 历史版本（1.2.3 → 7.6.2）。

本次**只下载 BetterVia mapper 覆盖到的 11 个 versionCode**：


| # | Via | versionCode | 大小 | md5 | 来源 |
|---|---|---|---|---|---|
| 1 | 6.6.0 | 20250713 | 2565110 | `9197a939ee31d24c373a67e6d3a056d1` | m.wandoujia |
| 2 | 6.7.1 | 20250907 | 2594241 | `45a696a5f0965224edd7506048b4f451` | m.wandoujia |
| 3 | 6.8.0 | 20251024 | 2669733 | `6e2b131af49f36ab34a5720db443daee` | m.wandoujia |
| 4 | 6.9.0 | 20251223 | 2686648 | `9264ba12d3092244a4ff0c073f8bf7c9` | m.wandoujia |
| 5 | 7.0.0 | 20260211 | 2686648 | `d24607aac7587d64130cce0f64f778c4` | m.wandoujia |
| 6 | 7.1.0 | 20260410 | 2612223 | `6fde4b6ac7e936404dc14733e679b01c` | m.wandoujia |
| 7 | 7.2.1 | 20260706 | 2616411 | `7831b9677765f72bbc1c39ed3e6be029` | m.wandoujia |
| 8 | 7.3.3 | 20260823 | 2628334 | `ab631498d4ef26674e8f7e2ebfd9ef24` | m.wandoujia |
| 9 | 7.4.1 | 20261113 | 2714021 | `beaebee3ecbdb2e4108e5b30023cba2b` | m.wandoujia |
| 10 | 7.5.0 | 20261125 | 2804225 | `e5490d1f387d6408d75918af46a7950a` | m.wandoujia |
| 11 | 7.6.1 | 20261210 | 2729279 | `7c58cef33146fed6966a40bf7e806f0a` | m.wandoujia |

## 存放位置

- 工作区：`apk_samples/`（11 个，共 ~28MB）

- 原先已有的 3 个样本在仓库根：`Via_7.1.0.apk` / `Via_7.6.1.apk` / `Via_7.7.0.apk`

  - 7.1.0、7.6.1 与本次下载的 md5 完全一致（`6fde4b6a…` / `7c58cef3…`）

  - 7.7.0（20261222）不在 mapper 覆盖范围内，未重新下载


## 校验

- MT MCP 读出 11 个 APK 的 manifest：包名均为 `mark.via`，

  versionName / versionCode 与文件名全一致。

- 7.6.1 APK 的 md5 `7c58cef33146fed6966a40bf7e806f0a` 与豌豆荚页面 URL 中

  携带的 `md5=` 参数一致 → 下载链路可信。

- 注意：6.9.0 与 7.0.0 文件字节数相同（2686648）但 md5 不同，是两个不同的包。

