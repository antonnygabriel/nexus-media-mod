using System.Diagnostics;
using System.Linq;
using System.Net;
using System.Net.Http.Headers;
using System.Security.Cryptography;
using System.Text;
using System.Text.Json;

namespace NexusMediaHelper;

/// <summary>
/// Integracao com a Spotify Web API: login OAuth (PKCE), busca, tocar e ler o que esta tocando.
/// O refresh token fica salvo em &lt;configDir&gt;/nexusmedia-spotify.json.
/// Controlar reproducao exige Spotify Premium + um dispositivo ativo.
/// </summary>
internal static class Spotify
{
    private const string REDIRECT = "http://127.0.0.1:8888/callback";
    private const string SCOPE = "user-read-private user-read-currently-playing user-read-playback-state user-modify-playback-state";

    private static readonly HttpClient _http = new();

    private static string? _clientId;
    private static string? _refreshToken;
    private static string? _accessToken;
    private static DateTime _accessExpiry = DateTime.MinValue;
    private static string? _tokenPath;
    private static int _preMuteVol = 50;
    private static bool _premium;
    private static bool _premiumFetched;

    public static bool LoggedIn => !string.IsNullOrEmpty(_refreshToken);
    public static bool Premium => _premium;

    // ---------- setup ----------
    public static void Init(string dir)
    {
        try { _tokenPath = System.IO.Path.Combine(dir, "nexusmedia-spotify.json"); Load(); } catch { }
        EmitStatus();
    }

    public static void SetClientId(string id)
    {
        _clientId = id?.Trim();
        Save();
        EmitStatus();
    }

    private static void EmitStatus() =>
        Program.Emit($"{{\"type\":\"spotify_status\",\"loggedIn\":{(LoggedIn ? "true" : "false")},\"premium\":{(_premium ? "true" : "false")}}}");

    /// <summary>Busca o tipo de conta (premium/free) uma vez e avisa o mod.</summary>
    public static async Task FetchPremium()
    {
        if (_premiumFetched || !LoggedIn) return;
        var (st, body) = await Api(HttpMethod.Get, "https://api.spotify.com/v1/me");
        if (st == 200)
        {
            try
            {
                using var doc = JsonDocument.Parse(body);
                _premium = (doc.RootElement.GetProperty("product").GetString() ?? "") == "premium";
            }
            catch { }
            _premiumFetched = true;
            EmitStatus();
        }
    }

    // ---------- OAuth (PKCE) ----------
    public static async Task Login()
    {
        if (string.IsNullOrEmpty(_clientId))
        {
            Program.Emit("{\"type\":\"error\",\"message\":\"Defina o Client ID do Spotify primeiro.\"}");
            return;
        }
        try
        {
            _premiumFetched = false;
            string verifier = Base64Url(RandomNumberGenerator.GetBytes(32));
            string challenge = Base64Url(SHA256.HashData(Encoding.ASCII.GetBytes(verifier)));
            string url = "https://accounts.spotify.com/authorize"
                + $"?client_id={_clientId}&response_type=code"
                + $"&redirect_uri={Uri.EscapeDataString(REDIRECT)}"
                + $"&code_challenge_method=S256&code_challenge={challenge}"
                + $"&scope={Uri.EscapeDataString(SCOPE)}";

            using var listener = new HttpListener();
            listener.Prefixes.Add("http://127.0.0.1:8888/");
            listener.Start();
            OpenBrowser(url);

            var ctx = await listener.GetContextAsync();
            string? code = ctx.Request.QueryString["code"];
            string html = "<html><body style='font-family:sans-serif;background:#121212;color:#1DB954;"
                + "text-align:center;padding-top:80px'><h2>Spotify conectado!</h2>"
                + "<p>Pode voltar pro Minecraft.</p></body></html>";
            byte[] buf = Encoding.UTF8.GetBytes(html);
            ctx.Response.ContentType = "text/html; charset=utf-8";
            ctx.Response.OutputStream.Write(buf, 0, buf.Length);
            ctx.Response.Close();
            listener.Stop();

            if (string.IsNullOrEmpty(code))
            {
                Program.Emit("{\"type\":\"error\",\"message\":\"Login Spotify cancelado.\"}");
                return;
            }

            var form = new Dictionary<string, string>
            {
                ["grant_type"] = "authorization_code",
                ["code"] = code!,
                ["redirect_uri"] = REDIRECT,
                ["client_id"] = _clientId!,
                ["code_verifier"] = verifier,
            };
            var resp = await _http.PostAsync("https://accounts.spotify.com/api/token",
                new FormUrlEncodedContent(form));
            string body = await resp.Content.ReadAsStringAsync();
            if (!resp.IsSuccessStatusCode)
            {
                Program.Emit($"{{\"type\":\"error\",\"message\":\"Token Spotify falhou: {Program.Esc(body)}\"}}");
                return;
            }
            using var doc = JsonDocument.Parse(body);
            _accessToken = doc.RootElement.GetProperty("access_token").GetString();
            _refreshToken = doc.RootElement.GetProperty("refresh_token").GetString();
            _accessExpiry = DateTime.UtcNow.AddSeconds(doc.RootElement.GetProperty("expires_in").GetInt32());
            Save();
            EmitStatus();
        }
        catch (Exception e)
        {
            Program.Emit($"{{\"type\":\"error\",\"message\":\"Login Spotify erro: {Program.Esc(e.Message)}\"}}");
        }
    }

