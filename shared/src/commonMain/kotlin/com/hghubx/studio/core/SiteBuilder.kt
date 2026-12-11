package com.hghubx.studio.core

import com.hghubx.studio.platform.JSONObject
import com.hghubx.studio.platform.AtomicBoolean

enum class SiteKind {
    MACCMS_JSON,
    HTML_VIDEO,
}

data class BuildOptions(
    val url: String,
    val backupUrlsCsv: String = "",
    val customName: String = "",
    val author: String = "HGhubX Android Studio",
    val version: String = "1.0.0",
    val modeOverride: String = "auto",
    val timeoutMs: Int = 12000,
    val cancelFlag: AtomicBoolean? = null,
)

data class BuildResult(
    val kind: SiteKind,
    val id: String,
    val name: String,
    val origin: String,
    val apiUrl: String,
    val networkMode: String,
    val coverAspect: String,
    val latencyMs: Long,
    val itemCount: Int,
    val channelCount: Int,
    val coverHttp: Int,
    val packageJson: String,
    val shareCode: String,
    val summaryLog: String,
)

data class MacCmsProbeInfo(
    val apiUrl: String,
    val latencyMs: Long,
    val itemCount: Int,
    val coverHttp: Int,
    val coverOrigin: String?,
    val streamOrigin: String?,
    val channels: List<Channel>,
)

object SiteBuilder {
    private val SHORTCUT_ICONS = listOf("film", "flame", "star", "clock", "spark", "layers")
    private val PORTRAIT_KWS = listOf("电影", "連續劇", "连续剧", "电视剧", "动漫", "動漫", "综艺", "綜藝", "短剧", "短劇", "剧集", "番剧", "美剧", "韩剧", "港剧")
    private val BAD_NAV_PARTS = listOf(
        "login", "logout", "register", "signup", "signin", "privacy", "terms", "dmca",
        "contact", "about", "faq", "help", "rss", "sitemap", "wp-json", ".css", ".js",
        ".png", ".jpg", ".svg", ".ico", "user", "account", "profile"
    )

    fun sanitizeSourceId(prefix: String, host: String): String {
        val sb = StringBuilder()
        sb.append(prefix).append('.')
        var prevSep = true
        for (c in host) {
            when {
                c in 'a'..'z' || c in '0'..'9' || c == '_' -> {
                    sb.append(c)
                    prevSep = false
                }
                c in 'A'..'Z' -> {
                    sb.append(c.lowercaseChar())
                    prevSep = false
                }
                c == '.' || c == '-' -> {
                    if (!prevSep) {
                        sb.append(c)
                        prevSep = true
                    }
                }
                !prevSep -> {
                    sb.append('-')
                    prevSep = true
                }
            }
        }
        while (sb.length > prefix.length + 1 && (sb[sb.length - 1] == '.' || sb[sb.length - 1] == '-')) {
            sb.deleteCharAt(sb.length - 1)
        }
        if (sb.length <= prefix.length + 1) sb.append("site")
        return sb.toString()
    }

    private fun isCloudflareOrBlocked(status: Int, body: String): Boolean {
        if (status == 403 || status == 503 || status == 429) {
            if (status == 403 ||
                body.contains("Just a moment") ||
                body.contains("cf-browser-verification") ||
                body.contains("challenges.cloudflare.com") ||
                body.contains("Attention Required")
            ) return true
        }
        return false
    }

    fun extractHtmlTitle(html: String): String? {
        val m = Regex("""<title[^>]*>([\s\S]*?)</title>""", RegexOption.IGNORE_CASE).find(html) ?: return null
        val raw = m.groupValues[1].trim()
        if (raw.isEmpty()) return null
        val truncated = HghubxCrypto.truncateUtf8Runes(raw, 32).trim(' ', '-', '|', '_', ':')
        return truncated.ifEmpty { null }
    }

    fun appendWildcardMediaIfValid(list: MutableList<String>, hostOrUrl: String) {
        val h = HghubxCrypto.extractHost(hostOrUrl)
        val base = HghubxCrypto.extractBaseDomain(h)
        if (!HghubxCrypto.isValidWildcardDomain(base)) return
        val wild = "https://*.$base"
        if (list.none { it.equals(wild, ignoreCase = true) }) list.add(wild)
    }

    private fun isIgnoredNavHref(href: String): Boolean {
        if (href.length < 2 || href.length > 96) return true
        if (!href.startsWith('/') || href.startsWith("//")) return true
        if (href.contains("javascript:") || href.contains('#')) return true
        val lower = href.lowercase()
        return BAD_NAV_PARTS.any { lower.contains(it) }
    }

    fun trimNavLabel(raw: String): String {
        var s = raw
        while (true) {
            val before = s
            s = s.trim(' ', '\t', '\r', '\n', '|', '/', '·', '•')
            if (s == before) break
        }
        return s
    }

