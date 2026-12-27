package visuals;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;

/**
 * Что сейчас играет, со слов самой Windows (то же, что видно рядом с ползунком громкости):
 * Spotify, браузер, Яндекс Музыка и другие. Java до этого не дотягивается, поэтому данные печатает
 * короткий скрипт PowerShell. Он только читает название, время и обложку, ничего не сохраняет
 * и не отправляет, работает лишь пока включена функция Music и закрывается вместе с игрой.
 */
class Music {
    // только одинарные кавычки: команда передаётся одним аргументом
    private static final String SCRIPT = String.join("\n",
            "$ErrorActionPreference='SilentlyContinue'",
            "[Console]::OutputEncoding=New-Object Text.UTF8Encoding $false",
            "Add-Type -AssemblyName System.Runtime.WindowsRuntime",
            "$ask=[System.WindowsRuntimeSystemExtensions].GetMethods() | Where-Object { $_.Name -eq 'AsTask' -and $_.GetParameters().Count -eq 1 -and $_.GetParameters()[0].ParameterType.Name -eq 'IAsyncOperation`1' } | Select-Object -First 1",
            "function Await($op,$type) { $task=$ask.MakeGenericMethod($type).Invoke($null,@($op)); [void]$task.Wait(3000); $task.Result }",
            "$mgr=[Windows.Media.Control.GlobalSystemMediaTransportControlsSessionManager,Windows.Media.Control,ContentType=WindowsRuntime]",
            "$prop=[Windows.Media.Control.GlobalSystemMediaTransportControlsSessionMediaProperties,Windows.Media.Control,ContentType=WindowsRuntime]",
            "$pic=[Windows.Storage.Streams.IRandomAccessStreamWithContentType,Windows.Storage.Streams,ContentType=WindowsRuntime]",
            "$inp=[Windows.Storage.Streams.IInputStream,Windows.Storage.Streams,ContentType=WindowsRuntime]",
            "$read=[System.IO.WindowsRuntimeStreamExtensions].GetMethod('AsStreamForRead',[type[]]@($inp))",
            "$sessions=Await ($mgr::RequestAsync()) $mgr",
            "$b64={ param($x) [Convert]::ToBase64String([Text.Encoding]::UTF8.GetBytes([string]$x)) }",
            "$old=''",
            "while (Get-Process -Id PARENT) {",
            "  $s=$sessions.GetCurrentSession()",
            "  if ($s) {",
            "    $i=Await ($s.TryGetMediaPropertiesAsync()) $prop",
            "    $t=$s.GetTimelineProperties()",
            "    $on=[int]($s.GetPlaybackInfo().PlaybackStatus -eq 'Playing')",
            "    $pos=$t.Position.TotalMilliseconds",
            "    if ($on) { $pos+=([DateTimeOffset]::UtcNow-$t.LastUpdatedTime).TotalMilliseconds }",
            "    [Console]::WriteLine('T '+$on+' '+[long]$pos+' '+[long]$t.EndTime.TotalMilliseconds+' '+(& $b64 $i.Title)+' .'+(& $b64 $i.Artist))",
            "    $key=$i.Title+$i.Artist",
            "    if ($key -ne $old -and $i.Thumbnail) {",
            "      $r=Await ($i.Thumbnail.OpenReadAsync()) $pic",
            "      $m=New-Object IO.MemoryStream",
            "      $read.Invoke($null,@($r)).CopyTo($m)",
            "      if ($m.Length -gt 0) { [Console]::WriteLine('P '+[Convert]::ToBase64String($m.ToArray())); $old=$key }",
            "    }",
            "  } else { [Console]::WriteLine('N') }",
            "  Start-Sleep -Milliseconds 1000",
            "}");

