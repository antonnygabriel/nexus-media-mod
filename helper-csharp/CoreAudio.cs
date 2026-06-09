using System.Diagnostics;
using System.Runtime.InteropServices;

namespace NexusMediaHelper;

/// <summary>
/// Controla o volume de uma sessao de audio especifica (ex: so o Spotify) via Core Audio (WASAPI).
/// Encontra a sessao cujo processo bate com o app que esta tocando e ajusta o ISimpleAudioVolume dele.
/// </summary>
internal static class CoreAudio
{
    private const int E_RENDER = 0;        // eRender
    private const int E_MULTIMEDIA = 1;    // eMultimedia
    private const int CLSCTX_ALL = 0x17;

    public static bool AdjustVolume(string targetApp, float delta)
    {
        var vol = FindSessionVolume(targetApp);
        if (vol == null) return false;
        try
        {
            vol.GetMasterVolume(out float cur);
            float nv = Math.Clamp(cur + delta, 0f, 1f);
            Guid ctx = Guid.Empty;
            vol.SetMasterVolume(nv, ref ctx);
            return true;
        }
        catch { return false; }
    }

    public static bool ToggleMute(string targetApp)
    {
        var vol = FindSessionVolume(targetApp);
        if (vol == null) return false;
        try
        {
            vol.GetMute(out bool muted);
            Guid ctx = Guid.Empty;
            vol.SetMute(!muted, ref ctx);
            return true;
        }
        catch { return false; }
    }

    private static ISimpleAudioVolume? FindSessionVolume(string targetApp)
    {
        string target = Normalize(targetApp);
        if (target.Length == 0) return null;

        try
        {
            var enumerator = (IMMDeviceEnumerator)new MMDeviceEnumerator();
            enumerator.GetDefaultAudioEndpoint(E_RENDER, E_MULTIMEDIA, out IMMDevice device);

            Guid mgrIid = typeof(IAudioSessionManager2).GUID;
            device.Activate(ref mgrIid, CLSCTX_ALL, IntPtr.Zero, out object mgrObj);
            var mgr = (IAudioSessionManager2)mgrObj;

            mgr.GetSessionEnumerator(out IAudioSessionEnumerator sessions);
            sessions.GetCount(out int count);

            for (int i = 0; i < count; i++)
            {
                sessions.GetSession(i, out IAudioSessionControl ctl);
                if (ctl is IAudioSessionControl2 ctl2)
                {
                    ctl2.GetProcessId(out uint pid);
                    string procName = SafeProcessName((int)pid);
                    if (procName.Length > 0 && Matches(procName, target) && ctl is ISimpleAudioVolume vol)
                    {
                        return vol;
                    }
                }
            }
        }
        catch { }

        return null;
    }

    private static string SafeProcessName(int pid)
    {
        try { return Normalize(Process.GetProcessById(pid).ProcessName); }
        catch { return ""; }
    }

    /// <summary>Reduz a string a letras/numeros minusculos, tirando caminho, "!", "\\" e ".exe".</summary>
    private static string Normalize(string s)
    {
        if (string.IsNullOrEmpty(s)) return "";
        // pega o ultimo segmento depois de '!', '\\' ou '/'
        int cut = Math.Max(Math.Max(s.LastIndexOf('!'), s.LastIndexOf('\\')), s.LastIndexOf('/'));
        if (cut >= 0 && cut + 1 < s.Length) s = s[(cut + 1)..];
        s = s.Replace(".exe", "", StringComparison.OrdinalIgnoreCase);
        var chars = s.ToLowerInvariant().Where(char.IsLetterOrDigit).ToArray();
        return new string(chars);
    }

    private static bool Matches(string a, string b) =>
        a == b || a.Contains(b) || b.Contains(a);

    // ===================== COM interop =====================

    [ComImport, Guid("BCDE0395-E52F-467C-8E3D-C4579291692E")]
    private class MMDeviceEnumerator { }