    fun extractHtmlNavAndImages(html: String, origin: String): Pair<List<Channel>, List<String>> {
        val channels = ArrayList<Channel>()
        val imageHosts = ArrayList<String>()
        imageHosts.add(origin)

        val seenHref = HashSet<String>()
        val aRe = Regex("""<a\b([^>]*)>([\s\S]*?)</a>""", RegexOption.IGNORE_CASE)
        val hrefRe = Regex("""\bhref\s*=\s*(?:"([^"]*)"|'([^']*)')""", RegexOption.IGNORE_CASE)
        val origHostPart = if (origin.length > 8) origin.substring(8) else ""

        for (m in aRe.findAll(html)) {
            if (channels.size >= 12) break
            val attrs = m.groupValues[1]
            val inner = m.groupValues[2]
            if (inner.contains("<img", ignoreCase = true) || inner.length > 120) continue
            val hm = hrefRe.find(attrs) ?: continue
            var href = (hm.groupValues[1].ifEmpty { hm.groupValues[2] }).trim()
            if (href.startsWith(origin, ignoreCase = true) && href.length > origin.length && href[origin.length] == '/') {
                href = href.substring(origin.length)
            } else if (origHostPart.isNotEmpty()) {
                val p1 = "//$origHostPart/"
                val p2 = "http://$origHostPart/"
                if (href.startsWith(p1, ignoreCase = true)) {
                    href = href.substring(2 + origHostPart.length)
                } else if (href.startsWith(p2, ignoreCase = true)) {
                    href = href.substring(7 + origHostPart.length)
                }
            }
            if (isIgnoredNavHref(href) || !seenHref.add(href)) continue
            val plain = trimNavLabel(inner.replace(Regex("<[^>]+>"), " ").replace(Regex("\\s+"), " "))
            if (plain.length < 2 || plain.length > 36) continue
            val safeLabel = HghubxCrypto.truncateUtf8Runes(plain, 16)
            if (safeLabel.length >= 2) {
                channels.add(Channel(href, safeLabel))
            }
        }

        val imgRe = Regex("""<img\b[^>]*(?:data-src|data-original|src)\s*=\s*(?:"([^"]+)"|'([^']+)')""", RegexOption.IGNORE_CASE)
        for (m in imgRe.findAll(html)) {
            if (imageHosts.size >= 6) break
            val u = m.groupValues[1].ifEmpty { m.groupValues[2] }
            if (u.startsWith("https://")) {
                val imgOrig = HghubxCrypto.normalizeHttpsOrigin(u)
                if (imageHosts.none { it.equals(imgOrig, ignoreCase = true) }) {
                    imageHosts.add(imgOrig)
                }
            }
        }
        return channels to imageHosts
    }

    private fun inferPortraitFromChannels(channels: List<Channel>, title: String): Boolean {
        return PORTRAIT_KWS.any { kw ->
            title.contains(kw) || channels.any { it.label.contains(kw) }
        }
    }

