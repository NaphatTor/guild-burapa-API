param(
  [Parameter(Mandatory=$true)][string]$Master,
  [string]$Donations,
  [Parameter(Mandatory=$true)][string]$Mapping,
  [switch]$CheckEmulator,
  [switch]$Apply,
  [string]$Report
)
# Guild performance import. Default is an offline dry run. -CheckEmulator reads the loopback Emulator only;
# -Apply writes to the loopback Emulator only. There is deliberately no production mode in this script.
$ErrorActionPreference = 'Stop'
if (($CheckEmulator -or $Apply) -and $env:FIRESTORE_EMULATOR_HOST -ne '127.0.0.1:8083') { throw 'FIRESTORE_EMULATOR_HOST must be 127.0.0.1:8083' }
if ($env:GOOGLE_APPLICATION_CREDENTIALS) { throw 'Remove external credentials from this shell first.' }
$repoRoot = Split-Path $PSScriptRoot -Parent
$java = if ($env:JAVA_HOME) { Join-Path $env:JAVA_HOME 'bin/java.exe' } else { 'java' }
$jar = Join-Path $repoRoot 'target/guild-seed-finder-api-0.1.0-SNAPSHOT.jar'
if (!(Test-Path -LiteralPath $jar)) { throw 'Build the API JAR with Java 25 LTS first' }
$arguments = @('-Dloader.main=com.burapa.guildseedfinder.performance.PerformanceImportCli', '-cp', $jar, 'org.springframework.boot.loader.launch.PropertiesLauncher')
$arguments += @('--master', (Resolve-Path -LiteralPath $Master).Path, '--mapping', (Resolve-Path -LiteralPath $Mapping).Path)
if ($Donations) { $arguments += @('--donations', (Resolve-Path -LiteralPath $Donations).Path) }
if ($Report) { $arguments += @('--report', [System.IO.Path]::GetFullPath($Report)) }
if ($Apply) { $arguments += '--apply' } elseif ($CheckEmulator) { $arguments += '--emulator' }
& $java @arguments
exit $LASTEXITCODE