    private static async Task<bool> EnsureToken()
    {
        if (_accessToken != null && DateTime.UtcNow < _accessExpiry.AddSeconds(-30)) return true;
        if (string.IsNullOrEmpty(_refreshToken) || string.IsNullOrEmpty(_clientId))
        {
            Program.Emit("{\"type\":\"error\",\"message\":\"EnsureToken: refresh/clientId vazio\"}");
            return false;
        }
        try
        {
            var form = new Dictionary<string, string>
            {
                ["grant_type"] = "refresh_token",
                ["refresh_token"] = _refreshToken!,
                ["client_id"] = _clientId!,
            };
            var resp = await _http.PostAsync("https://accounts.spotify.com/api/token",
                new FormUrlEncodedContent(form));
            string rbody = await resp.Content.ReadAsStringAsync();
            if (!resp.IsSuccessStatusCode)
            {
                Program.Emit($"{{\"type\":\"error\",\"message\":\"refresh HTTP {(int)resp.StatusCode}: {Program.Esc(rbody)}\"}}");
                return false;
            }
            using var doc = JsonDocument.Parse(rbody);
            _accessToken = doc.RootElement.GetProperty("access_token").GetString();
            _accessExpiry = DateTime.UtcNow.AddSeconds(doc.RootElement.GetProperty("expires_in").GetInt32());
            if (doc.RootElement.TryGetProperty("refresh_token", out var rt))
            {
                _refreshToken = rt.GetString();
                Save();
            }
            return _accessToken != null;
        }
        catch (Exception e)
        {
            Program.Emit($"{{\"type\":\"error\",\"message\":\"refresh ex: {Program.Esc(e.Message)}\"}}");
            return false;
        }
    }

    // ---------- API ----------
    private static async Task<(int status, string body)> Api(HttpMethod method, string url, string? json = null)
    {
        if (!await EnsureToken()) return (401, "");
        using var req = new HttpRequestMessage(method, url);
        req.Headers.Authorization = new AuthenticationHeaderValue("Bearer", _accessToken);
        if (json != null) req.Content = new StringContent(json, Encoding.UTF8, "application/json");
        using var resp = await _http.SendAsync(req);
        return ((int)resp.StatusCode, await resp.Content.ReadAsStringAsync());
    }

    public static async Task Search(string query)
    {
        var items = new List<(string title, string artist, string uri, string albumUri, string imgUrl)>();
        try
        {
            // limit max = 10 para apps em modo desenvolvimento (Spotify rejeita >10 com 400 "Invalid limit")
            var (st, body) = await Api(HttpMethod.Get,
                $"https://api.spotify.com/v1/search?q={Uri.EscapeDataString(query)}&type=track&limit=10");
            if (st != 200)
                Program.Emit($"{{\"type\":\"error\",\"message\":\"search HTTP {st}: {Program.Esc(body.Length > 120 ? body[..120] : body)}\"}}");
            if (st == 200)
            {
                using var doc = JsonDocument.Parse(body);
                var arr = doc.RootElement.GetProperty("tracks").GetProperty("items");
                foreach (var it in arr.EnumerateArray())
                {
                    string name = it.GetProperty("name").GetString() ?? "";
                    string uri = it.GetProperty("uri").GetString() ?? "";
                    string artist = "";
                    var arts = it.GetProperty("artists");
                    if (arts.GetArrayLength() > 0) artist = arts[0].GetProperty("name").GetString() ?? "";
                    var album = it.GetProperty("album");
                    string albumUri = album.GetProperty("uri").GetString() ?? "";
                    string imgUrl = "";
                    var imgs = album.GetProperty("images");
                    if (imgs.GetArrayLength() > 0) // ultima = menor (geralmente 64px)
                        imgUrl = imgs[imgs.GetArrayLength() - 1].GetProperty("url").GetString() ?? "";
                    items.Add((name, artist, uri, albumUri, imgUrl));
                }
            }
        }
        catch { }

        // baixa as capas em paralelo
        var imgs64 = await Task.WhenAll(items.Select(i => DownloadImageBase64(i.imgUrl)));

        var sb = new StringBuilder("{\"type\":\"search_results\",\"items\":[");
        for (int i = 0; i < items.Count; i++)
        {
            if (i > 0) sb.Append(',');
            sb.Append("{\"title\":\"").Append(Program.Esc(items[i].title))
              .Append("\",\"artist\":\"").Append(Program.Esc(items[i].artist))
              .Append("\",\"uri\":\"").Append(Program.Esc(items[i].uri))
              .Append("\",\"albumUri\":\"").Append(Program.Esc(items[i].albumUri))
              .Append("\",\"image\":\"").Append(imgs64[i]).Append("\"}");
        }
        sb.Append("]}");
        Program.Emit(sb.ToString());
    }

