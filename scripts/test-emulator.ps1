param(
  [string]$MavenSettings,
  [switch]$FullVerify
)
$ErrorActionPreference = 'Stop'
if ($env:FIRESTORE_EMULATOR_HOST -ne '127.0.0.1:8083' -or $env:FIREBASE_AUTH_EMULATOR_HOST -ne '127.0.0.1:9098') {
  throw 'Start the existing Auth/Firestore Emulator Suite first; exact loopback ports 8083/9098 required.'
}
if ($env:GOOGLE_APPLICATION_CREDENTIALS) { throw 'Remove external credentials from this test shell first.' }
if (!$env:JAVA_HOME -or !((Get-Content -LiteralPath "$env:JAVA_HOME/release") -match '^JAVA_VERSION="25\.')) {
  throw 'JAVA_HOME must point to Java 25 LTS.'
}
$env:RUN_TRANSACTION_EMULATOR_TEST = 'true'
$env:RUN_PERFORMANCE_EMULATOR_TEST = 'true'
$env:RUN_FIREBASE_LIVE_SMOKE = 'false'
$env:RUN_MIGRATION_EMULATOR_TEST = if ($FullVerify) { 'true' } else { 'false' }
$env:RUN_BACKUP_RESTORE_EMULATOR_TEST = if ($FullVerify) { 'true' } else { 'false' }
$arguments = @('-ntp')
if ($MavenSettings) { $arguments += @('-gs', $MavenSettings, '-s', $MavenSettings) }
$arguments += if ($FullVerify) { @('clean', 'verify') } else { @('-Dtest=TransactionTargetTest,TransactionEmulatorTest,GuildLeaguePerformanceEmulatorTest', 'test') }
Push-Location (Split-Path $PSScriptRoot -Parent)
try { & mvn.cmd @arguments; $result = $LASTEXITCODE } finally { Pop-Location }
exit $result