    private fun buildMacCmsScript(
        primaryOrigin: String,
        primaryApi: String,
        mirrorOrigins: List<String>,
        mirrorApis: List<String>,
    ): String {
        val mirrorJson = mirrorOrigins.mapIndexed { i, mo ->
            "${HghubxCrypto.jsonEscape(mo)}:${HghubxCrypto.jsonEscape(mirrorApis[i])}"
        }.joinToString(",")
        return """
const __MIRROR_APIS = {$mirrorJson};
const API_ORIGIN = ${HghubxCrypto.jsonEscape(primaryOrigin)};
const API_URL = ${HghubxCrypto.jsonEscape(primaryApi)};
const UA = ${HghubxCrypto.jsonEscape(HttpClient.CHROME_UA)};
function __activeApi(overrideBase) {
  const b = String(overrideBase || (typeof host !== "undefined" && host.info && host.info.baseUrl) || API_ORIGIN).replace(/\/+$/, "").toLowerCase();
  return __MIRROR_APIS[b] || API_URL;
}
function buildUrl(params, overrideBase) {
  const base = __activeApi(overrideBase);
  const qs = Object.keys(params || {}).filter(function (k) {
    return params[k] !== undefined && params[k] !== null && String(params[k]) !== "";
  }).map(function (k) {
    return encodeURIComponent(k) + "=" + encodeURIComponent(String(params[k]));
  }).join("&");
  if (!qs) return base;
  return base + (base.indexOf("?") >= 0 ? "&" : "?") + qs;
}
function fetchJson(params, overrideBase) {
  const res = host.fetch({
    url: buildUrl(params, overrideBase),
    method: "GET",
    headers: { Accept: "application/json", "User-Agent": UA },
    timeoutMs: 12000
  });
  if (!res || !res.ok) throw new Error("HTTP " + (res ? res.status : 0));
  return JSON.parse(res.text || "{}");
}
function mapCard(v) {
  return {
    id: String(v.vod_id || ""),
    title: String(v.vod_name || "").trim(),
    cover: String(v.vod_pic || "").trim(),
    subtitle: String(v.vod_remarks || v.type_name || "").trim(),
    updatedAt: String(v.vod_time || "").trim()
  };
}
function parsePlayGroups(vod) {
  const fromArr = String(vod.vod_play_from || "").split("${"$"}${"$"}${"$"}");
  const urlArr = String(vod.vod_play_url || "").split("${"$"}${"$"}${"$"}");
  const groups = [];
  for (let i = 0; i < urlArr.length; i++) {
    const raw = (urlArr[i] || "").trim();
    if (!raw) continue;
    const eps = raw.split("#").map(function (seg, idx) {
      const parts = seg.split("$");
      const title = parts.length > 1 ? parts[0].trim() : ("第" + (idx + 1) + "集");
      const u = (parts.length > 1 ? parts.slice(1).join("$") : parts[0]).trim();
      return u ? { id: String(i) + ":" + String(idx), title: title, url: u } : null;
    }).filter(Boolean);
    if (eps.length > 0) {
      const label = (fromArr[i] || ("线路" + (i + 1))).trim();
      const isHls = eps.some(function (e) { return /\.m3u8(\?|$)/i.test(e.url); });
      groups.push({ name: label, isHls: isHls, episodes: eps });
    }
  }
  groups.sort(function (a, b) { return (b.isHls ? 1 : 0) - (a.isHls ? 1 : 0); });
  return groups;
}
module.exports = {
  home: function (input) {
    const pg = Number(input && input.page) || 1;
    const data = fetchJson({ ac: "videolist", pg: pg });
    const list = Array.isArray(data.list) ? data.list : [];
    return { items: list.map(mapCard), hasMore: pg < (Number(data.pagecount) || 1) };
  },
  category: function (input) {
    const pg = Number(input && input.page) || 1;
    const t = String((input && (input.channel || input.id || input.cate)) || "");
    const params = { ac: "videolist", pg: pg };
    if (t && t !== "all" && t !== "latest") params.t = t;
    const data = fetchJson(params);
    const list = Array.isArray(data.list) ? data.list : [];
    return { items: list.map(mapCard), hasMore: pg < (Number(data.pagecount) || 1) };
  },
  search: function (input) {
    const pg = Number(input && input.page) || 1;
    const wd = String((input && (input.keyword || input.query)) || "").trim();
    if (!wd) return { items: [], hasMore: false };
    const data = fetchJson({ ac: "videolist", wd: wd, pg: pg });
    const list = Array.isArray(data.list) ? data.list : [];
    return { items: list.map(mapCard), hasMore: pg < (Number(data.pagecount) || 1) };
  },
  detail: function (input) {
    const id = String((input && input.id) || "");
    const data = fetchJson({ ac: "detail", ids: id });
    const vod = Array.isArray(data.list) && data.list[0] ? data.list[0] : {};
    const groups = parsePlayGroups(vod);
    const primary = groups[0] ? groups[0].episodes : [];
    return {
      id: String(vod.vod_id || id),
      title: String(vod.vod_name || "").trim(),
      cover: String(vod.vod_pic || "").trim(),
      description: String(vod.vod_content || vod.vod_blurb || "").replace(/<[^>]+>/g, "").trim(),
      episodes: primary.map(function (e) { return { id: e.url, title: e.title, url: e.url }; })
    };
  },
  playback: function (input) {
    const direct = String((input && (input.url || input.episodeId)) || "").trim();
    if (/^https?:\/\//i.test(direct)) {
      const kind = /\.m3u8(\?|$)/i.test(direct) ? "hls" : "mp4";
      return { url: direct, type: kind, headers: { "User-Agent": UA } };
    }
    const id = String((input && input.id) || "");
    const data = fetchJson({ ac: "detail", ids: id });
    const vod = Array.isArray(data.list) && data.list[0] ? data.list[0] : {};
    const groups = parsePlayGroups(vod);
    const ep = groups[0] && groups[0].episodes[0];
    if (!ep) throw new Error("未找到可播放地址");
    const kind = /\.m3u8(\?|$)/i.test(ep.url) ? "hls" : "mp4";
    return { url: ep.url, type: kind, headers: { "User-Agent": UA } };
  },
  discoverMirrors: function () {
    const urls = Object.keys(__MIRROR_APIS);
    return { items: urls.map(function (u, i) { return { url: u, name: i === 0 ? "主线路" : ("备用线路 " + i) }; }) };
  },
  probeLine: function (input) {
    const base = input && input.baseUrl ? String(input.baseUrl) : API_ORIGIN;
    const data = fetchJson({ ac: "videolist", pg: 1 }, base);
    const list = Array.isArray(data.list) ? data.list : [];
    return { ok: list.length > 0, items: list.slice(0, 5).map(mapCard) };
  }
};
        """.trimIndent()
    }

