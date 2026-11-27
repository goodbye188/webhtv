# PY 爬虫预热规范（蜘蛛脚本标准写法 · 星秀版）

> 目标：让「站点预热」真正复用连接，而不是加载完脚本就结束。
> 适用：所有 `type==3` 的 py 爬虫脚本。
> **逻辑与星视界 `skill/avbox-spider-prewarm-spec.md` 一致**（WarmQueue → `__prewarm__` → prewarm/gateway → Preconnect 的四段链路相同，仅壳子调度类名、日志 tag 与设置项不同）。

## 1. 壳子侧机制（星秀 `com.fongmi.android.tv.api.CspWarmup` + `Preconnect`）

1. VodConfig 加载完成 → `CspWarmup.schedule("vod-config-loaded")`（500ms 后执行，`VodConfig.beforeLoad` 先 `reset()`）
2. 站点范围：增强功能 → **CSP预热**；默认模式只预热 1 个站点；自定义模式勾选 `csp_warmup_sites`；py 源可选；`type==3`；warmKey 去重（py 用 api、csp 用 jar）
3. 对每个站：`site.recent().spider()`（**先**加载 spider 并执行 py `init(extend)`），**然后** `spider.action("__prewarm__")`
4. 返回 JSON `{"gateway": bool, "url": str}`（`org.json`/gson 容错，非法 JSON→gateway=false）：
   - `gateway=false`：非网关档，预热动作已由脚本在 `prewarm()` 里用 `self.sess` 做完
   - `gateway=true`：壳子 OkHttp 网关档，py 侧 `self.sess` 预热无效 → `Preconnect.warm(url, null)`
   - `url` 空白 → 退回 `site.getApi()`（JAR/JS 可能就是真实 URL；PY 的 api 是本地脚本路径会被 localhost 过滤，无害）
5. **预热失败永远静默**（catch Throwable，不影响 init 结果、不影响站点可用性）
6. 日志 tag `csp-warmup`：`prewarm site=...` / `preconnect site=... url=...` / `prewarm-failed site=...`（开「调试日志」）

桥路（三端全通，无需新增桥）：`CspWarmup` → `Spider.action("__prewarm__")`；PY `chaquo/Spider.java` `callAttr("action", obj, action)` → `app.py:action()` → `ru.action(action)`；JS `JsSpider.call("action")`；JAR JVM 直接调。

**`Preconnect.warm(url, headers)`**：仅 `http(s)`，`hostOf()` 过滤 `127.0.0.1/localhost/::1`，**host 去重**（最多 64），`Request.Builder().url(link).head()`，`OkHttp.client().newCall(...).enqueue(...)`（**异步 HEAD，不读 body，`response.close()`，失败静默**），与真实请求同一 `OkHttpClient` 连接池。

## 2. 基类已经提供的能力（`chaquo/src/main/python/base/spider.py`）

| 能力 | 位置 | 说明 |
|---|---|---|
| 实例级 `self.sess` | `Spider.__init__` | `requests.Session()`，**hasattr 守卫**，单例下多次 `__init__` 不重建 |
| `fetch/post` 走 `self.sess` | `Spider.fetch` / `Spider.post` | 与脚本预热**共用同一个连接池** |
| `prewarm()` 钩子 | `Spider.prewarm` | 默认返回 `{"gateway": bool, "url": self.host or ''}`，由 `_gateway_flags(self.extend)` 判断 |
| `action("__prewarm__")` 分发 | `Spider.action` | 壳子统一触发；返回值必须 JSON 可序列化 |
| 网关档 | `_gateway_flags` + `gateway_request` | 站点 `{"gw":"1"}`/`{"imp":"..."}` + 全局 `Prefers py_gateway/py_impersonate`；`/webResource`；`imp`→tls-client |

## 3. 脚本必须遵守的规范

### 3.1 连接池唯一

- **不要**用模块级 `requests.get/post(...)` 发真实请求。
- 用 `self.fetch(...) / self.post(...)`（基类已走 `self.sess`）；若必须直接用 requests，用 `self.sess.get/post`。
- 预热请求和真实请求**必须是同一个 Session 实例**，否则预热无效。

### 3.2 实现 `prewarm()` 钩子（不要在 init 里直接起线程预热）

