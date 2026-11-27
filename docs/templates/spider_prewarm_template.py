# -*- coding: utf-8 -*-
"""
PY 爬虫标准预热写法模板（星秀 · 逻辑与星视界 spider_prewarm_template.py 一致）
复制后改类名/域名即可；不要放进 chaquo/src/main/python（不会被打包进 APK）。
规范全文见 docs/spider-prewarm-spec.md
"""
import requests
from base.spider import Spider


class SpiderMain(Spider):
    def init(self, extend=""):
        # 0) 站点级网关配置的判断依据（_gateway_flags(self.extend) 读它）
        #    不写这句，站点 ext 里的 {"gw":"1"} / {"imp":"..."} 读不到，网关档白配
        self.extend = extend

        # 1) 站点基础信息（按脚本实际情况设置）
        self.host = "https://example.com"

        # 2) 不要在 init() 里直接起线程预热！
        #    预热由壳子统一调用 prewarm() 钩子触发（配置加载完成后按勾选站点串行预热）。
        #    老写法 threading.Thread(target=_prewarm).start() 请迁移到下面的 prewarm()。

    # ------------------------------------------------------------------
    # 预热钩子：可重写；用 self.sess（与 self.fetch/post 同一个连接池）
    # ------------------------------------------------------------------
    def prewarm(self):
        try:
            # 预热首页连接；如果真实请求还打搜索接口，可加一个轻量的搜索入口 GET
            self.sess.get(self.host, timeout=3)
        except Exception:
            pass
        # 必须调用基类并原样返回：保留 {"gateway": bool, "url": 真实站点URL}
        # 网关档时壳子用 url 走 Preconnect.warm；PY 的 source.api 是 127.0.0.1
        # 本地脚本路径会被 hostOf 过滤，必须回传 self.host
        return super().prewarm()

    # ------------------------------------------------------------------
    # 如果脚本重写了 action()，必须透传 __prewarm__，否则壳子触发不到
    # ------------------------------------------------------------------
    def action(self, action):
        if action == "__prewarm__":
            return super().action(action)
        # ... 脚本自己的 action 逻辑
        return None

    # ------------------------------------------------------------------
    # 真实请求：统一用 self.fetch / self.post（基类已走 self.sess）
    # 不要写模块级 requests.get(url, ...)，那是另一个连接池，预热会白做
    # ------------------------------------------------------------------
    def homeContent(self, filter):
        rsp = self.fetch(self.host + "/api.php/ac=vod/ids=1")
        return rsp.json()

    def searchContent(self, key, quick, pg="1"):
        rsp = self.fetch(self.host + "/api.php", params={"wd": key, "pg": pg})
        return rsp.json()

    def playerContent(self, flag, id, vipFlags):
        return {"parse": 0, "playUrl": id}