    private fun buildHtmlSiteScript(primaryOrigin: String, mirrorOrigins: List<String>): String {
        val mirrorsJson = mirrorOrigins.joinToString(",") { HghubxCrypto.jsonEscape(it) }
        return """
const BASE_ORIGIN = ${HghubxCrypto.jsonEscape(primaryOrigin)};
const MIRRORS = [$mirrorsJson];
const UA = ${HghubxCrypto.jsonEscape(HttpClient.CHROME_UA)};
function activeOrigin(overrideBase) {
  return String(overrideBase || (typeof host !== "undefined" && host.info && host.info.baseUrl) || BASE_ORIGIN).replace(/\/+$/, "");
}
function absUrl(raw, base) {
  const s = String(raw || "").trim();
  if (!s) return "";
  if (/^https?:\/\//i.test(s)) return s;
  if (s.indexOf("//") === 0) return "https:" + s;
  const b = activeOrigin(base);
  return s[0] === "/" ? (b + s) : (b + "/" + s);
}
function fetchHtml(url, overrideBase) {
  const b = activeOrigin(overrideBase);
  const res = host.fetch({
    url: url,
    method: "GET",
    headers: { "User-Agent": UA, Referer: b + "/", Accept: "text/html,application/xhtml+xml,*/*;q=0.8" },
    timeoutMs: 15000
  });
  if (!res || !res.ok) throw new Error("HTTP " + (res ? res.status : 0));
  return String(res.text || "");
}
function parseCards(html, base) {
  const items = [];
  const seen = {};
  const re = /<a\b[^>]*href=["']([^"'#]+)["'][^>]*>([\s\S]*?)<\/a>/gi;
  let m;
  while ((m = re.exec(html)) !== null && items.length < 48) {
    const href = absUrl(m[1], base);
    const inner = m[2] || "";
    const imgM = inner.match(/<img\b[^>]*(?:data-src|data-original|data-lazy-src|src)=["']([^"']+)["']/i);
    if (!imgM) continue;
    const cover = absUrl(imgM[1], base);
    const altM = inner.match(/\balt=["']([^"']+)["']/i) || m[0].match(/\btitle=["']([^"']+)["']/i);
    const textTitle = inner.replace(/<[^>]+>/g, " ").replace(/\s+/g, " ").trim();
    const title = ((altM && altM[1]) || textTitle || "").trim();
    if (!href || !title || title.length < 2 || seen[href]) continue;
    seen[href] = true;
    items.push({ id: href, title: title.slice(0, 100), cover: cover, url: href });
  }
  return items;
}
function extractMediaUrl(html, base) {
  const patterns = [
    /(?:hlsUrl|video_url|videoUrl|file|src|url)\s*[:=]\s*["'](https?:\/\/[^"']+\.(?:m3u8|mp4)[^"']*)["']/i,
    /(https?:\/\/[^"'\s<>\\]+\.m3u8(?:\?[^"'\s<>\\]*)?)/i,
    /(https?:\/\/[^"'\s<>\\]+\.mp4(?:\?[^"'\s<>\\]*)?)/i,
    /<source\b[^>]*src=["']([^"']+)["']/i,
    /<video\b[^>]*src=["']([^"']+)["']/i
  ];
  for (let i = 0; i < patterns.length; i++) {
    const m = html.match(patterns[i]);
    if (m && m[1]) return absUrl(m[1].replace(/\\\//g, "/"), base);
  }
  return "";
}
module.exports = {
  home: function (input) {
    const pg = Number(input && input.page) || 1;
    const b = activeOrigin();
    const url = pg <= 1 ? (b + "/") : (b + "/?page=" + pg);
    const items = parseCards(fetchHtml(url, b), b);
    return { items: items, hasMore: items.length >= 12 };
  },
  category: function (input) {
    const pg = Number(input && input.page) || 1;
    const ch = String((input && (input.channel || input.id)) || "/");
    const b = activeOrigin();
    const baseUrl = ch === "latest" || ch === "home" ? (b + "/") : absUrl(ch, b);
    const sep = baseUrl.indexOf("?") >= 0 ? "&" : "?";
    const url = pg <= 1 ? baseUrl : (baseUrl + sep + "page=" + pg);
    const items = parseCards(fetchHtml(url, b), b);
    return { items: items, hasMore: items.length >= 12 };
  },
  search: function (input) {
    const wd = encodeURIComponent(String((input && (input.keyword || input.query)) || "").trim());
    if (!wd) return { items: [], hasMore: false };
    const b = activeOrigin();
    const items = parseCards(fetchHtml(b + "/search?q=" + wd, b), b);
    return { items: items, hasMore: false };
  },
  detail: function (input) {
    const url = absUrl((input && (input.url || input.id)) || "");
    const b = activeOrigin();
    const html = fetchHtml(url, b);
    const tM = html.match(/<title[^>]*>([\s\S]*?)<\/title>/i);
    const ogImg = html.match(/property=["']og:image["'][^>]*content=["']([^"']+)["']/i);
    const title = tM ? tM[1].replace(/\s+/g, " ").trim() : url;
    return { id: url, title: title, cover: ogImg ? absUrl(ogImg[1], b) : "", episodes: [{ id: url, title: "正片", url: url }] };
  },
  playback: function (input) {
    const pageUrl = absUrl((input && (input.url || input.episodeId || input.id)) || "");
    const b = activeOrigin();
    if (/\.(?:m3u8|mp4)(\?|$)/i.test(pageUrl)) {
      return { url: pageUrl, type: /\.m3u8/i.test(pageUrl) ? "hls" : "mp4", headers: { "User-Agent": UA, Referer: b + "/" } };
    }
    const html = fetchHtml(pageUrl, b);
    const mediaUrl = extractMediaUrl(html, b);
    if (!mediaUrl) throw new Error("未能从页面直接解析媒体流地址，建议切换浏览器嗅探模式");
    return { url: mediaUrl, type: /\.m3u8/i.test(mediaUrl) ? "hls" : "mp4", headers: { "User-Agent": UA, Referer: pageUrl } };
  },
  discoverMirrors: function () {
    return { items: MIRRORS.map(function (u, i) { return { url: u, name: i === 0 ? "主线路" : ("备用线路 " + i) }; }) };
  },
  probeLine: function (input) {
    const b = activeOrigin(input && input.baseUrl);
    const items = parseCards(fetchHtml(b + "/", b), b);
    return { ok: items.length > 0, items: items.slice(0, 5) };
  }
};
        """.trimIndent()
    }