    /// <summary>Toca em modo aleatorio: inicia a faixa no contexto do album e liga o shuffle.</summary>
    public static async Task Play(string trackUri, string albumUri)
    {
        string playBody = !string.IsNullOrEmpty(albumUri)
            ? "{\"context_uri\":\"" + albumUri + "\",\"offset\":{\"uri\":\"" + trackUri + "\"}}"
            : "{\"uris\":[\"" + trackUri + "\"]}";

        var (st, _) = await Api(HttpMethod.Put, "https://api.spotify.com/v1/me/player/play", playBody);
        if (st == 404)
        {
            Program.Emit("{\"type\":\"error\",\"message\":\"Spotify: nenhum dispositivo ativo. Abra o Spotify e toque algo uma vez.\"}");
            return;
        }
        // liga shuffle para continuar tocando aleatorio depois da faixa clicada
        await Api(HttpMethod.Put, "https://api.spotify.com/v1/me/player/shuffle?state=true");
    }

    public static async Task Seek(double seconds)
    {
        int ms = (int)(seconds * 1000);
        await Api(HttpMethod.Put, $"https://api.spotify.com/v1/me/player/seek?position_ms={ms}");
    }

    public static async Task Control(string cmd)
    {
        switch (cmd)
        {
            case "next": await Api(HttpMethod.Post, "https://api.spotify.com/v1/me/player/next"); break;
            case "prev": await Api(HttpMethod.Post, "https://api.spotify.com/v1/me/player/previous"); break;
            case "pause": await Api(HttpMethod.Put, "https://api.spotify.com/v1/me/player/pause"); break;
            case "play": await Api(HttpMethod.Put, "https://api.spotify.com/v1/me/player/play"); break;
            case "playpause":
                {
                    var np = await GetNowPlaying();
                    string ep = (np != null && np.Playing) ? "pause" : "play";
                    await Api(HttpMethod.Put, "https://api.spotify.com/v1/me/player/" + ep);
                    break;
                }
            case "volup": await ChangeVolume(+5); break;
            case "voldown": await ChangeVolume(-5); break;
            case "mute": await ToggleMute(); break;
        }
    }

    private static async Task<int> CurrentVolume()
    {
        var (st, body) = await Api(HttpMethod.Get, "https://api.spotify.com/v1/me/player");
        if (st != 200 || string.IsNullOrEmpty(body)) return -1;
        using var doc = JsonDocument.Parse(body);
        if (doc.RootElement.TryGetProperty("device", out var dev)
            && dev.TryGetProperty("volume_percent", out var v) && v.ValueKind == JsonValueKind.Number)
            return v.GetInt32();
        return -1;
    }

    private static async Task SetVolume(int percent) =>
        await Api(HttpMethod.Put, $"https://api.spotify.com/v1/me/player/volume?volume_percent={Math.Clamp(percent, 0, 100)}");

    private static async Task ChangeVolume(int delta)
    {
        int cur = await CurrentVolume();
        if (cur < 0) return;
        await SetVolume(cur + delta);
    }

    private static async Task ToggleMute()
    {
        int cur = await CurrentVolume();
        if (cur < 0) return;
        if (cur > 0) { _preMuteVol = cur; await SetVolume(0); }
        else await SetVolume(_preMuteVol);
    }