    [ComImport, InterfaceType(ComInterfaceType.InterfaceIsIUnknown),
     Guid("A95664D2-9614-4F35-A746-DE8DB63617E6")]
    private interface IMMDeviceEnumerator
    {
        int EnumAudioEndpoints(int dataFlow, int stateMask, out IntPtr devices);
        int GetDefaultAudioEndpoint(int dataFlow, int role, out IMMDevice endpoint);
        // (demais metodos nao usados)
    }

    [ComImport, InterfaceType(ComInterfaceType.InterfaceIsIUnknown),
     Guid("D666063F-1587-4E43-81F1-B948E807363F")]
    private interface IMMDevice
    {
        int Activate(ref Guid iid, int clsCtx, IntPtr activationParams,
                     [MarshalAs(UnmanagedType.IUnknown)] out object iface);
        // (demais metodos nao usados)
    }

    [ComImport, InterfaceType(ComInterfaceType.InterfaceIsIUnknown),
     Guid("77AA99A0-1BD6-484F-8BC7-2C654C9A9B6F")]
    private interface IAudioSessionManager2
    {
        // IAudioSessionManager (base) — placeholders na ordem da vtable
        int GetAudioSessionControl(IntPtr eventContext, int streamFlags, out IntPtr sessionControl);
        int GetSimpleAudioVolume(IntPtr eventContext, int crossProcessSession, out IntPtr audioVolume);
        // IAudioSessionManager2
        int GetSessionEnumerator(out IAudioSessionEnumerator sessionEnum);
        // (demais metodos nao usados)
    }

    [ComImport, InterfaceType(ComInterfaceType.InterfaceIsIUnknown),
     Guid("E2F5BB11-0570-40CA-ACDD-3AA01277DEE8")]
    private interface IAudioSessionEnumerator
    {
        int GetCount(out int count);
        int GetSession(int index, out IAudioSessionControl session);
    }

    [ComImport, InterfaceType(ComInterfaceType.InterfaceIsIUnknown),
     Guid("F4B1A599-7266-4319-A8CA-E70ACB11E8CD")]
    private interface IAudioSessionControl
    {
        int GetState(out int state);
        int GetDisplayName(out IntPtr name);
        int SetDisplayName(string value, ref Guid eventContext);
        int GetIconPath(out IntPtr path);
        int SetIconPath(string value, ref Guid eventContext);
        int GetGroupingParam(out Guid param);
        int SetGroupingParam(ref Guid param, ref Guid eventContext);
        int RegisterAudioSessionNotification(IntPtr newNotifications);
        int UnregisterAudioSessionNotification(IntPtr newNotifications);
    }

    [ComImport, InterfaceType(ComInterfaceType.InterfaceIsIUnknown),
     Guid("BFB7FF88-7239-4FC9-8FA2-07C950BE9C6D")]
    private interface IAudioSessionControl2
    {
        // IAudioSessionControl (base) — placeholders 0..8
        int GetState(out int state);
        int GetDisplayName(out IntPtr name);
        int SetDisplayName(string value, ref Guid eventContext);
        int GetIconPath(out IntPtr path);
        int SetIconPath(string value, ref Guid eventContext);
        int GetGroupingParam(out Guid param);
        int SetGroupingParam(ref Guid param, ref Guid eventContext);
        int RegisterAudioSessionNotification(IntPtr newNotifications);
        int UnregisterAudioSessionNotification(IntPtr newNotifications);
        // IAudioSessionControl2
        int GetSessionIdentifier(out IntPtr retVal);
        int GetSessionInstanceIdentifier(out IntPtr retVal);
        int GetProcessId(out uint pid);
        // (demais metodos nao usados)
    }

    [ComImport, InterfaceType(ComInterfaceType.InterfaceIsIUnknown),
     Guid("87CE5498-68D6-44E5-9215-6DA47EF883D8")]
    private interface ISimpleAudioVolume
    {
        int SetMasterVolume(float level, ref Guid eventContext);
        int GetMasterVolume(out float level);
        int SetMute(bool mute, ref Guid eventContext);
        int GetMute(out bool mute);
    }
}
