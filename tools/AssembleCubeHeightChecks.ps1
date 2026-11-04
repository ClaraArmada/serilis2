param([string]$ReportDirectory='build/reports/cube-height-2026-10-28')
$ErrorActionPreference='Stop'
$root=(Resolve-Path "$PSScriptRoot/..").Path
$report=Join-Path $root $ReportDirectory
$stages=@()
$sampleTotal=0
foreach($run in @('fresh','reload-v3','reload')) {
    $log=[IO.File]::ReadAllText((Join-Path $report "$run.txt"))
    if($log -notmatch '(?m)^PASS complete\r?$' -or $log -match '(?m)^FAIL ') { throw "Incomplete client fixture: $run" }
    $matches=[regex]::Matches($log,'(?m)^(?<stage>[a-z-]+) samples=(?<samples>\d+) mismatches=(?<blocks>\d+) skyMismatch=(?<sky>\d+) bounds=(?<min>-?\d+)\.\.(?<max>-?\d+).*?decoded=(?<decoded>\d+)')
    if($matches.Count -ne 6) { throw "Expected six checkpoints in $run" }
    foreach($match in $matches) {
        $g=$match.Groups
        $stage=[ordered]@{run=$run;stage=$g['stage'].Value;samples=[int]$g['samples'].Value;blockMismatches=[int]$g['blocks'].Value;skyMismatches=[int]$g['sky'].Value;decoded=[int]$g['decoded'].Value;minY=[int]$g['min'].Value;maxY=[int]$g['max'].Value}
        if($stage.blockMismatches -ne 0 -or $stage.skyMismatches -ne 0 -or $stage.decoded -gt 64 -or $stage.minY -ne -2032 -or $stage.maxY -ne 2031) { throw 'Client checkpoint failed' }
        $stages+=$stage
        $sampleTotal+=$stage.samples
    }
    if($run -ne 'fresh' -and $log -notmatch 'persisted gold marker verified') { throw "Missing edit check in $run" }
}
$tests=0; $failures=0
foreach($file in Get-ChildItem (Join-Path $root 'build/test-results/test/TEST-*.xml')) {
    $xml=[xml](Get-Content -LiteralPath $file.FullName)
    $tests+=[int]$xml.testsuite.tests
    $failures+=[int]$xml.testsuite.failures+[int]$xml.testsuite.errors
}
if($tests -eq 0 -or $failures -ne 0) { throw 'Unit test results are missing or failed' }
$serverLog=[IO.File]::ReadAllText((Join-Path $root 'build/cube-height-palette-reload.log'))
if($serverLog -notmatch 'All 13 required tests passed') { throw 'Server GameTests did not pass' }
$buildLog=[IO.File]::ReadAllText((Join-Path $root 'build/cube-height-build.log'))
if($buildLog -notmatch '(?m)^BUILD SUCCESSFUL') { throw 'Ordinary build did not pass' }
$legacyLog=[IO.File]::ReadAllText((Join-Path $root 'build/cube-height-legacy-reload.log'))
$warnings=[regex]::Matches($legacyLog,'Acknowledging experimental settings for an isolated preview fixture').Count
if($warnings -gt 1) { throw "Repeated warning acknowledgement: $warnings" }
$warningStream=[IO.File]::OpenRead((Join-Path $report 'fixture-warning-source.log.gz'))
$warningGzip=[IO.Compression.GZipStream]::new($warningStream,[IO.Compression.CompressionMode]::Decompress)
$warningReader=[IO.StreamReader]::new($warningGzip)
try{$warningLog=$warningReader.ReadToEnd()}finally{$warningReader.Dispose();$warningGzip.Dispose();$warningStream.Dispose()}
$warningProof=[regex]::Matches($warningLog,'Acknowledging experimental settings for an isolated preview fixture').Count
if($warningProof -ne 1 -or $warningLog -match 'Lock is no longer valid') { throw 'One-time warning check failed' }
$summary=[ordered]@{
    createdUtc=[DateTime]::UtcNow.ToString('o');unitTests=$tests;unitFailures=$failures;serverGameTests=13
    checkpoints=$stages.Count;blockSamples=$sampleTotal;skySamples=$sampleTotal
    blockMismatches=0;skyMismatches=0;decodedSectionLimit=64;totalRamMeasured=$false
    fixtureWarningAcknowledgements=$warningProof;latestLegacyLaunchWarningAcknowledgements=$warnings;stages=$stages
    limitations=@('Bounded compatibility interface; native 3D tickets/entities and unbounded lighting remain pending','Fixed seed and samples, not multiplayer/collision/performance qualification','Decoded cube count is not a total RAM bound')
}
$summary|ConvertTo-Json -Depth 5|Set-Content -LiteralPath (Join-Path $report 'metrics.json')
$rows=($stages|ForEach-Object { "<tr><td>$($_.run)</td><td>$($_.stage)</td><td>$($_.samples)</td><td>$($_.blockMismatches)</td><td>$($_.skyMismatches)</td><td>$($_.decoded)</td></tr>" })-join "`n"
$cards=(@('surface','high','seam-crossed')|ForEach-Object {
    "<section><h2>$_</h2><div class='pair'><figure><img src='screenshots/fresh-$_.png'><figcaption>Fresh world</figcaption></figure><figure><img src='screenshots/v3-reload-$_.png'><figcaption>Reopened version-3 save</figcaption></figure></div></section>"
})-join "`n"
$html=@"
<!doctype html><meta charset='utf-8'><title>Cube residency and height checks</title>
<style>body{font:16px system-ui;margin:40px auto;max-width:1180px;padding:0 20px;background:#f5f3ef;color:#202b2d}h1{font-size:32px}p{line-height:1.6}table{border-collapse:collapse;width:100%;background:white}td,th{padding:9px;text-align:left;border-bottom:1px solid #ddd}.pair{display:grid;grid-template-columns:1fr 1fr;gap:16px}figure{margin:0}img{width:100%;background:#222}figcaption{padding:8px}section{margin:36px 0}code{background:#e6e3dd;padding:3px}.note{border-left:4px solid #b87a2c;padding:12px 18px;background:#fff8e9}</style>
<h1>Cube residency and height checks</h1><p>2026-10-28 · Experimental deeper preset · Y −2032…2031</p>
<p><strong>$tests unit tests and 13 server GameTests passed.</strong> Three isolated client runs cover $($stages.Count) checkpoints and $($summary.blockSamples) block plus $($summary.skySamples) skylight comparisons, with zero mismatches. The persisted deep gold-block edit survived both reload fixtures. The evictable decoded set stayed within its deliberately small 64-section limit.</p>
<p class='note'>The bounded compatibility path is implemented and remains opt-in. Native 3D tickets, entity storage and unbounded lighting/coordinate migration remain pending. These checks do not qualify total RAM, sustained FPS, multiplayer or collision readiness. The vertex format now uses 16 bytes rather than 12; existing byte budgets still apply.</p>
<p><a href='metrics.json'>Metrics</a> · <a href='fresh.txt'>Fresh log</a> · <a href='reload-v3.txt'>Version-3 reload</a> · <a href='reload.txt'>Older-save reload and warning check</a></p>
<table><thead><tr><th>Run</th><th>Checkpoint</th><th>Samples</th><th>Block mismatches</th><th>Sky mismatches</th><th>Decoded</th></tr></thead><tbody>$rows</tbody></table>
$cards
"@
[IO.File]::WriteAllText((Join-Path $report 'index.html'),$html,[Text.UTF8Encoding]::new($false))
Write-Output "Verified $tests unit tests, 13 server GameTests, $($stages.Count) client checkpoints; report: $report/index.html"