    fun probeMacCmsEndpoint(
        origin: String,
        explicitUrl: String?,
        timeoutMs: Int,
        cancelFlag: AtomicBoolean? = null,
    ): MacCmsProbeInfo? {
        val candidates = ArrayList<String>()
        if (explicitUrl != null && (explicitUrl.contains("/api.php") || explicitUrl.contains("/inc/"))) {
            candidates.add(explicitUrl.substringBefore('?'))
        }
        for (sfx in listOf("/api.php/provide/vod/", "/api.php/provide/vod/at/json/", "/inc/apijson_vod.php")) {
            val u = "$origin$sfx"
            if (!candidates.contains(u)) candidates.add(u)
        }

        for (apiBase in candidates) {
            if (cancelFlag?.get() == true) return null
            val res = runCatching {
                HttpClient.fetch("$apiBase?ac=videolist&pg=1", accept = "application/json, text/plain, */*", timeoutMs = timeoutMs, maxBodyBytes = 2 * 1024 * 1024)
            }.getOrNull() ?: continue

            if (res.status !in 200..299) continue
            val trimmed = HghubxCrypto.trimUtf8BomAndSpace(res.body)
            if (!trimmed.startsWith("{")) continue
            val obj = runCatching { JSONObject(trimmed) }.getOrNull() ?: continue
            val listArr = obj.optJSONArray("list") ?: continue
            if (listArr.length() == 0) continue

            var coverHttp = 0
            var coverOrig: String? = null
            var streamOrig: String? = null
            val first = listArr.optJSONObject(0)
            if (first != null) {
                val pic = first.optString("vod_pic", "")
                if (pic.startsWith("http")) {
                    coverHttp = HttpClient.headOrRangeStatus(pic, origin, 5000)
                    coverOrig = HghubxCrypto.normalizeHttpsOrigin(pic)
                }
                val playRaw = first.optString("vod_play_url", "")
                val idx = playRaw.indexOf("https://")
                if (idx >= 0) {
                    val end = playRaw.indexOfAny(charArrayOf('#', '$', ' '), idx).let { if (it < 0) playRaw.length else it }
                    streamOrig = HghubxCrypto.normalizeHttpsOrigin(playRaw.substring(idx, end))
                }
            }

            val channels = ArrayList<Channel>()
            runCatching {
                val cres = HttpClient.fetch("$apiBase?ac=list&pg=1", accept = "application/json, text/plain, */*", timeoutMs = timeoutMs, maxBodyBytes = 512 * 1024)
                if (cres.status in 200..299) {
                    val cobj = JSONObject(HghubxCrypto.trimUtf8BomAndSpace(cres.body))
                    val clsArr = cobj.optJSONArray("class")
                    if (clsArr != null) {
                        for (i in 0 until minOf(clsArr.length(), 20)) {
                            val cv = clsArr.optJSONObject(i) ?: continue
                            val lbl = cv.optString("type_name", "").trim()
                            val tid = cv.opt("type_id")?.toString() ?: ""
                            if (lbl.isNotEmpty() && tid.isNotEmpty()) channels.add(Channel(tid, lbl))
                        }
                    }
                }
            }
            return MacCmsProbeInfo(apiBase, res.latencyMs, listArr.length(), coverHttp, coverOrig, streamOrig, channels)
        }
        return null
    }

    fun isYouTubeHost(host: String): Boolean {
        return host.equals("youtube.com", ignoreCase = true) ||
            host.equals("m.youtube.com", ignoreCase = true) ||
            host.equals("music.youtube.com", ignoreCase = true) ||
            host.equals("youtu.be", ignoreCase = true) ||
            host.lowercase().endsWith(".youtube.com")
    }

