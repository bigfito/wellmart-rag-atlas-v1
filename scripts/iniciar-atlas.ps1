[CmdletBinding()]
param(
    [string]$HostAtlas = $env:WELLMART_ATLAS_HOST
)

# RF-64. Separa el proceso de Atlas del .env que usa el laboratorio de Community.
$ErrorActionPreference = 'Stop'
$raiz = Split-Path -Parent $PSScriptRoot
$archivoHost = Join-Path $env:LOCALAPPDATA 'WellmartROC\atlas-host.txt'
if ([string]::IsNullOrWhiteSpace($HostAtlas) -and (Test-Path -LiteralPath $archivoHost)) {
    $HostAtlas = (Get-Content -Raw -LiteralPath $archivoHost).Trim()
}
if ($HostAtlas.Length -gt 253 -or $HostAtlas -notmatch '^([a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?\.)+mongodb\.net\z') {
    throw 'Indica el DNS SRV del cluster con -HostAtlas, sin URI, usuario ni puerto.'
}
if ([Net.NetworkInformation.IPGlobalProperties]::GetIPGlobalProperties().GetActiveTcpListeners().Port -contains 8081) {
    throw 'Puerto 8081 ocupado. Comprueba si Wellmart ROC ya esta en ejecucion.'
}

$local = @{}
foreach ($linea in Get-Content -LiteralPath (Join-Path $raiz '.env') -Encoding UTF8) {
    if ($linea -match '^\s*(POSTGRES_PORT|POSTGRES_DB|POSTGRES_COPILOT_USER|POSTGRES_COPILOT_PASSWORD|ANTHROPIC_API_KEY)\s*=(.*)$') {
        $local[$Matches[1]] = $Matches[2].Trim().Trim('"').Trim("'")
    }
}
foreach ($nombre in 'POSTGRES_COPILOT_PASSWORD','ANTHROPIC_API_KEY') {
    if ([string]::IsNullOrWhiteSpace($local[$nombre])) { throw "Falta $nombre en el .env local." }
}
if ($local.ContainsKey('POSTGRES_COPILOT_USER') -and $local['POSTGRES_COPILOT_USER'] -cne 'wellmart_copilot') {
    throw 'Se requiere el rol de lectura wellmart_copilot.'
}

Push-Location -LiteralPath $raiz
try {
    & .\mvnw.cmd -q -DskipTests package
    if ($LASTEXITCODE -ne 0) { throw 'No se pudo compilar Wellmart ROC.' }
    $jars = @(Get-ChildItem -Path '.\target\wellmart-rag-*.jar' -File)
    if ($jars.Count -ne 1) { throw 'Se necesita un unico JAR de Wellmart en target.' }
    & docker compose up -d --no-recreate --wait postgres fechas embeddings
    if ($LASTEXITCODE -ne 0) { throw 'Revisa PostgreSQL, fechas y embeddings en Docker Desktop.' }
} finally {
    Pop-Location
}

$directorio = Join-Path $raiz 'target\ejecucion-atlas'
New-Item -ItemType Directory -Path $directorio -Force | Out-Null
if (Test-Path -LiteralPath (Join-Path $directorio '.env')) {
    throw 'El directorio de ejecucion de Atlas debe estar libre de archivos .env.'
}
$inicio = New-Object System.Diagnostics.ProcessStartInfo
$inicio.UseShellExecute = $false
$inicio.WorkingDirectory = $directorio
$inicio.FileName = (Get-Command java.exe -CommandType Application | Select-Object -First 1).Source
$inicio.Arguments = '-jar "' + $jars[0].FullName + '"'
$variables = $inicio.EnvironmentVariables
foreach ($nombre in @($variables.Keys)) {
    if ($nombre -match '^(SPRING_|MONGO|WELLMART_|ANTHROPIC_|POSTGRES_|SERVER_|EMBEDDINGS_|JAVA_TOOL_OPTIONS|_JAVA_OPTIONS|JDK_JAVA_OPTIONS)') {
        $variables.Remove($nombre)
    }
}
foreach ($nombre in $local.Keys) { $variables[$nombre] = $local[$nombre] }
$variables['SPRING_PROFILES_ACTIVE'] = 'atlas'
$variables['SPRING_CONFIG_LOCATION'] = 'classpath:/'
$variables['WELLMART_ATLAS_HOST'] = $HostAtlas
$variables['SERVER_ADDRESS'] = '127.0.0.1'
$variables['SERVER_PORT'] = '8081'
$variables['LOGGING_LEVEL_ORG_MONGODB_DRIVER'] = 'ERROR'
$variables['LOGGING_LEVEL_CLOUD_BIGFITO_RAG_CONFIG_STARTUPLOGGER'] = 'WARN'

Write-Host "Atlas | $HostAtlas | wellmart | wellmart_app"
$clave = Read-Host 'Contrasena de wellmart_app en Atlas' -AsSecureString
try {
    if ($clave.Length -eq 0) { throw 'La contrasena no puede estar vacia.' }
    $credencial = New-Object System.Management.Automation.PSCredential('wellmart_app', $clave)
    $codificada = [Uri]::EscapeDataString($credencial.GetNetworkCredential().Password)
    $variables['MONGODB_URI'] = 'mongodb+srv://wellmart_app:' + $codificada + '@' + $HostAtlas + '/wellmart?authSource=admin&tls=true'
    $proceso = [System.Diagnostics.Process]::Start($inicio)
} finally {
    $variables.Clear()
    $local.Clear()
    $codificada = $null
    $credencial = $null
    $clave.Dispose()
}
Write-Host 'Wellmart ROC | http://127.0.0.1:8081/home | Ctrl+C para detener la aplicacion'
try {
    $proceso.WaitForExit()
    if ($proceso.ExitCode -ne 0) { throw 'El proceso de Wellmart ROC termino con error.' }
} finally {
    $proceso.Dispose()
}
