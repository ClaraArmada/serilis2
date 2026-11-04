param(
    [Parameter(Mandatory=$true)][string]$Label,
    [string[]]$ToolArguments = @(),
    [switch]$Gradle,
    [string]$ClientLaunchFile = '',
    [string]$ReportDirectory = 'build/reports/terrain-systems-2026-10-25'
)
$ErrorActionPreference = 'Stop'
$root = (Resolve-Path "$PSScriptRoot/..").Path
$reports = Join-Path $root $ReportDirectory
New-Item -ItemType Directory -Force $reports | Out-Null
$info = [System.Diagnostics.ProcessStartInfo]::new()
$clientLaunch = if ($ClientLaunchFile) {Get-Content -LiteralPath (Join-Path $root $ClientLaunchFile) -Raw | ConvertFrom-Json} else {$null}
if ($clientLaunch -and $Gradle) {throw 'Choose a prepared client or Gradle, not both.'}
$info.FileName = if ($clientLaunch) {$clientLaunch.executable} elseif ($Gradle) { 'C:\Windows\System32\cmd.exe' } else { 'C:\Program Files\Git\bin\bash.exe' }
$info.WorkingDirectory = $root
if ($clientLaunch) {$info.WorkingDirectory = $clientLaunch.directory}
$info.UseShellExecute = $false
$info.CreateNoWindow = $true
$info.RedirectStandardOutput = $true
$info.RedirectStandardError = $true
$info.Environment['JAVA_TOOL_OPTIONS'] = '-XX:ActiveProcessorCount=2 -XX:MaxDirectMemorySize=256m -XX:ReservedCodeCacheSize=128m -Xss512k'
if ($clientLaunch) {
    foreach ($property in $clientLaunch.environment.PSObject.Properties) {$info.Environment[$property.Name]=$property.Value}
} elseif ($Gradle) {
    $info.Environment['JDK_JAVA_OPTIONS'] = '-Xmx1g'
    $info.Environment['JAVA_HOME'] = 'C:\Users\user\.gradle\jdks\eclipse_adoptium-25-amd64-windows.2'
    $info.ArgumentList.Add('/d')
    $info.ArgumentList.Add('/c')
    $info.ArgumentList.Add('gradlew.bat')
} else { $info.ArgumentList.Add('tools/preview.sh') }
$launchArguments = if ($clientLaunch) {$clientLaunch.arguments} else {$ToolArguments}
foreach ($argument in $launchArguments) { $info.ArgumentList.Add($argument) }
$process = [System.Diagnostics.Process]::new()
$process.StartInfo = $info
[void]$process.Start()
$stdout = $process.StandardOutput.ReadToEndAsync()
$stderr = $process.StandardError.ReadToEndAsync()
$peakWorking = 0L
$peakPrivate = 0L
$stopped = $false
$timer = [System.Diagnostics.Stopwatch]::StartNew()
try { while (!$process.HasExited) {
    $candidates = @(Get-CimInstance Win32_Process -Filter "Name='java.exe' OR Name='javac.exe' OR Name='bash.exe' OR Name='cmd.exe'")
    $ids = [System.Collections.Generic.HashSet[int]]::new()
    [void]$ids.Add($process.Id)
    do {
        $added = $false
        foreach ($candidate in $candidates) {
            if ($ids.Contains([int]$candidate.ParentProcessId) -and $ids.Add([int]$candidate.ProcessId)) { $added = $true }
        }
    } while ($added)
    $working = 0L
    $private = 0L
    foreach ($id in $ids) {
        $child = Get-Process -Id $id -ErrorAction SilentlyContinue
        if ($null -ne $child) { $working += $child.WorkingSet64; $private += $child.PrivateMemorySize64 }
    }
    $peakWorking = [Math]::Max($peakWorking, $working)
    $peakPrivate = [Math]::Max($peakPrivate, $private)
    if ([Math]::Max($working, $private) -gt 3.75GB) {
        $stopped = $true
        $process.Kill($true)
        break
    }
    Start-Sleep -Milliseconds 500
} } catch {
    if (!$process.HasExited) { $process.Kill($true) }
    throw
}
$process.WaitForExit()
$output = $stdout.GetAwaiter().GetResult()
$errors = $stderr.GetAwaiter().GetResult()
[System.IO.File]::WriteAllText((Join-Path $reports "$Label.log"), $output + "`n" + $errors)
$summary = [ordered]@{
    label=$Label; arguments=$ToolArguments; exitCode=$process.ExitCode; memoryStopped=$stopped
    seconds=[Math]::Round($timer.Elapsed.TotalSeconds, 2)
    peakWorkingSetMiB=[Math]::Round($peakWorking/1MB, 1)
    peakPrivateMiB=[Math]::Round($peakPrivate/1MB, 1)
    heapLimitMiB=$(if ($clientLaunch) {$clientLaunch.heapLimitMiB} elseif ($Gradle) {1024} else {2048}); stopThresholdMiB=3840; pollingMilliseconds=500
    launchKind=$(if ($clientLaunch) {'prepared-client'} elseif ($Gradle) {'gradle'} else {'offline-preview'})
}
$summary | ConvertTo-Json -Depth 4 | Set-Content -LiteralPath (Join-Path $reports "$Label.memory.json")
$summary | ConvertTo-Json -Depth 4 -Compress
($output -split "\r?\n") | Select-Object -Last 24 | Write-Output
if ($stopped) { throw 'Preview stopped before the 4 GiB memory limit.' }
if ($process.ExitCode -ne 0 -or ($output + $errors) -match '(?m)(error:|^Exception in thread|^Error:)') { exit 1 }
$global:LASTEXITCODE = 0