    private fun buildYouTubeScript(): String = """
const YT_ORIGIN = "https://www.youtube.com";
const WEB_UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36";
const IOS_UA = "com.google.ios.youtube/19.29.1 (iPhone16,2; U; CPU iOS 17_5_1 like Mac OS X)";
const ANDROID_UA = "com.google.android.youtube/19.29.37 (Linux; U; Android 14) gzip";

function extractVideoId(raw) {
  const s = String(raw || "").trim();
  const m = s.match(/(?:v=|\/shorts\/|\/embed\/|youtu\.be\/|^)([A-Za-z0-9_-]{11})(?:[?&#]|$)/);
  return m ? m[1] : "";
}
function readText(obj) {
  if (!obj) return "";
  if (typeof obj === "string") return obj;
  if (obj.simpleText) return String(obj.simpleText);
  if (Array.isArray(obj.runs)) return obj.runs.map(function (r) { return r && r.text ? r.text : ""; }).join("");
  return "";
}
function postInnerTube(endpoint, payload, ua) {
  const res = host.fetch({
    url: YT_ORIGIN + "/youtubei/v1/" + endpoint + "?prettyPrint=false",
    method: "POST",
    headers: {
      "Content-Type": "application/json",
      "User-Agent": ua || WEB_UA,
      "Accept": "application/json",
      "Origin": YT_ORIGIN,
      "Referer": YT_ORIGIN + "/"
    },
    body: JSON.stringify(payload),
    timeoutMs: 15000
  });
  if (!res || !res.ok) throw new Error("YouTube API HTTP " + (res ? res.status : 0));
  return JSON.parse(res.text || "{}");
}
function collectVideos(node, out, seen, depth) {
  if (!node || typeof node !== "object" || out.length >= 40 || depth > 14) return;
  if (Array.isArray(node)) {
    for (let i = 0; i < node.length; i++) collectVideos(node[i], out, seen, depth + 1);
    return;
  }
  const vid = typeof node.videoId === "string" && /^[A-Za-z0-9_-]{11}$/.test(node.videoId) ? node.videoId : "";
  if (vid && !seen[vid]) {
    const t = readText(node.title) || readText(node.headline);
    if (t) {
      seen[vid] = true;
      const owner = readText(node.ownerText) || readText(node.shortBylineText) || readText(node.longBylineText);
      const dur = readText(node.lengthText);
      const sub = [owner, dur].filter(Boolean).join(" · ");
      const cover = "https://i.ytimg.com/vi/" + vid + "/hqdefault.jpg";
      out.push({
        id: vid,
        title: t,
        cover: cover,
        subtitle: sub,
        url: YT_ORIGIN + "/watch?v=" + vid
      });
      return;
    }
  }
  const keys = Object.keys(node);
  for (let i = 0; i < keys.length; i++) {
    collectVideos(node[keys[i]], out, seen, depth + 1);
  }
}
function fetchSearchItems(query) {
  const data = postInnerTube("search", {
    context: { client: { clientName: "WEB", clientVersion: "2.20241126.01.00", hl: "zh-CN", gl: "US" } },
    query: query
  }, WEB_UA);
  const items = [];
  collectVideos(data, items, {}, 0);
  return items;
}
function resolvePlayer(vid) {
  const clients = [
    {
      ua: IOS_UA,
      ctx: { clientName: "IOS", clientVersion: "19.29.1", deviceMake: "Apple", deviceModel: "iPhone16,2", osName: "iPhone", osVersion: "17.5.1", hl: "zh-CN", gl: "US" }
    },
    {
      ua: ANDROID_UA,
      ctx: { clientName: "ANDROID", clientVersion: "19.29.37", androidSdkVersion: 34, hl: "zh-CN", gl: "US" }
    }
  ];
  for (let i = 0; i < clients.length; i++) {
    try {
      const data = postInnerTube("player", {
        context: { client: clients[i].ctx },
        videoId: vid,
        contentCheckOk: true,
        racyCheckOk: true
      }, clients[i].ua);
      const sd = data && data.streamingData;
      if (!sd) continue;
      if (sd.hlsManifestUrl) {
        return { url: sd.hlsManifestUrl, type: "hls", headers: { "User-Agent": clients[i].ua }, detail: data.videoDetails || {} };
      }
      const fmts = (Array.isArray(sd.formats) ? sd.formats : []).filter(function (f) { return f && f.url; });
      fmts.sort(function (a, b) { return (Number(b.height) || 0) - (Number(a.height) || 0); });
      if (fmts.length > 0) {
        return { url: fmts[0].url, type: "mp4", headers: { "User-Agent": clients[i].ua }, detail: data.videoDetails || {} };
      }
    } catch (e) {}
  }
  throw new Error("未能获取 YouTube 播放流（可能需要代理或该视频受限）");
}
const CHANNEL_MAP = {
  home: { browseId: "FEwhat_to_watch", q: "4K HDR 精选视频" },
  trending: { browseId: "FEtrending", q: "trending videos" },
  music: { browseId: "UC-9-kyTW8ZkZNDHQJ6FgpwQ", q: "official music video 4k" },
  gaming: { browseId: "UCOpNcN46UbXVtpKMrmU4Abg", q: "gaming gameplay 4k" },
  movies: { browseId: "UClgRkhTL3_hImCAmdLfDE4g", q: "official movie trailer 4k" },
  news: { browseId: "UCYfdidRxbB8Qhf0Nx7ioOYw", q: "world news live" },
  sports: { browseId: "UCEgdi0XIXXZ-qJOFPf4JSKw", q: "sports highlights 4k" }
};
module.exports = {
  home: function () {
    try {
      const data = postInnerTube("browse", {
        context: { client: { clientName: "WEB", clientVersion: "2.20241126.01.00", hl: "zh-CN", gl: "US" } },
        browseId: "FEwhat_to_watch"
      }, WEB_UA);
      const items = [];
      collectVideos(data, items, {}, 0);
      if (items.length >= 4) return { items: items, hasMore: false };
    } catch (e) {}
    return { items: fetchSearchItems("4K HDR 热门精选视频"), hasMore: false };
  },
  category: function (input) {
    const ch = String((input && (input.channel || input.id)) || "trending");
    const cfg = CHANNEL_MAP[ch] || CHANNEL_MAP.trending;
    try {
      const data = postInnerTube("browse", {
        context: { client: { clientName: "WEB", clientVersion: "2.20241126.01.00", hl: "zh-CN", gl: "US" } },
        browseId: cfg.browseId
      }, WEB_UA);
      const items = [];
      collectVideos(data, items, {}, 0);
      if (items.length >= 4) return { items: items, hasMore: false };
    } catch (e) {}
    return { items: fetchSearchItems(cfg.q), hasMore: false };
  },
  search: function (input) {
    const wd = String((input && (input.keyword || input.query)) || "").trim();
    if (!wd) return { items: [], hasMore: false };
    return { items: fetchSearchItems(wd), hasMore: false };
  },
  detail: function (input) {
    const vid = extractVideoId((input && (input.url || input.id)) || "");
    if (!vid) throw new Error("无效的 YouTube 视频 ID");
    let vd = {};
    try { vd = resolvePlayer(vid).detail || {}; } catch (e) {}
    return {
      id: vid,
      title: String(vd.title || ("YouTube " + vid)),
      cover: "https://i.ytimg.com/vi/" + vid + "/hqdefault.jpg",
      description: String(vd.shortDescription || vd.author || ""),
      episodes: [{ id: vid, title: "HD 默认线路", url: YT_ORIGIN + "/watch?v=" + vid }]
    };
  },
  playback: function (input) {
    const vid = extractVideoId((input && (input.id || input.episodeId || input.url)) || "");
    if (!vid) throw new Error("无效的 YouTube 视频 ID");
    const p = resolvePlayer(vid);
    return { url: p.url, type: p.type, headers: p.headers };
  },
  discoverMirrors: function () {
    return { items: [{ url: YT_ORIGIN, name: "YouTube 官方主站" }] };
  },
  probeLine: function () {
    const items = fetchSearchItems("4k nature");
    return { ok: items.length > 0, items: items.slice(0, 5) };
  }
};
    """.trimIndent()