    public static async Task<NowPlaying?> GetNowPlaying()
    {
        try
        {
            var (st, body) = await Api(HttpMethod.Get, "https://api.spotify.com/v1/me/player");
            if (st == 204 || string.IsNullOrEmpty(body)) return new NowPlaying { HasTrack = false };
            if (st != 200) return null;
            using var doc = JsonDocument.Parse(body);
            var root = doc.RootElement;

            var np = new NowPlaying();
            np.Playing = root.TryGetProperty("is_playing", out var ip) && ip.GetBoolean();
            if (root.TryGetProperty("shuffle_state", out var ssv)) np.Shuffle = ssv.GetBoolean();
            if (root.TryGetProperty("repeat_state", out var rsv)) np.Repeat = rsv.GetString() ?? "off";
            if (root.TryGetProperty("device", out var dev) && dev.ValueKind == JsonValueKind.Object
                && dev.TryGetProperty("volume_percent", out var vp) && vp.ValueKind == JsonValueKind.Number)
                np.Volume = vp.GetInt32();
            if (root.TryGetProperty("progress_ms", out var pm) && pm.ValueKind == JsonValueKind.Number)
                np.PositionSec = pm.GetInt32() / 1000.0;

            if (!root.TryGetProperty("item", out var item) || item.ValueKind == JsonValueKind.Null)
            { np.HasTrack = false; return np; }

            np.HasTrack = true;
            np.Title = item.GetProperty("name").GetString() ?? "";
            np.Id = item.GetProperty("id").GetString() ?? np.Title;
            var arts = item.GetProperty("artists");
            if (arts.GetArrayLength() > 0) np.Artist = arts[0].GetProperty("name").GetString() ?? "";
            np.DurationSec = item.GetProperty("duration_ms").GetInt32() / 1000.0;
            var images = item.GetProperty("album").GetProperty("images");
            if (images.GetArrayLength() > 0) np.ImageUrl = images[0].GetProperty("url").GetString() ?? "";
            return np;
        }
        catch { return null; }
    }

    public static async Task ToggleShuffle()
    {
        bool cur = false;
        var (st, body) = await Api(HttpMethod.Get, "https://api.spotify.com/v1/me/player");
        if (st == 200) { try { using var d = JsonDocument.Parse(body); cur = d.RootElement.TryGetProperty("shuffle_state", out var s) && s.GetBoolean(); } catch { } }
        var (st2, _) = await Api(HttpMethod.Put, $"https://api.spotify.com/v1/me/player/shuffle?state={(cur ? "false" : "true")}");
        if (st2 == 403) Program.Emit("{\"type\":\"error\",\"message\":\"Shuffle requer Spotify Premium.\"}");
    }

    public static async Task CycleRepeat()
    {
        string cur = "off";
        var (st, body) = await Api(HttpMethod.Get, "https://api.spotify.com/v1/me/player");
        if (st == 200) { try { using var d = JsonDocument.Parse(body); if (d.RootElement.TryGetProperty("repeat_state", out var r)) cur = r.GetString() ?? "off"; } catch { } }
        string next = cur == "off" ? "context" : (cur == "context" ? "track" : "off");
        var (st2, _) = await Api(HttpMethod.Put, $"https://api.spotify.com/v1/me/player/repeat?state={next}");
        if (st2 == 403) Program.Emit("{\"type\":\"error\",\"message\":\"Repeat requer Spotify Premium.\"}");
    }

    public static async Task<string> DownloadImageBase64(string url)
    {
        if (string.IsNullOrEmpty(url)) return "";
        try { return Convert.ToBase64String(await _http.GetByteArrayAsync(url)); }
        catch { return ""; }
    }

    // ---------- util ----------
    private static void OpenBrowser(string url)
    {
        try { Process.Start(new ProcessStartInfo { FileName = url, UseShellExecute = true }); } catch { }
    }

    private static string Base64Url(byte[] bytes) =>
        Convert.ToBase64String(bytes).TrimEnd('=').Replace('+', '-').Replace('/', '_');

    private static void Save()
    {
        try
        {
            if (_tokenPath == null) return;
            var obj = new TokenFile { clientId = _clientId, refreshToken = _refreshToken };
            System.IO.File.WriteAllText(_tokenPath, JsonSerializer.Serialize(obj));
        }
        catch { }
    }

    private static void Load()
    {
        try
        {
            if (_tokenPath != null && System.IO.File.Exists(_tokenPath))
            {
                var obj = JsonSerializer.Deserialize<TokenFile>(System.IO.File.ReadAllText(_tokenPath));
                if (obj != null) { _clientId = obj.clientId; _refreshToken = obj.refreshToken; }
            }
        }
        catch { }
    }

    public class NowPlaying
    {
        public bool HasTrack;
        public string Id = "";
        public string Title = "";
        public string Artist = "";
        public bool Playing;
        public double DurationSec;
        public double PositionSec;
        public string ImageUrl = "";
        public bool Shuffle;
        public string Repeat = "off";
        public int Volume = -1;
    }

    private class TokenFile
    {
        public string? clientId { get; set; }
        public string? refreshToken { get; set; }
    }
}
