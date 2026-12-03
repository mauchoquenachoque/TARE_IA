param(
    [Parameter(Mandatory = $true)][string]$PrivateDirectory,
    [string]$KeyAlias = 'tareia'
)
$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path $PSScriptRoot -Parent
$privateRoot = [IO.Path]::GetFullPath($PrivateDirectory)
if ($privateRoot.StartsWith($projectRoot.TrimEnd('\','/') + [IO.Path]::DirectorySeparatorChar, [StringComparison]::OrdinalIgnoreCase) -or $privateRoot -eq $projectRoot) {
    throw 'Guarda la clave fuera del repositorio para separarla de las entregas de codigo.'
}
if (-not $env:JAVA_HOME) { throw 'Configura JAVA_HOME con el JDK utilizado por el proyecto.' }
$keytool = Join-Path $env:JAVA_HOME 'bin/keytool.exe'
if (-not (Test-Path -LiteralPath $keytool)) { throw 'No se encontro keytool en JAVA_HOME.' }
$keyPath = Join-Path $privateRoot 'tareia-release.p12'
$localProperties = Join-Path $projectRoot 'keystore.properties'
$recoveryProperties = Join-Path $privateRoot 'firma.properties'
if ((Test-Path -LiteralPath $keyPath) -or (Test-Path -LiteralPath $localProperties) -or (Test-Path -LiteralPath $recoveryProperties)) {
    throw 'Ya existe una clave o configuracion de firma. Reutilizala; este script nunca la sobrescribe.'
}
New-Item -ItemType Directory -Path $privateRoot -Force | Out-Null
$ownerSid = [Security.Principal.WindowsIdentity]::GetCurrent().User
$systemSid = [Security.Principal.SecurityIdentifier]::new('S-1-5-18')
$directoryAcl = Get-Acl -LiteralPath $privateRoot
$directoryAcl.SetAccessRuleProtection($true, $false)
foreach ($sid in @($ownerSid, $systemSid)) {
    $directoryAcl.AddAccessRule([Security.AccessControl.FileSystemAccessRule]::new(
        $sid, 'FullControl', 'ContainerInherit,ObjectInherit', 'None', 'Allow'))
}
Set-Acl -LiteralPath $privateRoot -AclObject $directoryAcl
$random = [Security.Cryptography.RandomNumberGenerator]::Create()
$passwordBytes = New-Object byte[] 32
$random.GetBytes($passwordBytes)
$random.Dispose()
$password = [Convert]::ToBase64String($passwordBytes)
$propertiesText = "storeFile=$($keyPath.Replace('\','/'))`nstoreType=PKCS12`nstorePassword=$password`nkeyAlias=$KeyAlias`nkeyPassword=$password`n"
# Recuperacion local antes de generar; nunca imprimir contenido de estos archivos.
[IO.File]::WriteAllText($recoveryProperties, $propertiesText, [Text.UTF8Encoding]::new($false))
$env:TAREIA_INIT_KEYSTORE_PASSWORD = $password
try {
    & $keytool -genkeypair -keystore $keyPath -storetype PKCS12 -alias $KeyAlias -keyalg RSA -keysize 3072 -validity 10000 -dname 'CN=TARE-IA, OU=Android, O=TARE-IA' -storepass:env TAREIA_INIT_KEYSTORE_PASSWORD -keypass:env TAREIA_INIT_KEYSTORE_PASSWORD
    if ($LASTEXITCODE -ne 0) { throw 'No se pudo generar la clave. Revisa los archivos locales antes de reintentar.' }
    [IO.File]::WriteAllText($localProperties, $propertiesText, [Text.UTF8Encoding]::new($false))
    $fileAcl = Get-Acl -LiteralPath $localProperties
    $fileAcl.SetAccessRuleProtection($true, $false)
    foreach ($sid in @($ownerSid, $systemSid)) {
        $fileAcl.AddAccessRule([Security.AccessControl.FileSystemAccessRule]::new($sid, 'FullControl', 'Allow'))
    }
    Set-Acl -LiteralPath $localProperties -AclObject $fileAcl
    [IO.File]::WriteAllText((Join-Path $privateRoot '.gitignore'), "*`n", [Text.UTF8Encoding]::new($false))
    [IO.File]::WriteAllText((Join-Path $privateRoot 'LEEME.txt'), "CLAVE PRIVADA DE FIRMA TARE-IA`r`nConservar tareia-release.p12 y firma.properties en una copia privada segura.`r`nNo subir esta carpeta a Git ni incluirla en el ZIP de la aplicacion.`r`nNo regenerar la clave por cada PC. Para compilar en otra PC, trasladar de forma privada la misma clave y configurar su ruta local.`r`n", [Text.UTF8Encoding]::new($false))
    Write-Output 'Firma release creada. Contraseñas guardadas solo en archivos locales privados; no se imprimen.'
} finally {
    Remove-Item Env:TAREIA_INIT_KEYSTORE_PASSWORD -ErrorAction SilentlyContinue
    $password = $null
    $propertiesText = $null
    [Array]::Clear($passwordBytes, 0, $passwordBytes.Length)
}
