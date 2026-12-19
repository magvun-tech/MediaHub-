package ru.proektor.mediahub.torrentplugin

import android.content.Context
import fi.iki.elonen.NanoHTTPD
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.URLDecoder

class TorrentWebServer(
    context: Context,
    port: Int,
    private val pin: String,
    private val engine: TorrentEngine
) : NanoHTTPD(port) {

    private val appContext = context.applicationContext
    private val linkDownloader = TorrentLinkDownloader()
    private val alternatives = TorrentAlternativeFinder(engine)

    init {
        alternatives.start()
    }

    override fun stop() {
        runCatching { alternatives.stop() }
        super.stop()
    }

    @Volatile
    private var host: String? = null

    @Volatile
    private var hostAt = 0L

    fun invalidateHost() {
        host = null
        hostAt = 0L
    }

    val lanUrl: String
        get() {
            val now = System.currentTimeMillis()
            val current = host?.takeIf { now - hostAt < HOST_CACHE_MS }
                ?: (NetworkUtils.localIpv4(appContext) ?: "127.0.0.1").also {
                    host = it
                    hostAt = now
                }
            return "http://$current:$listeningPort"
        }

    val localUrl: String
        get() = "http://127.0.0.1:$listeningPort"

    override fun serve(session: IHTTPSession): Response {
        val path = session.uri
        val authorized = session.parameters["pin"]?.firstOrNull() == pin ||
            session.headers["x-pin"] == pin

        if (path == "/" && session.method == Method.GET) {
            return if (authorized) html(mainPage()) else html(loginPage())
        }

        if (!authorized) {
            return json(Response.Status.UNAUTHORIZED, JSONObject().put("error", "Неверный PIN").toString())
        }

        if (TorrentStreamExperiment.ENABLED &&
            path == TorrentStreamExperiment.PATH &&
            (session.method == Method.GET || session.method == Method.HEAD)
        ) {
            return TorrentStreamExperiment.serve(engine, session)
        }

        return try {
            val form = if (session.method == Method.POST) {
                formParameters(session)
            } else {
                emptyMap()
            }
            when {
                path == "/api/status" && session.method == Method.GET -> {
                    val data = JSONObject(engine.statusJson(includeFiles = true))
                    alternatives.decorateStatus(data)
                    data.put("webUrl", lanUrl)
                    data.put("localUrl", localUrl)
                    data.put("stream", TorrentStreamExperiment.ENABLED)
                    data.put("pin", pin)
                    json(Response.Status.OK, data.toString())
                }

                path == "/api/alternatives" && session.method == Method.GET -> {
                    val hash = parameter(session, emptyMap(), "hash")
                    val refresh = session.parameters["refresh"]?.firstOrNull() == "1"
                    val result = alternatives.find(hash, refresh)
                    json(Response.Status.OK, result.toString())
                }

                path == "/api/replace" && session.method == Method.POST -> {
                    val hash = parameter(session, form, "hash")
                    val candidateHash = parameter(session, form, "candidate")
                    if (!INFO_HASH.matches(candidateHash)) {
                        throw IllegalArgumentException("Неверный hash варианта")
                    }
                    val candidate = alternatives.cachedCandidate(hash, candidateHash)
                        ?: throw IllegalArgumentException("Вариант устарел, найдите зеркала заново")
                    val newHash = engine.replaceWith(hash, candidate.magnet())
                    alternatives.forget(hash)
                    json(
                        Response.Status.OK,
                        JSONObject().put("ok", true).put("hash", newHash).toString()
                    )
                }

                path == "/api/add" && session.method == Method.POST -> {
                    val text = parameter(session, form, "text").ifBlank {
                        parameter(session, form, "magnet")
                    }
                    val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
                    if (lines.isEmpty()) {
                        json(Response.Status.BAD_REQUEST, error("Введите magnet-ссылку или ссылку на .torrent"))
                    } else {
                        val hashes = ArrayList<String>()
                        val errors = ArrayList<String>()
                        lines.forEach { line ->
                            runCatching { addLine(line) }
                                .onSuccess { hashes += it }
                                .onFailure { errors += "${shorten(line)}: ${it.message ?: "ошибка"}" }
                        }
                        val status = if (hashes.isEmpty()) {
                            Response.Status.BAD_REQUEST
                        } else {
                            Response.Status.OK
                        }
                        json(
                            status,
                            JSONObject()
                                .put("ok", errors.isEmpty())
                                .put("hash", hashes.firstOrNull())
                                .put("hashes", JSONArray(hashes))
                                .put("errors", JSONArray(errors))
                                .toString()
                        )
                    }
                }

                path == "/api/add-file" && session.method == Method.PUT -> {
                    val files = HashMap<String, String>()
                    session.parseBody(files)
                    val uploaded = files["content"]?.takeIf { it.isNotBlank() }?.let(::File)
                    when {
                        uploaded == null || !uploaded.isFile || uploaded.length() == 0L ->
                            json(Response.Status.BAD_REQUEST, error("Файл не получен"))

                        uploaded.length() > MAX_TORRENT_SIZE ->
                            json(Response.Status.BAD_REQUEST, error("Файл больше 32 МБ"))

                        else -> {
                            val name = session.parameters["name"]?.firstOrNull().orEmpty()
                            val hash = engine.addTorrentFile(uploaded.readBytes(), name)
                            json(
                                Response.Status.OK,
                                JSONObject().put("ok", true).put("hash", hash).toString()
                            )
                        }
                    }
                }

                path == "/api/files" && session.method == Method.POST -> {
                    val hash = parameter(session, form, "hash")
                    val indexes = parameter(session, form, "indexes")
                        .split(',')
                        .mapNotNull { it.trim().toIntOrNull() }
                        .toSet()
                    val start = parameter(session, form, "start") == "1"
                    engine.selectFiles(hash, indexes, start)
                    json(Response.Status.OK, JSONObject().put("ok", true).toString())
                }

                path == "/api/action" && session.method == Method.POST -> {
                    val hash = parameter(session, form, "hash")
                    val action = parameter(session, form, "action")
                    when (action) {
                        "pause" -> engine.pause(hash)
                        "resume" -> engine.resume(hash)
                        "remove" -> engine.remove(hash)
                        "delete-files" -> engine.deleteFiles(hash)
                        "delete-all" -> engine.deleteAll(hash)
                        else -> return json(
                            Response.Status.BAD_REQUEST,
                            error("Неизвестное действие")
                        )
                    }
                    json(Response.Status.OK, JSONObject().put("ok", true).toString())
                }

                else -> json(Response.Status.NOT_FOUND, error("Не найдено"))
            }
        } catch (throwable: Throwable) {
            val status = if (throwable is IllegalArgumentException) {
                Response.Status.BAD_REQUEST
            } else {
                Response.Status.INTERNAL_ERROR
            }
            json(status, error(throwable.message ?: "Ошибка"))
        }
    }

    private fun addLine(value: String): String = when {
        value.startsWith("magnet:", ignoreCase = true) -> engine.add(value)
        INFO_HASH.matches(value) -> engine.add(value)
        value.startsWith("http://", ignoreCase = true) ||
            value.startsWith("https://", ignoreCase = true) -> {
            val data = linkDownloader.fetch(value)
            engine.addTorrentFile(data, linkDownloader.fileName(value))
        }

        else -> throw IllegalArgumentException("Не понял строку")
    }

    private fun shorten(value: String): String =
        if (value.length <= 60) value else value.take(57) + "…"

    private fun formParameters(session: IHTTPSession): Map<String, String> {
        val files = HashMap<String, String>()
        runCatching { session.parseBody(files) }
        val body = files["postData"].orEmpty()
        if (body.isBlank()) return emptyMap()
        return body.split('&').mapNotNull { pair ->
            val parts = pair.split('=', limit = 2)
            if (parts.size == 2) decode(parts[0]) to decode(parts[1]) else null
        }.toMap()
    }

    private fun parameter(session: IHTTPSession, form: Map<String, String>, name: String): String {
        val value = form[name]
        if (!value.isNullOrEmpty()) return value
        return session.parameters[name]?.firstOrNull().orEmpty()
    }

    private fun decode(value: String): String =
        runCatching { URLDecoder.decode(value, "UTF-8") }.getOrDefault(value)

    private fun html(text: String): Response =
        NanoHTTPD.newFixedLengthResponse(
            Response.Status.OK,
            "text/html; charset=utf-8",
            text
        ).apply {
            addHeader("Cache-Control", "no-store")
            addHeader("X-Content-Type-Options", "nosniff")
        }

    private fun json(status: Response.Status, text: String): Response =
        NanoHTTPD.newFixedLengthResponse(status, "application/json; charset=utf-8", text).apply {
            addHeader("Cache-Control", "no-store")
            addHeader("X-Content-Type-Options", "nosniff")
        }

    private fun error(message: String): String =
        JSONObject().put("error", message).toString()

    private fun loginPage(): String = """
<!doctype html>
<html lang="ru">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<title>MediaHub Torrent</title>
<style>
body{margin:0;background:#0e1116;color:#f2f5f9;font:16px sans-serif;display:flex;min-height:100vh;align-items:center;justify-content:center}
form{background:#171c23;padding:28px;border-radius:14px;width:min(92vw,360px)}
h1{font-size:22px;margin:0 0 18px}
input,button{box-sizing:border-box;width:100%;font:inherit;padding:12px;border-radius:8px}
input{background:#0e1116;color:#fff;border:1px solid #2b3442;margin-bottom:12px}
button{background:#5aa9ff;color:#07111f;border:0;font-weight:700}
p{color:#9aa4b2;font-size:14px;margin:0 0 16px}
</style>
</head>
<body>
<form method="get" action="/">
<h1>MediaHub Torrent</h1>
<p>Введите PIN из приложения на проекторе.</p>
<input name="pin" inputmode="numeric" autocomplete="one-time-code" placeholder="PIN" autofocus>
<button>Открыть</button>
</form>
</body>
</html>
""".trimIndent()

    private fun mainPage(): String = """
<!doctype html>
<html lang="ru">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<title>MediaHub Torrent</title>
<style>
*{box-sizing:border-box}
body{margin:0;background:#0e1116;color:#f2f5f9;font:16px sans-serif;padding:18px}
header{max-width:860px;margin:0 auto 18px;display:flex;align-items:center;justify-content:space-between;gap:12px}
h1{font-size:22px;margin:0}
#state{color:#9aa4b2;font-size:14px}
main{max-width:860px;margin:0 auto}
#drop{background:#171c23;border:1px dashed #2b3442;border-radius:14px;padding:14px;margin-bottom:12px}
#drop.dragover{border-color:#5aa9ff;background:#1b2432}
textarea,input,button{font:inherit;border-radius:10px}
textarea{box-sizing:border-box;display:block;width:100%;min-height:86px;resize:vertical;padding:13px;background:#0e1116;color:#fff;border:1px solid #2b3442}
.row{display:flex;gap:10px;flex-wrap:wrap;margin-top:10px}
.row button{flex:1}
label.picker{position:relative;flex:1;display:flex;align-items:center;justify-content:center;padding:13px 18px;border-radius:10px;background:#232b36;color:#f2f5f9;font-weight:700;cursor:pointer}
label.picker input{position:absolute;inset:0;opacity:0;width:100%;height:100%;cursor:pointer}
.hint{color:#9aa4b2;font-size:13px;line-height:1.45;margin:10px 0 0}
button{padding:13px 18px;background:#5aa9ff;color:#07111f;border:0;font-weight:700;cursor:pointer}
button:disabled{opacity:.6;cursor:default}
button.secondary{background:#232b36;color:#f2f5f9}
#meta{color:#9aa4b2;font-size:14px;line-height:1.5;margin-bottom:18px;word-break:break-all}
#notice{color:#8fe39a;margin-bottom:12px;white-space:pre-wrap}
#error{color:#ff7a7a;margin-bottom:12px;white-space:pre-wrap}
.card{background:#171c23;border-radius:14px;padding:16px;margin-bottom:12px}
.title{font-weight:700;margin-bottom:6px;word-break:break-word}
.meta{color:#9aa4b2;font-size:14px;line-height:1.55}
.warn{color:#ffb86b;font-size:13px;line-height:1.45;margin-top:6px}
.bar{height:8px;background:#0e1116;border-radius:8px;margin:10px 0;overflow:hidden}
.bar span{display:block;height:100%;background:#5aa9ff;width:0}
.actions{display:flex;gap:8px;flex-wrap:wrap;margin-top:10px}
.actions button{padding:9px 12px;font-size:14px}
.files{display:none;border-top:1px solid #232b36;margin-top:10px;padding-top:10px}
.files.open{display:block}
.file{display:flex;align-items:center;gap:8px;padding:6px 0;font-size:14px}
.file input{width:18px;height:18px;flex:none;accent-color:#5aa9ff}
.file .fname{flex:1;min-width:0;overflow-wrap:anywhere}
.file .fsize{color:#9aa4b2;white-space:nowrap;font-size:13px}
.file .fprogress{width:54px;height:5px;background:#0e1116;border-radius:4px;overflow:hidden;flex:none}
.file .fprogress span{display:block;height:100%;background:#5aa9ff;width:0}
.file-tools{display:flex;gap:8px;flex-wrap:wrap;align-items:center;margin:8px 0}
.file-tools button{padding:8px 12px;font-size:14px}
.file-tools .selected{color:#9aa4b2;font-size:13px}
.alts{display:none;border-top:1px solid #232b36;margin-top:10px;padding-top:10px}
.alts.open{display:block}
.alts-title{color:#9aa4b2;font-size:13px;margin-bottom:6px}
.alt{display:flex;align-items:center;gap:8px;padding:7px 0;font-size:14px;border-bottom:1px solid #1c232c}
.alt:last-child{border-bottom:0}
.alt .aname{flex:1;min-width:0;overflow-wrap:anywhere}
.alt .ameta{color:#9aa4b2;font-size:12px;white-space:nowrap}
.alt button{padding:7px 10px;font-size:13px}
</style>
</head>
<body>
<header>
<h1>MediaHub Torrent</h1>
<span id="state">подключение…</span>
</header>
<main>
<section id="drop">
<textarea id="text" autocomplete="off" placeholder="magnet:?xt=urn:btih:… , ссылка на .torrent или info hash&#10;Можно несколько строк — добавятся по очереди"></textarea>
<div class="row">
<button id="add">Добавить</button>
<label class="picker">Выбрать .torrent<input id="file" type="file" accept=".torrent,application/x-bittorrent" multiple></label>
</div>
<p class="hint">Файл из Telegram: ⋮ → «Скачать» → «Выбрать .torrent» → Загрузки. Можно перетащить файл в это окно или вставить из буфера. Новый торрент сначала встаёт на паузу: выбери файлы и запусти скачивание.</p>
</section>
<div id="notice"></div>
<div id="error"></div>
<div id="meta"></div>
<div id="list"></div>
</main>
<script>
const pin = "__PIN__";
const list = document.getElementById("list");
const error = document.getElementById("error");
const notice = document.getElementById("notice");
const meta = document.getElementById("meta");
const state = document.getElementById("state");
const drop = document.getElementById("drop");
const textInput = document.getElementById("text");
const fileInput = document.getElementById("file");

const cards = new Map();
const expanded = new Set();
const autoExpanded = new Set();
const drafts = new Map();
const itemsByHash = new Map();
const searchingAlts = new Set();
let panelHistory = false;

function syncPanelHistory() {
  const open = expanded.size > 0;
  if (open && !panelHistory) {
    history.pushState({filesOpen: true}, "");
    panelHistory = true;
  } else if (!open && panelHistory) {
    panelHistory = false;
    if (history.state && history.state.filesOpen) history.back();
  }
}

function text(tag, cls, value) {
  const el = document.createElement(tag);
  if (cls) el.className = cls;
  el.textContent = value == null ? "" : String(value);
  return el;
}

function button(label, secondary) {
  const el = document.createElement("button");
  if (secondary) el.className = "secondary";
  el.textContent = label;
  return el;
}

function formatBytes(value) {
  const n = Number(value) || 0;
  if (n <= 0) return "0 МБ";
  if (n < 1024 * 1024) return Math.max(1, Math.round(n / 1024)) + " КБ";
  const mb = n / (1024 * 1024);
  return mb >= 1024 ? (mb / 1024).toFixed(1) + " ГБ" : Math.round(mb) + " МБ";
}

function formatRate(value) {
  const n = Number(value) || 0;
  if (n <= 0) return "";
  const mb = n / (1024 * 1024);
  return mb >= 1 ? mb.toFixed(1) + " МБ/с" : Math.round(n / 1024) + " КБ/с";
}

function fileProgressText(file, percent) {
  const done = Number(file.done) || 0;
  const parts = [];
  if (percent >= 100) parts.push("готово");
  else if (percent > 0) parts.push(Math.round(percent) + "%");
  parts.push((done > 0 ? formatBytes(done) + " / " : "") + formatBytes(file.size));
  return parts.join(" · ");
}

function stateLabel(item) {
  if (item.error) return "Ошибка: " + item.error;
  if (item.detached) return "Файлы удалены";
  if (!item.metadata) return "Получение метаданных";
  if (item.awaitingSelection) return "Выберите файлы";
  if (item.finished) return "Готово";
  if (item.state === "paused") return "Пауза";
  if (item.state === "checking_files" || item.state === "checking_resume_data") return "Проверка файлов";
  if (item.state === "downloading_metadata") return "Метаданные";
  if (item.state === "seeding") return "Раздача";
  if (item.state === "finished") return "Готово";
  return "Скачивание";
}

function wantsStart(item) {
  return item.detached || item.finished || item.state === "paused" || item.awaitingSelection;
}

async function post(url, body) {
  const response = await fetch(url + (url.includes("?") ? "&" : "?") + "pin=" + encodeURIComponent(pin), {
    method: "POST",
    headers: {"Content-Type": "application/x-www-form-urlencoded"},
    body: body
  });
  const data = await response.json().catch(() => ({}));
  if (!response.ok) throw new Error(data.error || ("HTTP " + response.status));
  return data;
}

async function action(hash, name) {
  try {
    notice.textContent = "";
    await post("/api/action", "hash=" + encodeURIComponent(hash) + "&action=" + encodeURIComponent(name));
    await refresh();
  } catch (e) {
    error.textContent = e.message;
  }
}

function report(data, fallback) {
  const errors = (data && data.errors) || [];
  if (fallback) errors.unshift(fallback);
  const added = ((data && data.hashes) || []).length;
  error.textContent = errors.join("\n");
  notice.textContent = added ? "Добавлено: " + added : "";
}

async function submitText() {
  const value = textInput.value.trim();
  if (!value) return;
  notice.textContent = "";
  error.textContent = "";
  try {
    const response = await fetch("/api/add?pin=" + encodeURIComponent(pin), {
      method: "POST",
      headers: {"Content-Type": "application/x-www-form-urlencoded"},
      body: "text=" + encodeURIComponent(value)
    });
    const data = await response.json().catch(() => ({}));
    report(data, response.ok ? "" : (data.error || ("HTTP " + response.status)));
    if (response.ok) textInput.value = "";
    await refresh();
  } catch (e) {
    error.textContent = e.message;
  }
}

async function uploadFiles(files) {
  const items = Array.from(files || []).filter(item => item && item.size > 0);
  if (!items.length) return;
  notice.textContent = "";
  error.textContent = "";
  const failed = [];
  let added = 0;
  for (const item of items) {
    try {
      const response = await fetch("/api/add-file?pin=" + encodeURIComponent(pin) + "&name=" + encodeURIComponent(item.name), {
        method: "PUT",
        headers: {"Content-Type": "application/octet-stream"},
        body: await item.arrayBuffer()
      });
      const data = await response.json().catch(() => ({}));
      if (!response.ok) throw new Error(data.error || ("HTTP " + response.status));
      added += 1;
    } catch (e) {
      failed.push(item.name + ": " + e.message);
    }
  }
  error.textContent = failed.join("\n");
  notice.textContent = added ? "Добавлено: " + added : "";
  await refresh();
}

function draftFor(item) {
  let draft = drafts.get(item.hash);
  if (!draft) {
    draft = new Set(item.files.filter(file => file.wanted).map(file => file.index));
    drafts.set(item.hash, draft);
  }
  return draft;
}

function updateSelection(card, item) {
  const draft = draftFor(item);
  const selected = item.files.filter(file => draft.has(file.index));
  const size = selected.reduce((sum, file) => sum + (Number(file.size) || 0), 0);
  const save = card.filesBox.querySelector("[data-role=save]");
  if (save) save.disabled = selected.length === 0;
  const info = card.filesBox.querySelector(".selected");
  if (info) {
    info.textContent = "Выбрано: " + selected.length + " из " + item.files.length +
      (size > 0 ? " · " + formatBytes(size) : "");
  }
}

function renderFiles(card, item) {
  const draft = draftFor(item);
  card.filesBox.textContent = "";

  const rows = document.createElement("div");
  item.files.forEach(file => {
    const row = document.createElement("label");
    row.className = "file";
    const check = document.createElement("input");
    check.type = "checkbox";
    check.checked = draft.has(file.index);
    check.onchange = () => {
      if (check.checked) draft.add(file.index); else draft.delete(file.index);
      updateSelection(card, item);
    };
    const percent = Math.max(0, Math.min(100, (Number(file.progress) || 0) * 100));
    const bar = document.createElement("span");
    bar.className = "fprogress";
    const fill = document.createElement("span");
    fill.style.width = percent.toFixed(1) + "%";
    bar.appendChild(fill);
    row.dataset.fileIndex = file.index;
    row.appendChild(check);
    row.appendChild(text("span", "fname", file.path));
    row.appendChild(bar);
    row.appendChild(text("span", "fsize", fileProgressText(file, percent)));
    rows.appendChild(row);
  });

  const tools = document.createElement("div");
  tools.className = "file-tools";
  const all = button("Все", true);
  all.onclick = () => {
    draft.clear();
    item.files.forEach(file => draft.add(file.index));
    card.filesBox.querySelectorAll("input[type=checkbox]").forEach(box => { box.checked = true; });
    updateSelection(card, item);
  };
  const none = button("Ничего", true);
  none.onclick = () => {
    draft.clear();
    card.filesBox.querySelectorAll("input[type=checkbox]").forEach(box => { box.checked = false; });
    updateSelection(card, item);
  };
  const save = button("Скачать выбранные", false);
  save.dataset.role = "save";
  save.onclick = () => saveSelection(item.hash);
  const info = text("span", "selected", "");
  tools.appendChild(all);
  tools.appendChild(none);
  tools.appendChild(save);
  tools.appendChild(info);

  card.filesBox.appendChild(tools);
  card.filesBox.appendChild(rows);
  updateSelection(card, item);
}

function updateFileProgress(card, item) {
  item.files.forEach(file => {
    const row = card.filesBox.querySelector('[data-file-index="' + file.index + '"]');
    if (!row) return;
    const percent = Math.max(0, Math.min(100, (Number(file.progress) || 0) * 100));
    const fill = row.querySelector(".fprogress span");
    if (fill) fill.style.width = percent.toFixed(1) + "%";
    const label = row.querySelector(".fsize");
    if (label) label.textContent = fileProgressText(file, percent);
  });
}

async function saveSelection(hash) {
  const item = itemsByHash.get(hash);
  const draft = drafts.get(hash);
  if (!item || !draft || !draft.size) {
    error.textContent = "Выбери хотя бы один файл";
    return;
  }
  notice.textContent = "";
  error.textContent = "";
  try {
    const indexes = Array.from(draft).sort((a, b) => a - b).join(",");
    await post("/api/files", "hash=" + encodeURIComponent(hash) +
      "&indexes=" + encodeURIComponent(indexes) + "&start=1");
    expanded.add(hash);
    drafts.delete(hash);
    await refresh();
  } catch (e) {
    error.textContent = e.message;
  }
}

function createCard(hash) {
  const el = document.createElement("div");
  el.className = "card";
  el.dataset.hash = hash;
  const title = text("div", "title", "");
  const metaLine = text("div", "meta", "");
  const hint = text("div", "warn", "");
  hint.style.display = "none";
  const bar = document.createElement("div");
  bar.className = "bar";
  const fill = document.createElement("span");
  bar.appendChild(fill);
  const filesBox = document.createElement("div");
  filesBox.className = "files";
  const altsBox = document.createElement("div");
  altsBox.className = "alts";
  const actions = document.createElement("div");
  actions.className = "actions";

  const pause = button("Пауза", true);
  const faster = button("Найти быстрее", true);
  const files = button("Файлы", true);
  const remove = button("Убрать", true);
  const deleteFiles = button("Удалить файлы", true);
  const deleteAll = button("Удалить торрент и файлы", true);

  const card = {el, title, metaLine, hint, fill, filesBox, altsBox, pause, faster, files, remove, deleteFiles, deleteAll, filesSignature: "", altsSignature: ""};

  pause.onclick = () => {
    const item = itemsByHash.get(hash);
    if (item) action(hash, wantsStart(item) ? "resume" : "pause");
  };
  faster.onclick = () => searchAlternatives(hash);
  files.onclick = () => {
    if (expanded.has(hash)) expanded.delete(hash); else expanded.add(hash);
    const item = itemsByHash.get(hash);
    if (item) updateCard(card, item);
  };
  remove.onclick = () => {
    if (confirm("Убрать торрент из списка? Файлы останутся на диске.")) {
      action(hash, "remove");
    }
  };
  deleteFiles.onclick = () => {
    if (confirm("Удалить файлы с диска? Торрент останется в списке, файлы можно скачать снова.")) {
      action(hash, "delete-files");
    }
  };
  deleteAll.onclick = () => {
    if (confirm("Удалить торрент и файлы с диска? Отменить нельзя.")) {
      action(hash, "delete-all");
    }
  };

  actions.appendChild(pause);
  actions.appendChild(faster);
  actions.appendChild(files);
  actions.appendChild(remove);
  actions.appendChild(deleteFiles);
  actions.appendChild(deleteAll);
  el.appendChild(title);
  el.appendChild(metaLine);
  el.appendChild(hint);
  el.appendChild(bar);
  el.appendChild(altsBox);
  el.appendChild(filesBox);
  el.appendChild(actions);
  return card;
}

function renderAlternatives(card, item) {
  const hidden = item.finished || item.detached;
  const searching = !hidden && (searchingAlts.has(item.hash) || item.alternativesSearching);
  const candidates = hidden ? [] : (Array.isArray(item.alternatives) ? item.alternatives : []);
  const signature = (searching ? "1" : "0") + "|" + candidates.map(candidate =>
    [candidate.hash, candidate.seeders, candidate.size, candidate.source].join(":")
  ).join("|");
  if (card.altsSignature === signature) return;
  card.altsSignature = signature;
  if (!searching && !candidates.length) {
    card.altsBox.classList.remove("open");
    card.altsBox.textContent = "";
    return;
  }
  card.altsBox.textContent = "";
  card.altsBox.classList.add("open");
  card.altsBox.appendChild(text("div", "alts-title", searching ? "Ищу зеркала…" : "Есть быстрее: " + candidates.length));
  if (searching) return;
  candidates.slice(0, 4).forEach(candidate => {
    const row = document.createElement("div");
    row.className = "alt";
    row.appendChild(text("span", "aname", candidate.name || candidate.hash));
    const meta = [
      (Number(candidate.seeders) || 0) + " сидов",
      formatBytes(candidate.size),
      candidate.source
    ].filter(Boolean).join(" · ");
    row.appendChild(text("span", "ameta", meta));
    const take = button("Скачать", false);
    take.onclick = () => replaceWithAlternative(item, candidate);
    row.appendChild(take);
    card.altsBox.appendChild(row);
  });
}

async function replaceWithAlternative(item, candidate) {
  if (!confirm("Удалить текущую загрузку и скачать этот вариант?\n\n" + (candidate.name || candidate.hash))) return;
  notice.textContent = "";
  error.textContent = "";
  try {
    await post("/api/replace", "hash=" + encodeURIComponent(item.hash) + "&candidate=" + encodeURIComponent(candidate.hash));
    notice.textContent = "Загрузка заменена: " + (candidate.name || candidate.hash);
    await refresh();
  } catch (e) {
    error.textContent = e.message;
  }
}

async function searchAlternatives(hash) {
  if (searchingAlts.has(hash)) return;
  searchingAlts.add(hash);
  const current = itemsByHash.get(hash);
  if (current && cards.has(hash)) renderAlternatives(cards.get(hash), current);
  notice.textContent = "";
  error.textContent = "";
  try {
    const response = await fetch("/api/alternatives?pin=" + encodeURIComponent(pin) + "&hash=" + encodeURIComponent(hash) + "&refresh=1");
    const data = await response.json().catch(() => ({}));
    if (!response.ok) throw new Error(data.error || ("HTTP " + response.status));
    const found = Array.isArray(data.candidates) ? data.candidates.length : 0;
    if (found > 0) {
      notice.textContent = "Найдено вариантов: " + found;
    } else {
      const errors = (data.sources || []).filter(source => source.error).map(source => source.source + ": " + source.error);
      notice.textContent = "Зеркала не найдены" + (errors.length ? " (" + errors.join("; ") + ")" : "");
    }
    await refresh();
  } catch (e) {
    error.textContent = e.message;
  } finally {
    searchingAlts.delete(hash);
    const item = itemsByHash.get(hash);
    if (item && cards.has(hash)) renderAlternatives(cards.get(hash), item);
  }
}

function updateCard(card, item) {
  card.el.dataset.hash = item.hash;
  card.title.textContent = item.name || item.hash;

  const percent = Math.max(0, Math.min(100, (Number(item.progress) || 0) * 100));
  const wantedSize = Number(item.wantedSize) || 0;
  const sizeText = wantedSize > 0
    ? formatBytes(item.done) + " из " + formatBytes(wantedSize)
    : formatBytes(item.size);
  const fileText = item.filesCount
    ? (Number(item.wantedFiles) || 0) + " / " + item.filesCount + " файлов"
    : "";
  card.metaLine.textContent = [
    stateLabel(item),
    percent.toFixed(1) + "%",
    sizeText,
    fileText,
    formatRate(item.downloadRate),
    !item.finished && !item.detached && item.metadata
      ? "сиды " + (Number(item.seeds) || 0) + " · пиры " + (Number(item.peers) || 0)
      : ""
  ].filter(Boolean).join(" · ");

  if (!item.metadata) {
    card.hint.textContent = "Получение метаданных. Список файлов появится, когда найдутся пиры.";
    card.hint.style.display = "block";
  } else if (item.awaitingSelection) {
    card.hint.textContent = "Скачивание не начато. Отметь нужные файлы и нажми «Скачать выбранные».";
    card.hint.style.display = "block";
  } else {
    card.hint.style.display = "none";
  }

  card.fill.style.width = percent.toFixed(1) + "%";

  card.pause.style.display = item.finished ? "none" : "";
  card.pause.textContent = item.detached
    ? "Скачать снова"
    : (item.awaitingSelection && item.metadata
      ? "Скачать все"
      : (item.state === "paused" ? "Продолжить" : "Пауза"));

  card.faster.style.display = item.metadata && !item.finished && !item.detached && !item.awaitingSelection ? "" : "none";
  card.remove.style.display = item.detached || item.finished ? "" : "none";
  card.deleteFiles.style.display = !item.detached && (item.filesCount || 0) > 0 ? "" : "none";

  renderAlternatives(card, item);

  const canSelect = item.metadata && item.files && item.files.length;
  if (!canSelect) {
    expanded.delete(item.hash);
    card.files.style.display = "none";
    card.filesBox.classList.remove("open");
    card.filesSignature = "";
    syncPanelHistory();
    return;
  }

  if (item.awaitingSelection && !autoExpanded.has(item.hash)) {
    autoExpanded.add(item.hash);
    expanded.add(item.hash);
  } else if (!item.awaitingSelection) {
    autoExpanded.delete(item.hash);
  }
  card.files.style.display = "";
  card.files.textContent = item.awaitingSelection ? "Выбрать файлы" : "Файлы: " + item.files.length;
  const open = expanded.has(item.hash);
  card.filesBox.classList.toggle("open", open);
  syncPanelHistory();
  if (!open) {
    card.filesSignature = "";
    return;
  }

  const signature = item.files.map(file =>
    file.index + ":" + file.size + ":" + (file.wanted ? "1" : "0")
  ).join("|");
  if (card.filesSignature !== signature) {
    card.filesSignature = signature;
    renderFiles(card, item);
  } else {
    updateFileProgress(card, item);
  }
}

function render(data) {
  const items = data.torrents || [];
  const downloadRate = items.reduce((sum, item) => sum + (Number(item.downloadRate) || 0), 0);
  const peers = items.reduce((sum, item) => sum + (Number(item.peers) || 0), 0);

  meta.textContent = "";
  const free = Number(data.freeSpace) || 0;
  const total = Number(data.totalSpace) || 0;
  if (free > 0) {
    meta.appendChild(text("div", "", "Свободно: " + formatBytes(free) +
      (total > 0 ? " из " + formatBytes(total) : "")));
  }
  if (items.length) {
    const checking = items.filter(item =>
      String(item.state || "").startsWith("checking")).length;
    const fetching = items.filter(item =>
      item.state === "downloading_metadata").length;
    let activity = "Общая скорость: " +
      (downloadRate > 0 ? formatRate(downloadRate) : "0 МБ/с");
    if (checking > 0) {
      activity += " · проверка файлов: " + checking;
    } else if (fetching > 0) {
      activity += " · получение метаданных";
    }
    meta.appendChild(text("div", "", activity +
      (peers > 0 ? " · пиров: " + peers : "")));
  }
  if (data.warning) meta.appendChild(text("div", "", data.warning));

  if (!items.length) {
    list.textContent = "";
    cards.clear();
    itemsByHash.clear();
    expanded.clear();
    autoExpanded.clear();
    drafts.clear();
    searchingAlts.clear();
    syncPanelHistory();
    list.appendChild(text("div", "meta", "Пока нет загрузок."));
    return;
  }

  itemsByHash.clear();
  items.forEach(item => itemsByHash.set(item.hash, item));
  Array.from(list.children).forEach(child => {
    if (!cards.has(child.dataset.hash)) child.remove();
  });
  const hashes = new Set(items.map(item => item.hash));
  Array.from(cards.keys()).forEach(hash => {
    if (hashes.has(hash)) return;
    const card = cards.get(hash);
    if (card) card.el.remove();
    cards.delete(hash);
    drafts.delete(hash);
    expanded.delete(hash);
    autoExpanded.delete(hash);
    searchingAlts.delete(hash);
  });

  let reorder = list.children.length !== items.length;
  items.forEach((item, index) => {
    let card = cards.get(item.hash);
    if (!card) {
      card = createCard(item.hash);
      cards.set(item.hash, card);
    }
    updateCard(card, item);
    if (!reorder && list.children[index] !== card.el) reorder = true;
  });
  if (reorder) {
    items.forEach(item => list.appendChild(cards.get(item.hash).el));
  }
  syncPanelHistory();
}

window.addEventListener("popstate", () => {
  if (!panelHistory) return;
  panelHistory = false;
  expanded.clear();
  itemsByHash.forEach((item, hash) => {
    const card = cards.get(hash);
    if (card) updateCard(card, item);
  });
});

let refreshing = false;

async function refresh() {
  if (refreshing) return;
  refreshing = true;
  try {
    const response = await fetch("/api/status?pin=" + encodeURIComponent(pin));
    const data = await response.json();
    if (!response.ok) throw new Error(data.error || ("HTTP " + response.status));
    state.textContent = data.running ? "режим включён" : "режим выключен";
    render(data);
  } catch (e) {
    state.textContent = "нет связи";
    error.textContent = e.message;
  } finally {
    refreshing = false;
  }
}

document.getElementById("add").addEventListener("click", submitText);

fileInput.addEventListener("change", () => {
  uploadFiles(fileInput.files);
  fileInput.value = "";
});

["dragenter", "dragover"].forEach(name => drop.addEventListener(name, event => {
  event.preventDefault();
  drop.classList.add("dragover");
}));

["dragleave", "dragend"].forEach(name => drop.addEventListener(name, event => {
  event.preventDefault();
  drop.classList.remove("dragover");
}));

drop.addEventListener("drop", event => {
  event.preventDefault();
  drop.classList.remove("dragover");
  uploadFiles(event.dataTransfer && event.dataTransfer.files);
});

["dragover", "drop"].forEach(name => document.addEventListener(name, event => event.preventDefault()));

document.addEventListener("paste", event => {
  const files = event.clipboardData && event.clipboardData.files;
  if (files && files.length) {
    event.preventDefault();
    uploadFiles(files);
  }
});

refresh();
setInterval(refresh, 2000);
</script>
</body>
</html>
""".trimIndent().replace("__PIN__", pin)

    companion object {
        private val INFO_HASH = Regex("(?i)[a-f0-9]{40}")
        private const val HOST_CACHE_MS = 10_000L
    }
}