    fun buildYouTubePlugin(opts: BuildOptions, ks: KeyStore): BuildResult {
        val origins = listOf("https://www.youtube.com")
        val mediaOrigins = listOf(
            "https://*.youtube.com",
            "https://*.googlevideo.com",
            "https://*.ytimg.com",
            "https://*.ggpht.com",
        )
        val imgHosts = listOf("https://i.ytimg.com", "https://yt3.ggpht.com", "https://www.youtube.com")
        val channels = listOf(
            Channel("trending", "热门趋势"),
            Channel("music", "音乐 MV"),
            Channel("gaming", "游戏"),
            Channel("movies", "影视预告"),
            Channel("news", "新闻资讯"),
            Channel("sports", "体育精选"),
        )
        val shortcuts = listOf(
            Shortcut("trending", "热门趋势", "flame"),
            Shortcut("music", "音乐 MV", "star"),
            Shortcut("gaming", "游戏", "layers"),
            Shortcut("movies", "影视预告", "film"),
        )
        val dispName = opts.customName.trim().ifEmpty { "YouTube (youtube.com)" }
        val netMode = if (opts.modeOverride.equals("browser", ignoreCase = true)) "browser" else "http"
        val code = buildYouTubeScript()

        val pkgJson = HghubxCrypto.buildSignedPackageJson(
            PackageSpec(
                id = "site.youtube.com",
                name = dispName,
                version = opts.version,
                author = opts.author,
                description = "YouTube InnerTube 专版插件（自动调用 iOS/Android InnerTube API 提取 HLS/MP4 直链并放行 googlevideo.com，内置 Ed25519 签名）",
                networkMode = netMode,
                origins = origins,
                mediaOrigins = mediaOrigins,
                imageHosts = imgHosts,
                imageReferer = "https://www.youtube.com/",
                imageUa = HttpClient.CHROME_UA,
                coverAspect = "landscape",
                channels = channels,
                shortcuts = shortcuts,
                capLines = false,
                code = code,
            ),
            ks
        )
        val share = HghubxCrypto.encodePrefixedShare("hghubx-src://", pkgJson)
        val log = "[专版直链适配] 识别为 YouTube，已生成 InnerTube iOS/Android 播放直链插件 + googlevideo.com 媒体放行\n" +
            "[签名完成] Ed25519 公钥: ${ks.pubB64} | 分类: ${channels.size} | 包体积: ${pkgJson.length} 字节\n"
        return BuildResult(
            SiteKind.HTML_VIDEO, "site.youtube.com", dispName, "https://www.youtube.com",
            "https://www.youtube.com/youtubei/v1/player", netMode, "landscape",
            0L, 1, channels.size, 200, pkgJson, share, log
        )
    }

