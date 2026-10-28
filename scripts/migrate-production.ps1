param(
  [Parameter(Mandatory=$true)][string]$Project,
  [Parameter(Mandatory=$true)][string]$Database,
  [Parameter(Mandatory=$true)][string]$InputFile,
  [Parameter(Mandatory=$true)][string]$SourceSha256,
  [Parameter(Mandatory=$true)][string]$Report,
  [string]$Backup,
  [switch]$Apply
)
$ErrorActionPreference='Stop'
$repoRoot=Split-Path $PSScriptRoot -Parent
$java=if($env:JAVA_HOME){Join-Path $env:JAVA_HOME 'bin/java.exe'}else{'java'}
$jar=Join-Path $repoRoot 'target/guild-seed-finder-api-0.1.0-SNAPSHOT.jar'
if(!(Test-Path -LiteralPath $jar)){throw 'Build the API JAR with Java 25 LTS first'}
$arguments=@('-Dloader.main=com.burapa.guildseedfinder.migration.ProductionMigrationCli','-cp',$jar,'org.springframework.boot.loader.launch.PropertiesLauncher',
  '--project',$Project,'--database',$Database,'--input',(Resolve-Path -LiteralPath $InputFile).Path,'--sha256',$SourceSha256,
  '--report',[IO.Path]::GetFullPath($Report))
if($Backup){$arguments+=@('--backup',[IO.Path]::GetFullPath($Backup))}
if($Apply){$arguments+='--apply'}
& $java @arguments
exit $LASTEXITCODE
