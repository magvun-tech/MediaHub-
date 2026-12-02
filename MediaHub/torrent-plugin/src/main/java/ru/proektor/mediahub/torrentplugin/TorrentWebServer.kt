package ru.proektor.mediahub.torrentplugin

import fi.iki.elonen.NanoHTTPD
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.URLDecoder

class TorrentWebServer(
    port: Int,
    private val pin: String,
    private val engine: TorrentEngine
) : NanoHTTPD(port) {

    val lanUrl: String
        get() {
            val host = NetworkUtils.localIpv4() ?: "127.0.0.1"
            return "http://$host:$listeningPort"
        }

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

        return try {
            when {
                path == "/api/status" && session.method == Method.GET -> {
                    val data = JSONObject(engine.statusJson())
                    data.put("webUrl", lanUrl)
                    data.put("pin", pin)
                    json(Response.Status.OK, data.toString())
                }

                path == "/api/add" && session.method == Method.POST -> {
                    val magnet = bodyParameter(session, "magnet")
                    if (magnet.isBlank()) {
                        json(Response.Status.BAD_REQUEST, error("Пустая magnet-ссылка"))
                    } else {
                        val hash = engine.add(magnet)
                        json(Response.Status.OK, JSONObject().put("ok", true).put("hash", hash).toString())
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

                path == "/api/action" && session.method == Method.POST -> {
                    val hash = bodyParameter(session, "hash")
                    val action = bodyParameter(session, "action")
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

    private fun bodyParameter(session: IHTTPSession, name: String): String {
        val files = HashMap<String, String>()
        runCatching { session.parseBody(files) }
        val body = files["postData"].orEmpty()
        if (body.isNotBlank()) {
            body.split('&').forEach { pair ->
                val parts = pair.split('=', limit = 2)
                if (parts.size == 2 && decode(parts[0]) == name) {
                    return decode(parts[1])
                }
            }
        }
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
form.add{display:flex;gap:10px;margin-bottom:12px}
input,button{font:inherit;border-radius:10px}
input{flex:1;min-width:0;padding:13px;background:#171c23;color:#fff;border:1px solid #2b3442}
input[type=file]{padding:8px;border-style:dashed}
input[type=file]::file-selector-button{font:inherit;padding:7px 12px;margin-right:10px;border:0;border-radius:8px;background:#232b36;color:#f2f5f9;cursor:pointer}
button{padding:13px 18px;background:#5aa9ff;color:#07111f;border:0;font-weight:700;cursor:pointer}
button:disabled{opacity:.6;cursor:default}
button.secondary{background:#232b36;color:#f2f5f9}
#meta{color:#9aa4b2;font-size:14px;line-height:1.5;margin-bottom:18px;word-break:break-all}
#error{color:#ff7a7a;margin-bottom:12px;white-space:pre-wrap}
.card{background:#171c23;border-radius:14px;padding:16px;margin-bottom:12px}
.title{font-weight:700;margin-bottom:6px;word-break:break-word}
.meta{color:#9aa4b2;font-size:14px;line-height:1.55}
.warn{color:#ffb86b;font-size:13px;line-height:1.45;margin-top:6px}
.bar{height:8px;background:#0e1116;border-radius:8px;margin:10px 0;overflow:hidden}
.bar span{display:block;height:100%;background:#5aa9ff;width:0}
.actions{display:flex;gap:8px;flex-wrap:wrap;margin-top:10px}
.actions button{padding:9px 12px;font-size:14px}
</style>
</head>
<body>
<header>
<h1>MediaHub Torrent</h1>
<span id="state">подключение…</span>
</header>
<main>
<form class="add" id="add">
<input id="magnet" placeholder="magnet:?xt=urn:btih:..." autocomplete="off">
<button>Добавить</button>
</form>
<form class="add" id="addfile">
<input id="file" type="file" accept=".torrent,application/x-bittorrent">
<button>Загрузить .torrent</button>
</form>
<div id="error"></div>
<div id="meta"></div>
<div id="list"></div>
</main>
<script>
const pin = "__PIN__";
const list = document.getElementById("list");
const error = document.getElementById("error");
const meta = document.getElementById("meta");
const state = document.getElementById("state");

function text(tag, cls, value) {
  const el = document.createElement(tag);
  if (cls) el.className = cls;
  el.textContent = value == null ? "" : String(value);
  return el;
}

function formatBytes(value) {
  const n = Number(value) || 0;
  if (n <= 0) return "";
  const mb = n / (1024 * 1024);
  return mb >= 1024 ? (mb / 1024).toFixed(1) + " ГБ" : Math.round(mb) + " МБ";
}

function formatRate(value) {
  const n = Number(value) || 0;
  if (n <= 0) return "0 МБ/с";
  const mb = n / (1024 * 1024);
  return mb >= 1 ? mb.toFixed(1) + " МБ/с" : Math.round(n / 1024) + " КБ/с";
}

function stateLabel(item) {
  if (item.error) return "Ошибка: " + item.error;
  if (item.detached) return "Файлы удалены";
  if (item.finished) return "Готово";
  if (item.state === "paused") return "Пауза";
  if (!item.metadata) return "Получение метаданных";
  if (item.state === "checking_files" || item.state === "checking_resume_data") return "Проверка файлов";
  if (item.state === "downloading_metadata") return "Метаданные";
  if (item.state === "seeding") return "Раздача";
  if (item.state === "finished") return "Готово";
  return "Скачивание";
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
    await post("/api/action", "hash=" + encodeURIComponent(hash) + "&action=" + encodeURIComponent(name));
    await refresh();
  } catch (e) {
    error.textContent = e.message;
  }
}

function render(data) {
  error.textContent = data.error || "";
  meta.textContent = "";
  meta.appendChild(text("div", "", "Папка: " + (data.savePath || "—")));
  if (data.warning) meta.appendChild(text("div", "", data.warning));

  list.textContent = "";
  const items = data.torrents || [];
  if (!items.length) {
    list.appendChild(text("div", "meta", "Пока нет загрузок."));
    return;
  }

  items.forEach(item => {
    const card = document.createElement("div");
    card.className = "card";
    card.appendChild(text("div", "title", item.name || item.hash));

    const percent = Math.max(0, Math.min(100, (Number(item.progress) || 0) * 100));
    const metaLine = [
      stateLabel(item),
      percent.toFixed(1) + "%",
      formatBytes(item.size),
      item.filesCount ? item.filesCount + " файлов" : "",
      formatRate(item.downloadRate),
      (item.peers || 0) + " пиров",
      (item.seeds || 0) + " сидов"
    ].filter(Boolean).join(" · ");
    card.appendChild(text("div", "meta", metaLine));
    if (!item.finished && Number(item.size) > 10 * 1000 * 1000 * 1000) {
      card.appendChild(text("div", "warn",
        "Файл больше 10 ГБ — загрузка может занять много времени."));
    }

    const bar = document.createElement("div");
    bar.className = "bar";
    const fill = document.createElement("span");
    fill.style.width = percent + "%";
    bar.appendChild(fill);
    card.appendChild(bar);

    const actions = document.createElement("div");
    actions.className = "actions";
    const pause = document.createElement("button");
    pause.className = "secondary";
    pause.textContent = item.detached ? "Скачать снова" : (item.state === "paused" ? "Продолжить" : "Пауза");
    pause.onclick = () => action(item.hash, item.detached || item.state === "paused" ? "resume" : "pause");
    actions.appendChild(pause);

    if (item.detached || item.finished) {
      const remove = document.createElement("button");
      remove.className = "secondary";
      remove.textContent = "Убрать";
      remove.onclick = () => {
        if (confirm("Убрать торрент из списка? Файлы останутся на диске.")) {
          action(item.hash, "remove");
        }
      };
      actions.appendChild(remove);
    }

    if (!item.detached && (item.filesCount || 0) > 0) {
      const deleteFiles = document.createElement("button");
      deleteFiles.className = "secondary";
      deleteFiles.textContent = "Удалить файлы";
      deleteFiles.onclick = () => {
        if (confirm("Удалить файлы с диска? Торрент останется в списке, файлы можно скачать снова.")) {
          action(item.hash, "delete-files");
        }
      };
      actions.appendChild(deleteFiles);
    }

    const deleteAll = document.createElement("button");
    deleteAll.className = "secondary";
    deleteAll.textContent = "Удалить всё";
    deleteAll.onclick = () => {
      if (confirm("Удалить торрент и файлы? Отменить нельзя.")) {
        action(item.hash, "delete-all");
      }
    };
    actions.appendChild(deleteAll);
    card.appendChild(actions);
    list.appendChild(card);
  });
}

async function refresh() {
  try {
    const response = await fetch("/api/status?pin=" + encodeURIComponent(pin));
    const data = await response.json();
    if (!response.ok) throw new Error(data.error || ("HTTP " + response.status));
    state.textContent = data.running ? "режим включён" : "режим выключен";
    render(data);
  } catch (e) {
    state.textContent = "нет связи";
    error.textContent = e.message;
  }
}

document.getElementById("add").addEventListener("submit", async event => {
  event.preventDefault();
  const input = document.getElementById("magnet");
  const value = input.value.trim();
  if (!value) return;
  try {
    await post("/api/add", "magnet=" + encodeURIComponent(value));
    input.value = "";
    await refresh();
  } catch (e) {
    error.textContent = e.message;
  }
});

document.getElementById("addfile").addEventListener("submit", async event => {
  event.preventDefault();
  const input = document.getElementById("file");
  const file = input.files && input.files[0];
  if (!file) return;
  const button = event.target.querySelector("button");
  button.disabled = true;
  error.textContent = "";
  try {
    const response = await fetch("/api/add-file?pin=" + encodeURIComponent(pin) + "&name=" + encodeURIComponent(file.name), {
      method: "PUT",
      headers: {"Content-Type": "application/octet-stream"},
      body: await file.arrayBuffer()
    });
    const data = await response.json().catch(() => ({}));
    if (!response.ok) throw new Error(data.error || ("HTTP " + response.status));
    input.value = "";
    await refresh();
  } catch (e) {
    error.textContent = e.message;
  } finally {
    button.disabled = false;
  }
});

refresh();
setInterval(refresh, 2000);
</script>
</body>
</html>
""".trimIndent().replace("__PIN__", pin)

    companion object {
        private const val MAX_TORRENT_SIZE = 32L * 1024 * 1024
    }
}
