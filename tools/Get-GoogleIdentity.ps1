param(
    [string]$ApkPath,
    [string]$AndroidSdkRoot = $env:ANDROID_HOME
)
$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path $PSScriptRoot -Parent
if (-not $ApkPath) { $ApkPath = Join-Path $projectRoot 'app/build/outputs/apk/debug/app-debug.apk' }
if (-not $AndroidSdkRoot) { $AndroidSdkRoot = $env:ANDROID_SDK_ROOT }
if (-not $AndroidSdkRoot) { throw 'Configura ANDROID_HOME o indica -AndroidSdkRoot.' }
if (-not (Test-Path -LiteralPath $ApkPath -PathType Leaf)) { throw 'Compila primero el APK que deseas verificar o indica -ApkPath.' }
$buildToolsRoot = Join-Path $AndroidSdkRoot 'build-tools'
$signer = Get-ChildItem -LiteralPath $buildToolsRoot -Directory |
    Where-Object { $_.Name -match '^\d+\.\d+\.\d+$' } |
    Sort-Object { [version]$_.Name } -Descending |
    ForEach-Object { Join-Path $_.FullName 'apksigner.bat' } |
    Where-Object { Test-Path -LiteralPath $_ } | Select-Object -First 1
if (-not $signer) { throw 'No se encontro apksigner en Android SDK build-tools.' }
$certificateOutput = & $signer verify --print-certs $ApkPath 2>&1
if ($LASTEXITCODE -ne 0) { throw 'No se pudo verificar la firma del APK indicado.' }
$sha1 = [regex]::Match(($certificateOutput -join "`n"), 'certificate SHA-1 digest: ([0-9a-fA-F]+)').Groups[1].Value.ToUpperInvariant()
$sha256 = [regex]::Match(($certificateOutput -join "`n"), 'certificate SHA-256 digest: ([0-9a-fA-F]+)').Groups[1].Value.ToUpperInvariant()
if (-not $sha1 -or -not $sha256) { throw 'El APK no contiene un certificado de firma reconocible.' }
$config = Get-Content -LiteralPath (Join-Path $projectRoot 'app/google-services.json') -Raw | ConvertFrom-Json
$package = 'com.tareia.app'
$client = @($config.client | Where-Object { $_.client_info.android_client_info.package_name -eq $package })
if ($client.Count -ne 1) { throw 'La configuracion Firebase no contiene exactamente una entrada para com.tareia.app.' }
$webClients = @($client[0].oauth_client | Where-Object { $_.client_type -eq 3 })
$androidClients = @($client[0].oauth_client | Where-Object { $_.client_type -eq 1 -and $_.android_info.package_name -eq $package })
$certificateMatches = @($androidClients | Where-Object { ($_.android_info.certificate_hash -replace ':','').ToUpperInvariant() -eq $sha1 })
function Format-Fingerprint([string]$value) { return ([regex]::Matches($value, '..').Value -join ':') }
[ordered]@{
    ProjectId = $config.project_info.project_id
    PackageName = $package
    ApkSHA1 = Format-Fingerprint $sha1
    ApkSHA256 = Format-Fingerprint $sha256
    HasWebOAuthClient = $webClients.Count -gt 0
    AndroidOAuthClientsInFile = $androidClients.Count
    ApkCertificateListedInFile = $certificateMatches.Count -gt 0
    RemoteConfigurationVerified = $false
    Note = 'Contrastar estas huellas con Firebase y OAuth. El JSON local no acredita por si solo el estado de la consola. No registrar telefonos individuales. Para distribucion, reutilizar la firma release.'
} | ConvertTo-Json
