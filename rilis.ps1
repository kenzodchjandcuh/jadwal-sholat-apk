param(
  [Parameter(Mandatory = $true, Position = 0)]
  [string]$Version,

  [Parameter(Position = 1)]
  [string]$Note = "Perbaikan dan pembaruan fitur.",

  [switch]$RequireNative,

  [string]$ApkUrl = "",

  [string]$ApkNote = "",

  [int]$MinNativeVersion = 0
)

$ErrorActionPreference = "Stop"

# Bersihkan awalan "v" jika pengguna mengetik misalnya "v1.0.7"
$cleanVersion = $Version.Trim() -replace "^[vV]", ""
if (-not ($cleanVersion -match "^\d+\.\d+\.\d+")) {
  Write-Host "Format versi tidak valid: '$Version'. Contoh penggunaan: .\rilis.ps1 1.0.7 `"Perbaikan bug`"" -ForegroundColor Red
  exit 1
}

$rootDir = Split-Path -Parent $MyInvocation.MyCommand.Path
$publicDir = Join-Path $rootDir "public"
$indexFile = Join-Path $publicDir "index.html"
$versionFile = Join-Path $rootDir "version.json"
$zipFile = Join-Path $rootDir "update.zip"

if (-not (Test-Path $indexFile)) { throw "File tidak ditemukan: $indexFile" }
if (-not (Test-Path $versionFile)) { throw "File tidak ditemukan: $versionFile" }

$utf8NoBom = New-Object System.Text.UTF8Encoding($false)

# 1. Perbarui APP_VERSION di public/index.html
Write-Host "[1/4] Memperbarui APP_VERSION di public/index.html -> $cleanVersion" -ForegroundColor Cyan
$html = [System.IO.File]::ReadAllText($indexFile, $utf8NoBom)
$pattern = 'const APP_VERSION = "[^"]+";'
if ($html -notmatch $pattern) {
  throw "Baris 'const APP_VERSION = ...' tidak ditemukan di public/index.html"
}
$updatedHtml = [regex]::Replace($html, $pattern, "const APP_VERSION = `"$cleanVersion`";", 1)
[System.IO.File]::WriteAllText($indexFile, $updatedHtml, $utf8NoBom)

# 2. Buat update.zip dengan tar.exe agar path memakai "/" (wajib untuk Capacitor Updater Android)
Write-Host "[2/4] Membuat update.zip dengan format POSIX (/) ..." -ForegroundColor Cyan
if (Test-Path $zipFile) { Remove-Item $zipFile -Force }

$items = Get-ChildItem -Path $publicDir -Force | Where-Object { $_.Name -ne ".DS_Store" } | ForEach-Object { $_.Name }
if (-not $items -or $items.Count -eq 0) {
  throw "Folder public/ kosong."
}

$tarArgs = @("-a", "-c", "-f", $zipFile, "-C", $publicDir) + $items
& tar.exe @tarArgs
if ($LASTEXITCODE -ne 0) {
  throw "tar.exe gagal membuat update.zip (exit code: $LASTEXITCODE)"
}

# Verifikasi tidak ada path backslash "\" di dalam zip
Add-Type -AssemblyName System.IO.Compression.FileSystem
$zip = [System.IO.Compression.ZipFile]::OpenRead($zipFile)
try {
  $badEntries = $zip.Entries | Where-Object { $_.FullName -like "*\*" }
  if ($badEntries) {
    throw "Ditemukan path backslash di dalam update.zip: $($badEntries.FullName -join ', ')"
  }
  $entryCount = $zip.Entries.Count
} finally {
  $zip.Dispose()
}

# 3. Hitung SHA-256 huruf kecil (64 karakter)
Write-Host "[3/4] Menghitung SHA-256 checksum update.zip ..." -ForegroundColor Cyan
$checksum = (Get-FileHash -Path $zipFile -Algorithm SHA256).Hash.ToLower()
if ($checksum.Length -ne 64) {
  throw "Panjang checksum SHA-256 tidak valid: $($checksum.Length)"
}

# 4. Perbarui version.json (pertahankan URL yang sudah ada)
Write-Host "[4/4] Memperbarui version.json ..." -ForegroundColor Cyan
$existing = [System.IO.File]::ReadAllText($versionFile, $utf8NoBom) | ConvertFrom-Json
$releaseUrl = if ($existing.url) {
  [string]$existing.url
} else {
  "https://github.com/kenzodchjandcuh/jadwal-sholat-apk/releases/latest/download/update.zip"
}

$newVersionObj = [ordered]@{
  version  = $cleanVersion
  url      = $releaseUrl
  checksum = $checksum
  note     = $Note
}

# Pertahankan / isi info APK native bila diperlukan untuk pengguna APK lama
$finalRequireNative = if ($RequireNative.IsPresent) {
  $true
} elseif ($null -ne $existing.requireNative) {
  [bool]$existing.requireNative
} else {
  $false
}

$finalApkUrl = if ($ApkUrl) {
  $ApkUrl.Trim()
} elseif ($existing.apkUrl) {
  [string]$existing.apkUrl
} elseif ($finalRequireNative) {
  "https://github.com/kenzodchjandcuh/jadwal-sholat-apk/releases/latest"
} else {
  ""
}

$finalApkNote = if ($ApkNote) {
  $ApkNote.Trim()
} elseif ($existing.apkNote) {
  [string]$existing.apkNote
} else {
  ""
}

$finalMinNativeVersion = if ($MinNativeVersion -gt 0) {
  $MinNativeVersion
} elseif ($null -ne $existing.minNativeVersion -and [int]$existing.minNativeVersion -gt 0) {
  [int]$existing.minNativeVersion
} else {
  1
}

if ($finalRequireNative) {
  $newVersionObj.requireNative = $true
  $newVersionObj.minNativeVersion = $finalMinNativeVersion
  if ($finalApkUrl) { $newVersionObj.apkUrl = $finalApkUrl }
  if ($finalApkNote) { $newVersionObj.apkNote = $finalApkNote }
}

$jsonText = $newVersionObj | ConvertTo-Json -Depth 4
[System.IO.File]::WriteAllText($versionFile, $jsonText + "`n", $utf8NoBom)

$zipSizeMB = [Math]::Round((Get-Item $zipFile).Length / 1MB, 2)

Write-Host ""
Write-Host "SELESAI! Rilis OTA v$cleanVersion siap." -ForegroundColor Green
Write-Host "  - update.zip : $zipSizeMB MB ($entryCount entri, format '/' aman)"
Write-Host "  - checksum   : $checksum"
Write-Host "  - note       : $Note"
Write-Host ""
Write-Host "Langkah terakhir:" -ForegroundColor Yellow
Write-Host "  1. Upload update.zip ke GitHub Releases (tag: v$cleanVersion, nama file: update.zip)"
Write-Host "  2. Jalankan perintah berikut:"
Write-Host "     git add version.json update.zip public/index.html"
Write-Host "     git commit -m `"Rilis OTA v$cleanVersion`""
Write-Host "     git push origin main"
