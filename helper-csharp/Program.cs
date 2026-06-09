using System.Globalization;
using System.IO;
using System.Runtime.InteropServices;
using System.Text;
using Windows.Media.Control;
using Windows.Storage.Streams;

namespace NexusMediaHelper;

/// <summary>
/// Helper do mod. Le o estado de midia (Windows GSMTC ou Spotify Web API), captura o audio para o
/// visualizador e recebe comandos por stdin. Emite JSON por stdout (uma linha por mensagem).
/// </summary>
internal static class Program
{
    [DllImport("user32.dll")]
    private static extern void keybd_event(byte bVk, byte bScan, uint dwFlags, UIntPtr dwExtraInfo);

    private const byte VK_VOLUME_MUTE = 0xAD;
    private const byte VK_VOLUME_DOWN = 0xAE;
    private const byte VK_VOLUME_UP = 0xAF;
    private const uint KEYEVENTF_KEYUP = 0x0002;
    private const float VOLUME_STEP = 0.04f;

    private static GlobalSystemMediaTransportControlsSessionManager? _manager;
    private static readonly object _outLock = new();
    // streams UTF-8 explicitos (WinExe nao tem console; usamos os pipes redirecionados)
    private static TextWriter _out = Console.Out;
    private static TextReader _in = Console.In;
    private static volatile string _currentApp = "";
    private static volatile string _source = "pc"; // "pc" ou "spotify"

    // controle de mudanca (GSMTC)
    private static string _pcKey = "";
    private static bool _pcPlaying;
    private static bool _pcNothing;
    // controle de mudanca (Spotify)
    private static string _spKey = "";
    private static bool _spPlaying;
    private static bool _spNothing;

    private static async Task Main()
    {
        var utf8 = new UTF8Encoding(false);
        _out = new StreamWriter(Console.OpenStandardOutput(), utf8) { AutoFlush = true };
        _in = new StreamReader(Console.OpenStandardInput(), utf8);

        try { _manager = await GlobalSystemMediaTransportControlsSessionManager.RequestAsync(); }
        catch (Exception e) { Emit($"{{\"type\":\"error\",\"message\":\"{Esc(e.Message)}\"}}"); }

        new Thread(CommandLoop) { IsBackground = true }.Start();
        AudioCapture.Start(Emit);

        while (true)
        {
            try
            {
                if (_source == "spotify" && Spotify.LoggedIn) await PollSpotify();
                else PollGsmtc();
            }
            catch (Exception e)
            {
                Emit($"{{\"type\":\"error\",\"message\":\"{Esc(e.Message)}\"}}");
            }
            await Task.Delay(500);
        }
    }

    // ===================== fontes =====================
    private static void PollGsmtc()
    {
        var session = _manager?.GetCurrentSession();
        if (session == null)
        {
            _currentApp = "";
            if (!_pcNothing) { Emit("{\"type\":\"nothing\"}"); _pcNothing = true; _pcKey = ""; }
            return;
        }
        _pcNothing = false;

        var props = session.TryGetMediaPropertiesAsync().GetAwaiter().GetResult();
        var info = session.GetPlaybackInfo();
        var timeline = session.GetTimelineProperties();
        bool playing = info.PlaybackStatus == GlobalSystemMediaTransportControlsSessionPlaybackStatus.Playing;

        string title = props.Title ?? "";
        string artist = string.IsNullOrEmpty(props.Artist) ? (props.AlbumTitle ?? "") : props.Artist;
        _currentApp = session.SourceAppUserModelId ?? "";
        string key = title + "|" + artist;

        double duration = (timeline.EndTime - timeline.StartTime).TotalSeconds;
        double position = (timeline.Position - timeline.StartTime).TotalSeconds;
        if (duration < 0) duration = 0;
        if (position < 0) position = 0;

        bool changed = key != _pcKey;
        if (changed || playing != _pcPlaying)
        {
            string thumb = changed ? ReadThumb(props).GetAwaiter().GetResult() : "";
            EmitNowPlaying(title, artist, _currentApp, playing, duration, position, thumb);
            _pcKey = key; _pcPlaying = playing;
        }
        EmitProgress(position, duration, playing);
    }

    private static async Task PollSpotify()
    {
        await Spotify.FetchPremium();
        var np = await Spotify.GetNowPlaying();
        if (np == null) return;

        // estado do player (shuffle/repeat/volume/premium) para o painel
        Emit($"{{\"type\":\"spotify_player\",\"shuffle\":{(np.Shuffle ? "true" : "false")}"
             + $",\"repeat\":\"{np.Repeat}\",\"volume\":{np.Volume}"
             + $",\"premium\":{(Spotify.Premium ? "true" : "false")}}}");

        if (!np.HasTrack)
        {
            if (!_spNothing) { Emit("{\"type\":\"nothing\"}"); _spNothing = true; _spKey = ""; }
            return;
        }
        _spNothing = false;

        bool changed = np.Id != _spKey;
        if (changed || np.Playing != _spPlaying)
        {
            string thumb = changed ? await Spotify.DownloadImageBase64(np.ImageUrl) : "";
            EmitNowPlaying(np.Title, np.Artist, "Spotify", np.Playing, np.DurationSec, np.PositionSec, thumb);
            _spKey = np.Id; _spPlaying = np.Playing;
        }
        EmitProgress(np.PositionSec, np.DurationSec, np.Playing);
    }

    // ===================== comandos =====================
    private static void CommandLoop()
    {
        string? line;
        while ((line = _in.ReadLine()) != null)
        {
            line = line.Trim();
            if (line.Length == 0) continue;
            int sp = line.IndexOf(' ');
            string verb = (sp < 0 ? line : line[..sp]).ToLowerInvariant();
            string arg = sp < 0 ? "" : line[(sp + 1)..];
            try { _ = HandleCommand(verb, arg); } catch { }
        }
    }

