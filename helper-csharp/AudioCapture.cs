using System.Globalization;
using System.Runtime.InteropServices;

namespace NexusMediaHelper;

/// <summary>
/// Captura o audio que esta saindo nas caixas (WASAPI loopback), faz uma FFT e emite
/// um espectro com N bandas (0..1) para o mod desenhar o visualizador.
/// Emite: {"type":"spectrum","bands":[...]}
/// </summary>
internal static class AudioCapture
{
    public const int BANDS = 24;
    private const int FFT_SIZE = 1024;
    private const int EMIT_INTERVAL_MS = 33;     // ~30 fps
    private const double THRESHOLD = 45.0;       // ganho: menor = barras mais altas

    private const int E_RENDER = 0;
    private const int E_CONSOLE = 0;
    private const int CLSCTX_ALL = 0x17;
    private const int SHARE_SHARED = 0;
    private const uint STREAMFLAGS_LOOPBACK = 0x00020000;
    private const uint BUFFERFLAGS_SILENT = 0x2;

    private static readonly double[] _ring = new double[FFT_SIZE];
    private static int _ringPos;
    private static readonly object _ringLock = new();

    public static void Start(Action<string> emit)
    {
        var t = new Thread(() => Run(emit)) { IsBackground = true, Name = "NexusAudioCapture" };
        t.Start();
    }

    private static void Run(Action<string> emit)
    {
        try
        {
            var enumerator = (IMMDeviceEnumerator)new MMDeviceEnumerator();
            enumerator.GetDefaultAudioEndpoint(E_RENDER, E_CONSOLE, out IMMDevice device);

            Guid iid = typeof(IAudioClient).GUID;
            device.Activate(ref iid, CLSCTX_ALL, IntPtr.Zero, out object clientObj);
            var client = (IAudioClient)clientObj;

            client.GetMixFormat(out IntPtr pFormat);
            var fmt = Marshal.PtrToStructure<WAVEFORMATEX>(pFormat);
            int channels = fmt.nChannels;
            int bits = fmt.wBitsPerSample;
            int blockAlign = fmt.nBlockAlign;
            bool isFloat = bits == 32; // mix format do Windows quase sempre eh float32

            client.Initialize(SHARE_SHARED, STREAMFLAGS_LOOPBACK, 1_000_000, 0, pFormat, Guid.Empty);

            Guid capIid = typeof(IAudioCaptureClient).GUID;
            client.GetService(ref capIid, out IntPtr capPtr);
            var capture = (IAudioCaptureClient)Marshal.GetObjectForIUnknown(capPtr);

            client.Start();

            byte[] buf = new byte[FFT_SIZE * blockAlign * 4];
            long lastEmit = 0;

            while (true)
            {
                capture.GetNextPacketSize(out uint packet);
                if (packet == 0)
                {
                    Thread.Sleep(5);
                }
                else
                {
                    while (packet != 0)
                    {
                        capture.GetBuffer(out IntPtr pData, out uint frames, out uint flags, out _, out _);
                        int bytes = (int)frames * blockAlign;
                        bool silent = (flags & BUFFERFLAGS_SILENT) != 0;

                        if (!silent && bytes > 0 && pData != IntPtr.Zero)
                        {
                            if (bytes > buf.Length) buf = new byte[bytes];
                            Marshal.Copy(pData, buf, 0, bytes);
                            PushSamples(buf, (int)frames, channels, blockAlign, bits, isFloat);
                        }
                        else
                        {
                            PushSilence((int)frames);
                        }

                        capture.ReleaseBuffer(frames);
                        capture.GetNextPacketSize(out packet);
                    }
                }

                long now = Environment.TickCount64;
                if (now - lastEmit >= EMIT_INTERVAL_MS)
                {
                    lastEmit = now;
                    emit(BuildSpectrumJson());
                }
            }
        }
        catch
        {
            // sem loopback disponivel -> visualizador simplesmente nao aparece
        }
    }

    private static void PushSamples(byte[] buf, int frames, int channels, int blockAlign, int bits, bool isFloat)
    {
        lock (_ringLock)
        {
            for (int f = 0; f < frames; f++)
            {
                int baseOff = f * blockAlign;
                double sum = 0;
                for (int c = 0; c < channels; c++)
                {
                    int off = baseOff + c * (bits / 8);
                    double s;
                    if (isFloat) s = BitConverter.ToSingle(buf, off);
                    else s = BitConverter.ToInt16(buf, off) / 32768.0;
                    sum += s;
                }
                _ring[_ringPos] = sum / channels;
                _ringPos = (_ringPos + 1) % FFT_SIZE;
            }
        }
    }

    private static void PushSilence(int frames)
    {
        lock (_ringLock)
        {
            for (int f = 0; f < frames; f++)
            {
                _ring[_ringPos] = 0;
                _ringPos = (_ringPos + 1) % FFT_SIZE;
            }
        }
    }

