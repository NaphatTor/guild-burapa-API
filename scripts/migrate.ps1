param(
  [Parameter(Mandatory=$true)][string[]]$InputFiles,
  [switch]$Apply,
  [switch]$CheckEmulator,
  [string]$Mappings,
  [string]$Report
)
$ErrorActionPreference='Stop'
$repoRoot=Split-Path $PSScriptRoot -Parent
$java=if($env:JAVA_HOME){Join-Path $env:JAVA_HOME 'bin/java.exe'}else{'java'}
$jar=Join-Path $repoRoot 'target/guild-seed-finder-api-0.1.0-SNAPSHOT.jar'
if(!(Test-Path -LiteralPath $jar)){throw 'Build the API JAR with Java 25 LTS first'}
$arguments=@('-Dloader.main=com.burapa.guildseedfinder.migration.MigrationCli','-cp',$jar,'org.springframework.boot.loader.launch.PropertiesLauncher')
foreach($inputFile in $InputFiles){$arguments+=@('--input',(Resolve-Path -LiteralPath $inputFile).Path)}
if($Mappings){$arguments+=@('--mappings',(Resolve-Path -LiteralPath $Mappings).Path)}
if($Report){$arguments+=@('--report',[System.IO.Path]::GetFullPath($Report))}
if($Apply){$arguments+='--apply'}elseif($CheckEmulator){$arguments+='--emulator'}
& $java @arguments
exit $LASTEXITCODE