    private static async Task HandleCommand(string verb, string arg)
    {
        switch (verb)
        {
            case "init": Spotify.Init(arg); return;
            case "spotify_setid": Spotify.SetClientId(arg); return;
            case "spotify_login": await Spotify.Login(); return;
            case "spotify_search": await Spotify.Search(arg); return;
            case "spotify_play":
                {
                    var parts = arg.Split(' ', 2, StringSplitOptions.RemoveEmptyEntries);
                    await Spotify.Play(parts.Length > 0 ? parts[0] : "", parts.Length > 1 ? parts[1] : "");
                    return;
                }
            case "spotify_shuffle": await Spotify.ToggleShuffle(); return;
            case "spotify_repeat": await Spotify.CycleRepeat(); return;
            case "set_source":
                _source = arg.Trim().ToLowerInvariant() == "spotify" ? "spotify" : "pc";
                _pcKey = _spKey = ""; _pcNothing = _spNothing = false; // forca reemissao
                return;
        }

        bool spotify = _source == "spotify" && Spotify.LoggedIn;

        if (verb == "seek")
        {
            if (double.TryParse(arg, NumberStyles.Any, CultureInfo.InvariantCulture, out double sec))
            {
                if (spotify) await Spotify.Seek(sec);
                else
                {
                    var s = _manager?.GetCurrentSession();
                    if (s != null) await s.TryChangePlaybackPositionAsync((long)(sec * 10_000_000));
                }
            }
            return;
        }

        if (verb is "volup" or "voldown" or "mute")
        {
            if (spotify) { await Spotify.Control(verb); return; }
            switch (verb)
            {
                case "volup": if (!CoreAudio.AdjustVolume(_currentApp, +VOLUME_STEP)) TapKey(VK_VOLUME_UP); return;
                case "voldown": if (!CoreAudio.AdjustVolume(_currentApp, -VOLUME_STEP)) TapKey(VK_VOLUME_DOWN); return;
                case "mute": if (!CoreAudio.ToggleMute(_currentApp)) TapKey(VK_VOLUME_MUTE); return;
            }
        }

        if (verb is "play" or "pause" or "playpause" or "next" or "prev")
        {
            if (spotify) { await Spotify.Control(verb); return; }
            var session = _manager?.GetCurrentSession();
            if (session == null) return;
            switch (verb)
            {
                case "play": await session.TryPlayAsync(); break;
                case "pause": await session.TryPauseAsync(); break;
                case "playpause": await session.TryTogglePlayPauseAsync(); break;
                case "next": await session.TrySkipNextAsync(); break;
                case "prev": await session.TrySkipPreviousAsync(); break;
            }
        }
    }

    private static void TapKey(byte vk)
    {
        keybd_event(vk, 0, 0, UIntPtr.Zero);
        keybd_event(vk, 0, KEYEVENTF_KEYUP, UIntPtr.Zero);
    }

    private static async Task<string> ReadThumb(GlobalSystemMediaTransportControlsSessionMediaProperties props)
    {
        try
        {
            if (props.Thumbnail == null) return "";
            using var stream = await props.Thumbnail.OpenReadAsync();
            uint size = (uint)stream.Size;
            if (size == 0) return "";
            var reader = new DataReader(stream);
            await reader.LoadAsync(size);
            var bytes = new byte[size];
            reader.ReadBytes(bytes);
            return Convert.ToBase64String(bytes);
        }
        catch { return ""; }
    }

    // ===================== saida =====================
    private static void EmitNowPlaying(string title, string artist, string app, bool playing,
                                       double duration, double position, string thumb)
    {
        var sb = new StringBuilder();
        sb.Append("{\"type\":\"now_playing\"");
        sb.Append(",\"title\":\"").Append(Esc(title)).Append('"');
        sb.Append(",\"artist\":\"").Append(Esc(artist)).Append('"');
        sb.Append(",\"app\":\"").Append(Esc(app)).Append('"');
        sb.Append(",\"playing\":").Append(playing ? "true" : "false");
        sb.Append(",\"duration\":").Append(Num(duration));
        sb.Append(",\"position\":").Append(Num(position));
        sb.Append(",\"thumbnail\":\"").Append(thumb).Append('"');
        sb.Append('}');
        Emit(sb.ToString());
    }

    private static void EmitProgress(double position, double duration, bool playing) =>
        Emit("{\"type\":\"progress\",\"position\":" + Num(position)
             + ",\"duration\":" + Num(duration)
             + ",\"playing\":" + (playing ? "true" : "false") + "}");

    internal static void Emit(string json)
    {
        lock (_outLock)
        {
            _out.WriteLine(json);
        }
    }

    internal static string Num(double d) => d.ToString("0.###", CultureInfo.InvariantCulture);

    internal static string Esc(string? s)
    {
        if (string.IsNullOrEmpty(s)) return "";
        var sb = new StringBuilder(s.Length + 8);
        foreach (char c in s)
        {
            switch (c)
            {
                case '"': sb.Append("\\\""); break;
                case '\\': sb.Append("\\\\"); break;
                case '\n': sb.Append("\\n"); break;
                case '\r': sb.Append("\\r"); break;
                case '\t': sb.Append("\\t"); break;
                default:
                    if (c < 0x20) sb.Append("\\u").Append(((int)c).ToString("x4"));
                    else sb.Append(c);
                    break;
            }
        }
        return sb.ToString();
    }
}