    private static string BuildSpectrumJson()
    {
        double[] re = new double[FFT_SIZE];
        double[] im = new double[FFT_SIZE];

        lock (_ringLock)
        {
            for (int i = 0; i < FFT_SIZE; i++)
            {
                int idx = (_ringPos + i) % FFT_SIZE;
                // janela de Hann
                double w = 0.5 - 0.5 * Math.Cos(2 * Math.PI * i / (FFT_SIZE - 1));
                re[i] = _ring[idx] * w;
                im[i] = 0;
            }
        }

        FFT(re, im);

        int half = FFT_SIZE / 2;
        double[] mag = new double[half];
        for (int i = 1; i < half; i++)
            mag[i] = Math.Sqrt(re[i] * re[i] + im[i] * im[i]);

        var sb = new System.Text.StringBuilder();
        sb.Append("{\"type\":\"spectrum\",\"bands\":[");
        int minBin = 1, maxBin = half - 1;
        for (int b = 0; b < BANDS; b++)
        {
            int lo = (int)(minBin * Math.Pow((double)maxBin / minBin, (double)b / BANDS));
            int hi = (int)(minBin * Math.Pow((double)maxBin / minBin, (double)(b + 1) / BANDS));
            if (hi <= lo) hi = lo + 1;
            if (hi > half) hi = half;

            double avg = 0;
            for (int i = lo; i < hi; i++) avg += mag[i];
            avg /= (hi - lo);

            double val = Math.Log10(1 + avg) / Math.Log10(1 + THRESHOLD);
            if (val < 0) val = 0; if (val > 1) val = 1;

            if (b > 0) sb.Append(',');
            sb.Append(val.ToString("0.###", CultureInfo.InvariantCulture));
        }
        sb.Append("]}");
        return sb.ToString();
    }

    private static void FFT(double[] re, double[] im)
    {
        int n = re.Length;
        for (int i = 1, j = 0; i < n; i++)
        {
            int bit = n >> 1;
            for (; (j & bit) != 0; bit >>= 1) j ^= bit;
            j ^= bit;
            if (i < j)
            {
                (re[i], re[j]) = (re[j], re[i]);
                (im[i], im[j]) = (im[j], im[i]);
            }
        }
        for (int len = 2; len <= n; len <<= 1)
        {
            double ang = -2 * Math.PI / len;
            double wlenR = Math.Cos(ang), wlenI = Math.Sin(ang);
            for (int i = 0; i < n; i += len)
            {
                double wR = 1, wI = 0;
                for (int k = 0; k < len / 2; k++)
                {
                    double uR = re[i + k], uI = im[i + k];
                    double vR = re[i + k + len / 2] * wR - im[i + k + len / 2] * wI;
                    double vI = re[i + k + len / 2] * wI + im[i + k + len / 2] * wR;
                    re[i + k] = uR + vR; im[i + k] = uI + vI;
                    re[i + k + len / 2] = uR - vR; im[i + k + len / 2] = uI - vI;
                    double nwR = wR * wlenR - wI * wlenI;
                    wI = wR * wlenI + wI * wlenR;
                    wR = nwR;
                }
            }
        }
    }

    // ===================== COM interop =====================

    [ComImport, Guid("BCDE0395-E52F-467C-8E3D-C4579291692E")]
    private class MMDeviceEnumerator { }

    [ComImport, InterfaceType(ComInterfaceType.InterfaceIsIUnknown),
     Guid("A95664D2-9614-4F35-A746-DE8DB63617E6")]
    private interface IMMDeviceEnumerator
    {
        int EnumAudioEndpoints(int dataFlow, int stateMask, out IntPtr devices);
        int GetDefaultAudioEndpoint(int dataFlow, int role, out IMMDevice endpoint);
    }

    [ComImport, InterfaceType(ComInterfaceType.InterfaceIsIUnknown),
     Guid("D666063F-1587-4E43-81F1-B948E807363F")]
    private interface IMMDevice
    {
        int Activate(ref Guid iid, int clsCtx, IntPtr activationParams,
                     [MarshalAs(UnmanagedType.IUnknown)] out object iface);
    }

    [ComImport, InterfaceType(ComInterfaceType.InterfaceIsIUnknown),
     Guid("1CB9AD4C-DBFA-4C32-B178-C2F568A703B2")]
    private interface IAudioClient
    {
        int Initialize(int shareMode, uint streamFlags, long hnsBufferDuration,
                       long hnsPeriodicity, IntPtr pFormat, Guid audioSessionGuid);
        int GetBufferSize(out uint numBufferFrames);
        int GetStreamLatency(out long latency);
        int GetCurrentPadding(out uint numPaddingFrames);
        int IsFormatSupported(int shareMode, IntPtr pFormat, out IntPtr closestMatch);
        int GetMixFormat(out IntPtr ppDeviceFormat);
        int GetDevicePeriod(out long defaultDevicePeriod, out long minimumDevicePeriod);
        int Start();
        int Stop();
        int Reset();
        int SetEventHandle(IntPtr eventHandle);
        int GetService(ref Guid iid, out IntPtr ppv);
    }

    [ComImport, InterfaceType(ComInterfaceType.InterfaceIsIUnknown),
     Guid("C8ADBD64-E71E-48A0-A4DE-185C395CD317")]
    private interface IAudioCaptureClient
    {
        int GetBuffer(out IntPtr ppData, out uint numFramesToRead, out uint dwFlags,
                      out long devicePosition, out long qpcPosition);
        int ReleaseBuffer(uint numFramesRead);
        int GetNextPacketSize(out uint numFramesInNextPacket);
    }

    [StructLayout(LayoutKind.Sequential, Pack = 1)]
    private struct WAVEFORMATEX
    {
        public ushort wFormatTag;
        public ushort nChannels;
        public uint nSamplesPerSec;
        public uint nAvgBytesPerSec;
        public ushort nBlockAlign;
        public ushort wBitsPerSample;
        public ushort cbSize;
    }
}
