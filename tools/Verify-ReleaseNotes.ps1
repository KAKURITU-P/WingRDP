param(
    [Parameter(Mandatory)][string]$Tag,
    [Parameter(Mandatory)][string]$Markdown,
    [string]$Repo = 'KAKURITU-P/WingRDP'
)
$ErrorActionPreference = 'Stop'
$path = (Resolve-Path -LiteralPath $Markdown).Path
$bytes = [IO.File]::ReadAllBytes($path)
$strict = [Text.UTF8Encoding]::new($false, $true)
try {
    $text = $strict.GetString($bytes)
} catch {
    throw "Not valid UTF-8: $path"
}
if ($text.Contains([char]0xFFFD)) {
    throw "U+FFFD replacement character found: $path"
}

# Never print or persist the token.
$token = $env:GH_TOKEN
if (-not $token) {
    $env:GIT_TERMINAL_PROMPT = '0'
    $env:GCM_INTERACTIVE = 'Never'
    $cred = "protocol=https`nhost=github.com`n`n" | git credential fill 2>$null
    $token = ($cred | Where-Object { $_ -match '^password=' } | Select-Object -First 1) -replace '^password=',''
}
if (-not $token) {
    throw 'GitHub token is unavailable (set GH_TOKEN or configure a git credential)'
}

$headers = @{
    Authorization = "Bearer $token"
    Accept = 'application/vnd.github+json'
    'User-Agent' = 'WingRDP-release-verify'
}
$release = Invoke-RestMethod `
    -Uri "https://api.github.com/repos/$Repo/releases/tags/$Tag" `
    -Headers $headers
if ($release.body -ne $text) {
    throw "Published body for $Tag does not match $path"
}
"OK: $Tag body matches $path ($($text.Length) chars, no replacement characters)"