    static final boolean WINDOWS = System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT).contains("win");
    static volatile String title = "", artist = "";
    static volatile boolean playing;
    static volatile long length;
    private static volatile long position, stamp;
    private static volatile int[] cover; // 64x64, ждёт загрузки в видеокарту
    private static volatile Process process;
    private static long retryAt;
    private static boolean hooked;
    private static ResourceLocation texture;
    private static String textureFor = "";

    static long position() { return playing ? Math.min(length, position + System.currentTimeMillis() - stamp) : position; }

    /** запускает и останавливает скрипт вслед за переключателем функции */
    static void tick() {
        boolean want = WINDOWS && Visuals.on("Music");
        Process p = process;
        if (!want) {
            if (p != null) { process = null; p.destroy(); title = artist = ""; }
            return;
        }
        long now = System.currentTimeMillis();
        if (p != null && p.isAlive() || now < retryAt) return;
        retryAt = now + 15_000; // если скрипт упал, не дёргаем систему постоянно
        if (!hooked) {
            hooked = true;
            Runtime.getRuntime().addShutdownHook(new Thread(() -> { if (process != null) process.destroy(); }));
        }
        try {
            Process started = new ProcessBuilder("powershell.exe", "-NoProfile", "-NonInteractive", "-Command",
                    SCRIPT.replace("PARENT", String.valueOf(ProcessHandle.current().pid()))).redirectError(ProcessBuilder.Redirect.DISCARD).start();
            started.getOutputStream().close();
            process = started;
            Thread reader = new Thread(() -> listen(started), "Swino-Music");
            reader.setDaemon(true);
            reader.start();
        } catch (Exception e) { e.printStackTrace(); }
    }

    private static void listen(Process from) {
        try (BufferedReader in = new BufferedReader(new InputStreamReader(from.getInputStream(), StandardCharsets.UTF_8))) {
            for (String line; (line = in.readLine()) != null && process == from; ) accept(line);
        } catch (Exception e) { /* скрипт закрыт */ }
    }

    static void accept(String line) {
        try {
            if (line.equals("N")) { title = artist = ""; playing = false; return; }
            if (line.startsWith("P ")) { cover = decode(Base64.getDecoder().decode(line.substring(2))); return; }
            if (!line.startsWith("T ")) return;
            String[] a = line.split(" ");
            String name = new String(Base64.getDecoder().decode(a[4]), StandardCharsets.UTF_8);
            if (!name.equals(title)) cover = null;
            playing = a[1].equals("1");
            position = Long.parseLong(a[2]);
            length = Long.parseLong(a[3]);
            stamp = System.currentTimeMillis();
            artist = new String(Base64.getDecoder().decode(a[5].substring(1)), StandardCharsets.UTF_8);
            title = name;
        } catch (Exception e) { /* неполная строка */ }
    }

    private static int[] decode(byte[] data) throws Exception {
        var image = javax.imageio.ImageIO.read(new ByteArrayInputStream(data));
        if (image == null) return null;
        int size = Math.min(image.getWidth(), image.getHeight()), ox = (image.getWidth() - size) / 2, oy = (image.getHeight() - size) / 2;
        int[] out = new int[64 * 64];
        for (int y = 0; y < 64; y++) for (int x = 0; x < 64; x++) { // среднее по клетке, чтобы не рябило
            int r = 0, g = 0, b = 0;
            for (int k = 0; k < 16; k++) {
                int c = image.getRGB(ox + (x * 4 + k % 4) * size / 256, oy + (y * 4 + k / 4) * size / 256);
                r += c >> 16 & 255; g += c >> 8 & 255; b += c & 255;
            }
            out[y * 64 + x] = 0xFF000000 | r / 16 << 16 | g / 16 << 8 | b / 16;
        }
        return out;
    }

    /** обложка текущего трека или null; вызывать только при рисовании */
    static ResourceLocation cover() {
        int[] fresh = cover;
        if (fresh != null) {
            cover = null;
            NativeImage image = new NativeImage(64, 64, false);
            for (int i = 0; i < fresh.length; i++) {
                int c = fresh[i]; // игра хранит цвет как ABGR
                image.setPixelRGBA(i % 64, i / 64, 0xFF000000 | (c & 255) << 16 | c & 0xFF00 | c >> 16 & 255);
            }
            texture = ResourceLocation.fromNamespaceAndPath("myvisuals", "music_cover");
            Minecraft.getInstance().getTextureManager().register(texture, new DynamicTexture(image));
            textureFor = title;
        }
        return textureFor.equals(title) ? texture : null;
    }
}
