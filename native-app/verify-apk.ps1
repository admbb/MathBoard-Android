param(
    [Parameter(Mandatory)][string]$Apk,
    [string]$BuildTools = "$env:ANDROID_HOME/build-tools/36.0.0"
)
$ErrorActionPreference = 'Stop'
$path = (Resolve-Path -LiteralPath $Apk).Path
& "$BuildTools/zipalign" -c -P 16 -v 4 $path | Select-String 'Verification|BAD|\.so '
if ($LASTEXITCODE) { throw 'Invalid APK ZIP alignment' }

$zip = [IO.Compression.ZipFile]::OpenRead($path)
try {
    $libs = @($zip.Entries | Where-Object { $_.FullName -match '^lib/arm64-v8a/[^/]+\.so$' })
    if (!$libs.Count) { throw 'Missing arm64-v8a libraries' }
    foreach ($required in @('libink.so', 'libmathboard_core.so', 'libmathboard_vl.so')) {
        if ($required -notin $libs.Name) { throw "Missing arm64-v8a/$required" }
    }
    $bad = @()
    foreach ($entry in $libs) {
        if ($entry.CompressedLength -ne $entry.Length) { throw "Compressed library: $($entry.Name)" }
        $reader = [IO.BinaryReader]::new($entry.Open())
        try {
            $header = $reader.ReadBytes(64)
            if ([BitConverter]::ToUInt32($header,0) -ne 0x464c457f -or $header[4] -ne 2 -or
                $header[5] -ne 1 -or [BitConverter]::ToUInt16($header,18) -ne 183) {
                throw "Expected little-endian ELF64 AArch64: $($entry.Name)"
            }
            $start = [BitConverter]::ToUInt64($header,32)
            $size = [BitConverter]::ToUInt16($header,54)
            $count = [BitConverter]::ToUInt16($header,56)
            if ($start -lt 64 -or $start -gt 1MB -or $size -lt 56 -or
                $start + $size * $count -gt $entry.Length) { throw 'Invalid program headers' }
            $null = $reader.ReadBytes([int]$start - 64)
            $loads = @()
            for ($i=0; $i -lt $count; $i++) {
                $ph = $reader.ReadBytes($size)
                if ([BitConverter]::ToUInt32($ph,0) -ne 1) { continue }
                $align = [BitConverter]::ToUInt64($ph,48)
                $offset = [BitConverter]::ToUInt64($ph,8)
                $address = [BitConverter]::ToUInt64($ph,16)
                $loads += $align
                if ($align -lt 16384 -or ($align -band ($align-1)) -ne 0 -or
                    ($offset % 16384) -ne ($address % 16384)) { $bad += $entry.Name }
            }
            if (!$loads.Count) { throw "No PT_LOAD: $($entry.Name)" }
            Write-Output "$($entry.Name) PT_LOAD $loads"
        } finally { $reader.Dispose() }
    }
    if ($bad.Count) { throw "Invalid ELF alignment: $(($bad | Sort-Object -Unique) -join ', ')" }
} finally { $zip.Dispose() }

# The WorkManager startup provider creates this Room class reflectively before the UI.
# Check the packaged DEX, since merely keeping the class name is insufficient.
$analyzer = Join-Path $env:ANDROID_HOME 'cmdline-tools/latest/bin/apkanalyzer'
if ($IsWindows) { $analyzer += '.bat' }
if (!(Test-Path -LiteralPath $analyzer)) {
    $analyzer = (Get-Command apkanalyzer -ErrorAction Stop).Source
}
$database = & $analyzer dex code --class androidx.work.impl.WorkDatabase_Impl $path
if ($LASTEXITCODE -or !($database -match '^\.method public (?:\w+ )*<init>\(\)V\s*$')) {
    throw 'Missing public WorkDatabase_Impl() constructor. WorkManager cannot start.'
}
Write-Output 'WorkManager startup constructor verified'