- 重写 `prewarm()`，用 `self.sess.get(预热URL, timeout=3)` 预热真实请求会用到的 URL（首页/搜索入口等）。
- 预热动作**轻量**（建议 timeout 2-3 秒，1-2 个请求），预热队列是串行的，单个脚本不能长时间占住。
- **重写 `prewarm()` 必须先调基类并原样返回**，以保留网关档判定：
  ```python
  def prewarm(self):
      try:
          self.sess.get(self.host, timeout=3)
      except Exception:
          pass
      return super().prewarm()   # 必须：保留 {"gateway": bool, "url": 真实站点URL}
  ```
- 如果脚本重写了 `action()`，**必须**在其中处理 `__prewarm__`（或先调 `super().action(action)`）：
  ```python
  def action(self, action):
      if action == "__prewarm__":
          return super().action(action)
      ...  # 自己的逻辑
  ```
- **不要**在 `init()` 里自己 `threading.Thread(_prewarm).start()`——预热由壳子统一调 `prewarm()`；脚本已有的 init 内预热应迁移到 `prewarm()`，且**不要与 `prewarm()` 重复预热**。

### 3.3 返回值必须 JSON 可序列化

`app.py:action()` 会对 `prewarm()` 返回值 `json.dumps(..., ensure_ascii=False)`，只能返回 dict/list/str/int/bool/None，**不要返回 Response 对象**。

### 3.4 网关档（gw / imp）

站点 ext 配 `{"gw":"1"}` 或 `{"imp":"chrome_131"}`，或全局 `Prefers["py_gateway"]="1"`/`Prefers["py_impersonate"]=...` 时，请求走壳子 OkHttp 网关（HTTP/2+Conscrypt+代理；`imp`→tls-client 仿真，`chrome_131` 等档），PY 侧 `self.sess` 预热**无效**。基类 `prewarm()` 返回 `gateway=true`，壳子改用 `Preconnect.warm()` 预热 TLS。脚本**不要自己处理网关档**，保留 `super().prewarm()` 即可。

**站点级网关的前提**：脚本 `init(extend)` 里必须写 `self.extend = extend`。
- `fetch/post/prewarm` 用 `_gateway_flags(self.extend)` 判断；基类只把 `self.extend` 初始化为 `''`，调用方只 `ru.init(extend)`，不会帮脚本赋值。
- 不写这句 → 站点 ext 的 `gw/imp` 读不到 → 仍走 PY requests（全局 Prefers 兜底仍生效）。

**网关档必须回传真实站点 URL**：PY 站点 `source.api` 是本地脚本路径（`127.0.0.1:9978/...`），壳子 `Preconnect.hostOf()` 过滤 localhost。`prewarm()` 返回值要带 `url`：`{"gateway": true, "url": self.host}`（基类默认读 `self.host`，脚本用别的变量名就重写并显式返回）。壳子取 `url` 调 `Preconnect.warm(url, null)`，缺失才退回 `source.api`。

## 4. 与星视界的差异（同逻辑，换名）

| 项 | 星视界 | 星秀 |
|---|---|---|
| 壳子调度 | `WarmQueue` + `WarmupSettingsState` + `spider_warmup_sites` + `echo-warm-spider` | `CspWarmup` + `csp_warmup*` + `csp-warmup` |
| 触发 | `WarmQueue.triggerPrewarm` | `CspWarmup.triggerPrewarm` |
| Preconnect 包 | `com.github.avbox.osc.net.Preconnect` | `com.fongmi.android.tv.api.Preconnect` |
| 连接池 | `HttpClients.itvClient()` | `com.github.catvod.net.OkHttp.client()` |
| 预热结果解析 | `org.json.JSONObject` | gson `App.gson()` |
| 星秀额外 | — | 默认模式自动预热 1 个 + py 源可预热 + `normalizeExt "[]"→"{}"` |

**py 脚本层面两边完全一致**（`self.sess` + `prewarm()` + `__prewarm__` + `_gateway_flags` + `py_gateway`/`py_impersonate` + `app.py` `json.dumps`），脚本可在两壳子通用。

## 5. 模板

- `docs/templates/spider_prewarm_template.py`（可直接复制改造；放 `docs/` 不会打包进 APK）
