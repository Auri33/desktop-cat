Add-Type -AssemblyName System.Speech
$speaker = New-Object System.Speech.Synthesis.SpeechSynthesizer
$speaker.Rate = 5
$voices = @{}
foreach ($voice in $speaker.GetInstalledVoices()) {
    $language = $voice.VoiceInfo.Culture.TwoLetterISOLanguageName
    if ($voice.Enabled -and !$voices.ContainsKey($language)) {
        $voices[$language] = $voice.VoiceInfo
    }
}
$pending = New-Object 'System.Collections.Generic.Queue[System.Speech.Synthesis.Prompt]'
try {
    while ($null -ne ($line = [Console]::ReadLine())) {
        $pair = $line.Split(' ', 2)
        if ($pair.Length -ne 2 -or !$voices.ContainsKey($pair[0])) { continue }
        while ($pending.Count -gt 0 -and $pending.Peek().IsCompleted) {
            [void]$pending.Dequeue()
        }
        if ($pending.Count -ge 3) { continue }

        $voice = $voices[$pair[0]]
        $prompt = New-Object System.Speech.Synthesis.PromptBuilder($voice.Culture)
        $prompt.StartVoice($voice)
        $bytes = [Convert]::FromBase64String($pair[1])
        $prompt.AppendText([Text.Encoding]::UTF8.GetString($bytes))
        $prompt.EndVoice()
        $pending.Enqueue($speaker.SpeakAsync($prompt))
    }
} finally {
    $speaker.Dispose()
}
