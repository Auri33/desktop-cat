Add-Type -AssemblyName System.Speech
$speaker = New-Object System.Speech.Synthesis.SpeechSynthesizer
$voices = @{}
$preferred = @{ ru = $env:DESKTOP_CAT_RU_VOICE; en = $env:DESKTOP_CAT_EN_VOICE; lt = $env:DESKTOP_CAT_LT_VOICE }
foreach ($voice in $speaker.GetInstalledVoices()) {
    $language = $voice.VoiceInfo.Culture.TwoLetterISOLanguageName
    if ($voice.Enabled -and (!$voices.ContainsKey($language) -or $voice.VoiceInfo.Name -eq $preferred[$language])) {
        $voices[$language] = $voice.VoiceInfo
    }
}
Add-Type -TypeDefinition @"
using System;
public static class DesktopCatWaveGain {
    public static double Apply(byte[] wav, double requested) {
        int bytesPerSecond = 0;
        for (int i = 12; i + 8 <= wav.Length;) {
            int length = BitConverter.ToInt32(wav, i + 4);
            int start = i + 8;
            if (length < 0 || length > wav.Length - start) break;
            if (wav[i] == 102 && wav[i+1] == 109 && wav[i+2] == 116 && wav[i+3] == 32 && length >= 16) {
                if (BitConverter.ToInt16(wav,start) != 1 || BitConverter.ToInt16(wav,start+14) != 16)
                    return 0;
                bytesPerSecond = BitConverter.ToInt32(wav,start+8);
            }
            if (bytesPerSecond > 0 && wav[i] == 100 && wav[i+1] == 97 && wav[i+2] == 116 && wav[i+3] == 97) {
                int peak = 1;
                for (int p = start; p + 1 < start + length; p += 2)
                    peak = Math.Max(peak, Math.Abs((int)BitConverter.ToInt16(wav,p)));
                double gain = Math.Min(requested, 32700.0 / peak);
                for (int p = start; p + 1 < start + length; p += 2) {
                    short sample = (short)(BitConverter.ToInt16(wav,p) * gain);
                    wav[p] = (byte)sample;
                    wav[p+1] = (byte)(sample >> 8);
                }
                return length / (double)bytesPerSecond;
            }
            i = start + length + (length & 1);
        }
        return 0;
    }
}
"@
$boosted = New-Object System.Speech.Synthesis.SpeechSynthesizer
$player = New-Object System.Media.SoundPlayer
$timer = [Diagnostics.Stopwatch]::StartNew()
$busyUntil = 0.0
$pending = New-Object 'System.Collections.Generic.Queue[System.Speech.Synthesis.Prompt]'
try {
    while ($null -ne ($line = [Console]::ReadLine())) {
        $pair = $line.Split(' ', 5)
        if ($pair.Length -ne 5 -or !$voices.ContainsKey($pair[0])) { continue }
        while ($pending.Count -gt 0 -and $pending.Peek().IsCompleted) {
            [void]$pending.Dequeue()
        }
        if ($pending.Count -ge 3) { continue }

        $voice = $voices[$pair[0]]
        $rate = ([int]$pair[1]-100).ToString('+0;-0;0')
        $pitch = ([int]$pair[2]-100).ToString('+0;-0;0')
        $volume = [int]$pair[3]
        $sapiVolume = [Math]::Min(100,$volume)
        $bytes = [Convert]::FromBase64String($pair[4])
        $name = [Security.SecurityElement]::Escape($voice.Name)
        $text = [Security.SecurityElement]::Escape([Text.Encoding]::UTF8.GetString($bytes))
        $culture = $voice.Culture.Name
        $ssml = "<speak version='1.0' xmlns='http://www.w3.org/2001/10/synthesis' xml:lang='$culture'><voice name='$name'><prosody rate='$rate%' pitch='$pitch%' volume='$sapiVolume'>$text</prosody></voice></speak>"
        if ($timer.Elapsed.TotalSeconds -lt $busyUntil) { continue }
        if ($volume -le 100) {
            $pending.Enqueue($speaker.SpeakSsmlAsync($ssml))
            continue
        }
        if ($pending.Count -ne 0) { continue }
        $wave = New-Object IO.MemoryStream
        try {
            $boosted.SetOutputToWaveStream($wave)
            $boosted.SpeakSsml($ssml)
            $boosted.SetOutputToNull()
            $samples = $wave.ToArray()
            $duration = [DesktopCatWaveGain]::Apply($samples,$volume / 100.0)
            $player.Stream = New-Object IO.MemoryStream(,$samples)
            $player.Play()
            $busyUntil = $timer.Elapsed.TotalSeconds + $duration
        } finally {
            $wave.Dispose()
        }
    }
} finally {
    $player.Dispose()
    $boosted.Dispose()
    $speaker.Dispose()
}