    fun buildWebsitePlugin(opts: BuildOptions, ks: KeyStore): BuildResult {
        val rawUrl = opts.url.trim()
        if (rawUrl.length < 4) throw IllegalArgumentException("Invalid URL")
        val fullUrl = if (rawUrl.startsWith("http://") || rawUrl.startsWith("https://")) rawUrl else "https://$rawUrl"
        val origin = HghubxCrypto.normalizeHttpsOrigin(fullUrl)
        val host = HghubxCrypto.extractHost(fullUrl)
        val baseDom = HghubxCrypto.extractBaseDomain(host)

        if (isYouTubeHost(host)) return buildYouTubePlugin(opts, ks)

        val log = StringBuilder()
        log.append("目标网站: ").append(fullUrl).append(" (规范源域名: ").append(origin).append(")\n")

        val mirrorOrigins = ArrayList<String>()
        mirrorOrigins.add(origin)
        opts.backupUrlsCsv.split(',', ';', '\r', '\n', ' ').forEach { tok ->
            val t = tok.trim()
            if (t.length >= 4) {
                val mo = HghubxCrypto.normalizeHttpsOrigin(t)
                if (!mirrorOrigins.contains(mo)) mirrorOrigins.add(mo)
            }
        }

        val mac = probeMacCmsEndpoint(origin, fullUrl, opts.timeoutMs, opts.cancelFlag)
        if (mac != null) {
            log.append("[检测结果] 识别为 MacCMS JSON API: ").append(mac.apiUrl).append('\n')
            log.append("[实时探测] 延迟 ").append(mac.latencyMs).append("ms | 首页视频数 ").append(mac.itemCount)
                .append(" | 真实分类 ").append(mac.channels.size).append(" 个 | 封面 HTTP ").append(mac.coverHttp).append('\n')

            val id = sanitizeSourceId("maccms", host)
            val dispName = opts.customName.trim().ifEmpty { "$baseDom ($host)" }
            val apiSuffix = if (mac.apiUrl.startsWith(origin)) mac.apiUrl.substring(origin.length) else "/api.php/provide/vod/"
            val mirrorApis = mirrorOrigins.map { "$it$apiSuffix" }
            val code = buildMacCmsScript(origin, mac.apiUrl, mirrorOrigins, mirrorApis)

            val mediaList = ArrayList<String>()
            appendWildcardMediaIfValid(mediaList, origin)
            mac.streamOrigin?.let { appendWildcardMediaIfValid(mediaList, it) }
            mac.coverOrigin?.let { appendWildcardMediaIfValid(mediaList, it) }

            val imgHosts = mac.coverOrigin?.let { listOf(it) } ?: emptyList()
            val shortcuts = mac.channels.take(6).mapIndexed { idx, ch ->
                Shortcut(ch.id, ch.label, SHORTCUT_ICONS[idx % SHORTCUT_ICONS.size])
            }
            val netMode = if (opts.modeOverride.equals("browser", ignoreCase = true)) "browser" else "http"
            val aspect = if (inferPortraitFromChannels(mac.channels, dispName)) "portrait" else "landscape"

            val pkgJson = HghubxCrypto.buildSignedPackageJson(
                PackageSpec(
                    id = id,
                    name = dispName,
                    version = opts.version,
                    author = opts.author,
                    description = "由 HGhubX Android Studio 自动探测 MacCMS JSON 接口生成，已内置防 403 请求头、真实分类与 Ed25519 签名",
                    networkMode = netMode,
                    origins = mirrorOrigins,
                    mediaOrigins = mediaList,
                    imageHosts = imgHosts,
                    coverAspect = aspect,
                    channels = mac.channels,
                    shortcuts = shortcuts,
                    capLines = mirrorOrigins.size > 1,
                    code = code,
                ),
                ks
            )
            val share = HghubxCrypto.encodePrefixedShare("hghubx-src://", pkgJson)
            log.append("[签名完成] Ed25519 公钥: ").append(ks.pubB64).append(" | 包体积: ").append(pkgJson.length).append(" 字节\n")
            return BuildResult(
                SiteKind.MACCMS_JSON, id, dispName, origin, mac.apiUrl, netMode, aspect,
                mac.latencyMs, mac.itemCount, mac.channels.size, mac.coverHttp, pkgJson, share, log.toString()
            )
        }

        log.append("[检测结果] 非标准 MacCMS 接口，切换为 HTML 影视站点自动嗅探与脚本生成模式...\n")
        var htmlStatus = 0
        var latencyMs = 0L
        var cfDetected = false
        var pageTitle: String? = null
        var navPair: Pair<List<Channel>, List<String>>? = null

        try {
            val res = HttpClient.fetch(fullUrl, accept = "text/html,application/xhtml+xml,*/*;q=0.8", timeoutMs = opts.timeoutMs, maxBodyBytes = 1024 * 1024)
            htmlStatus = res.status
            latencyMs = res.latencyMs
            cfDetected = isCloudflareOrBlocked(res.status, res.body)
            if (!cfDetected && res.status in 200..399) {
                pageTitle = extractHtmlTitle(res.body)
                navPair = extractHtmlNavAndImages(res.body, origin)
            }
            val navCnt = navPair?.first?.size ?: 0
            val imgCnt = navPair?.second?.size ?: 0
            log.append("[网页探测] HTTP $htmlStatus | 延迟 ${latencyMs}ms | 提取导航分类 $navCnt 个 | 封面域名 $imgCnt 个 | WAF/CF: ${if (cfDetected) "是" else "否"}\n")
        } catch (e: Exception) {
            log.append("[网页探测] 直连异常 (${e::class.simpleName ?: "Error"})，仍将生成可配置线路插件模板\n")
        }

        val netMode = when {
            opts.modeOverride.equals("browser", ignoreCase = true) -> "browser"
            opts.modeOverride.equals("http", ignoreCase = true) -> "http"
            cfDetected -> "browser"
            else -> "http"
        }
        val id = sanitizeSourceId("site", host)
        val dispName = opts.customName.trim().ifEmpty { pageTitle?.let { "$it ($host)" } ?: "$baseDom ($host)" }
        val code = buildHtmlSiteScript(origin, mirrorOrigins)
        val channels = navPair?.first?.takeIf { it.size >= 2 } ?: listOf(Channel("latest", "最新更新"), Channel("hot", "热门推荐"))
        val shortcuts = channels.take(6).mapIndexed { idx, ch -> Shortcut(ch.id, ch.label, SHORTCUT_ICONS[idx % SHORTCUT_ICONS.size]) }

        val mediaList = ArrayList<String>()
        appendWildcardMediaIfValid(mediaList, origin)
        val imgHosts = (navPair?.second ?: listOf(origin)).also { hosts ->
            hosts.forEach { appendWildcardMediaIfValid(mediaList, it) }
        }
        val aspect = if (inferPortraitFromChannels(channels, dispName)) "portrait" else "landscape"

        val pkgJson = HghubxCrypto.buildSignedPackageJson(
            PackageSpec(
                id = id,
                name = dispName,
                version = opts.version,
                author = opts.author,
                description = "由 HGhubX Android Studio 自动生成网页解析插件（内置导航分类、防盗链 Referer、Chrome UA、多线路与 Ed25519 签名）",
                networkMode = netMode,
                origins = mirrorOrigins,
                mediaOrigins = mediaList,
                imageHosts = imgHosts,
                imageReferer = "$origin/",
                imageUa = HttpClient.CHROME_UA,
                coverAspect = aspect,
                channels = channels,
                shortcuts = shortcuts,
                capLines = mirrorOrigins.size > 1,
                code = code,
            ),
            ks
        )
        val share = HghubxCrypto.encodePrefixedShare("hghubx-src://", pkgJson)
        log.append("[签名完成] Ed25519 公钥: ${ks.pubB64} | 模式: $netMode | 分类: ${channels.size} | 包体积: ${pkgJson.length} 字节\n")
        return BuildResult(
            SiteKind.HTML_VIDEO, id, dispName, origin, fullUrl, netMode, aspect,
            latencyMs, if (htmlStatus in 200..399) 1 else 0, channels.size, htmlStatus, pkgJson, share, log.toString()
        )
    }
}
