param([string]$ReportDirectory='build/reports/terrain-bugs-2026-10-30')
$ErrorActionPreference='Stop'
$taskRoot=(Resolve-Path "$PSScriptRoot/..").Path
$taskReport=Join-Path $taskRoot $ReportDirectory
$baseline=Get-Content (Join-Path $taskReport 'preview-row-512/metrics.json') -Raw | ConvertFrom-Json
$fixed=Get-Content (Join-Path $taskReport 'preview-fixed-512/metrics.json') -Raw | ConvertFrom-Json
$default=Get-Content (Join-Path $taskReport 'preview-default-256/metrics.json') -Raw | ConvertFrom-Json
if($baseline.checksum -ne $fixed.checksum -or $fixed.samples -ne 131072){throw 'Preview data parity failed'}
if((Get-FileHash (Join-Path $taskReport 'preview-row-512/final.png')).Hash -ne
    (Get-FileHash (Join-Path $taskReport 'preview-fixed-512/final.png')).Hash){throw 'Final image parity failed'}
foreach($scene in @('travel-deep','travel-regular')) {
    $log=Get-Content (Join-Path $taskReport "$scene/render.txt") -Raw
    if($log -notmatch 'PASS completed capture' -or $log -match 'FAIL|wrong=[1-9]'){throw "Rendering fixture failed: $scene"}
    foreach($name in @('01-lod-on','02-lod-off','03-turned','04-high-window','05-seam-east','06-seam-crossed')) {
        if($log -notmatch [regex]::Escape($name)){throw "Missing scene: $scene/$name"}
        if(!(Test-Path (Join-Path $taskReport "$scene/screenshots/$name.png"))){throw "Missing screenshot: $scene/$name"}
    }
}
$ui=Get-Content (Join-Path $taskReport 'preview-ui/preview-ui.txt') -Raw
if($ui -match '\bFAIL\b'){throw 'Creation preview fixture reported a failure'}
foreach($pass in @('viewReuse PASS','replacement PASS','PASS closed active preview')) {
    if(!$ui.Contains($pass)){throw "Missing UI check: $pass"}
}
$tests=0;$failures=0;$errors=0
foreach($file in Get-ChildItem (Join-Path $taskRoot 'build/test-results/test') -Filter 'TEST-*.xml') {
    [xml]$xml=Get-Content $file.FullName
    $tests += [int]$xml.testsuite.tests;$failures += [int]$xml.testsuite.failures;$errors += [int]$xml.testsuite.errors
}
if($tests -lt 98 -or $failures -ne 0 -or $errors -ne 0){throw "Unit tests failed or missing: $tests / $failures / $errors"}
$memory=@(foreach($memoryFile in Get-ChildItem $taskReport -Filter '*.memory.json') {
    $run=Get-Content $memoryFile.FullName -Raw | ConvertFrom-Json
    $run | Add-Member -NotePropertyName artifact -NotePropertyValue $memoryFile.Name -PassThru
})
foreach($run in $memory) {if(!$run.memoryStopped -and $run.exitCode -ne 0){throw "Failed run: $($run.label)"}}
foreach($name in @('travel-deep','travel-regular','preview-ui')) {
    $run=$memory | Where-Object {$_.artifact -eq "$name.memory.json"}
    if(!$run -or $run.memoryStopped -or $run.exitCode -ne 0){throw "Required client run did not finish: $name"}
}
$guardStops=@($memory | Where-Object memoryStopped)
$guardCount=$guardStops.Count
$maxPrivate=($memory | Measure-Object peakPrivateMiB -Maximum).Maximum
$maxWorking=($memory | Measure-Object peakWorkingSetMiB -Maximum).Maximum
$maxSuccessfulPrivate=($memory | Where-Object {$_.exitCode -eq 0} | Measure-Object peakPrivateMiB -Maximum).Maximum
$build=Get-Content (Join-Path $taskRoot 'build/terrain-bug-build.log') -Raw
if(!$build.Contains('BUILD SUCCESSFUL')){throw 'Normal build did not succeed'}
$jar=Get-Item (Join-Path $taskRoot 'build/libs/serilis-26.3-0.6.0-beta.jar')
Add-Type -AssemblyName System.IO.Compression.FileSystem
$zip=[IO.Compression.ZipFile]::OpenRead($jar.FullName)
try {
    if(@($zip.Entries | Where-Object {$_.FullName -match '(Smoke|FixtureWorldWarnings).*\.class$'}).Count){throw 'Test hooks packaged in normal jar'}
    foreach($part in @('client/ViewAreaMixin.class','client/SectionOcclusionGraphStorageMixin.class','preview/ProgressivePreview.class')) {
        if(!@($zip.Entries | Where-Object {$_.FullName.EndsWith($part)}).Count){throw "Missing implementation in jar: $part"}
    }
} finally {$zip.Dispose()}
$metrics=[ordered]@{
    unitTests=$tests;failures=$failures;errors=$errors;renderScenes=12;previewUiPassed=$true
    baseline512=$baseline;fixed512=$fixed;default256=$default;finalDataIdentical=$true;finalImageIdentical=$true
    sameResolutionSpeedup=[Math]::Round($baseline.totalSeconds/$fixed.totalSeconds,3)
    peakPrivateMiB=$maxPrivate;peakWorkingSetMiB=$maxWorking;stopThresholdMiB=3840;pollingMilliseconds=500
    peakSuccessfulPrivateMiB=$maxSuccessfulPrivate;guardStoppedRuns=$guardStops
    jar=$jar.FullName;jarSha256=(Get-FileHash $jar.FullName).Hash;toolHooksPackaged=$false
    pending=@('Coarse distant-water colour/shape joins','Exact original reporter scene','Other graphics backends and GPUs','Multiplayer','Experimental cube option combinations','Long sessions and very large circumferences')
}
$metrics | ConvertTo-Json -Depth 8 | Set-Content (Join-Path $taskReport 'metrics.json')
$gallery=''
foreach($scene in @('before','after','travel-deep','travel-regular','preview-ui')) {
    $gallery+="<h2>$scene</h2><div class='gallery'>"
    foreach($file in Get-ChildItem (Join-Path $taskReport "$scene/screenshots") -Filter '*.png') {
        $url="$scene/screenshots/$($file.Name)";$gallery+="<figure><a href='$url'><img src='$url' loading='lazy'></a><figcaption>$($file.BaseName)</figcaption></figure>"
    }
    $gallery+='</div>'
}
$html=@"
<!doctype html><meta charset='utf-8'><title>Terrain visibility and preview checks</title>
<style>body{background:#111820;color:#e6e9ed;font:16px/1.5 system-ui;max-width:1400px;margin:32px auto;padding:0 24px}a{color:#95c9ff}.gallery{display:grid;grid-template-columns:repeat(auto-fit,minmax(360px,1fr));gap:14px}figure{margin:0;background:#202a35;padding:10px}img{width:100%;height:auto}table{border-collapse:collapse}td,th{padding:8px 16px;border:1px solid #586474;text-align:left}</style>
<h1>Terrain visibility and preview checks — 30 October 2026</h1>
<p>The visibility tree now uses world height instead of the resident section-ring height. The fixed saved scene renders native terrain with distant terrain enabled and disabled. Twelve additional captures cover turning, height changes and wrapping in deeper and ordinary Terran worlds.</p>
<p>Preview refinement reuses final samples, bounds row publication and painting, and retains bounded climate and cave working sets. The 512-pixel final data and saved diagnostic image match the baseline exactly. The new default uses 256 pixels; 512 remains configurable.</p>
<table><tr><th>Sampling run</th><th>Initial whole map</th><th>Final sampling</th></tr>
<tr><td>Previous 512 × 256</td><td>$($baseline.overviewSeconds) s</td><td>$($baseline.totalSeconds) s</td></tr>
<tr><td>Fixed 512 × 256</td><td>$($fixed.overviewSeconds) s</td><td>$($fixed.totalSeconds) s</td></tr>
<tr><td>Default 256 × 128</td><td>$($default.overviewSeconds) s</td><td>$($default.totalSeconds) s</td></tr></table>
<p>$tests unit tests passed. Actual creation-screen checks passed view reuse, rapid seed replacement and closure during rendering. Peak monitored private memory across successful runs: $maxSuccessfulPrivate MiB. Overall peak private memory: $maxPrivate MiB; working set: $maxWorking MiB. The guard stopped $guardCount exploratory travel attempts. Final clients ran after Gradle exited, with smaller heaps and LoD budgets. The guard stops at 3840 MiB and samples every 500 ms, so a sample can exceed its threshold before termination.</p>
<p>Pending: coarse distant-water colour/shape joins while fine tiles build, the exact original scene, other GPUs/backends, multiplayer, cube-option combinations, large circumferences and long sessions. These bounded checks do not establish complete rendering correctness or an FPS guarantee. Intermediate prototypes and their regressions remain in the report logs.</p>
<p><a href='metrics.json'>Structured metrics and jar hash</a> · <a href='preview-ui/preview-ui.txt'>Actual preview UI checks</a> · <a href='travel-deep/render.txt'>Deeper-world checks</a> · <a href='travel-regular/render.txt'>Ordinary-world checks</a></p>
$gallery
"@
[IO.File]::WriteAllText((Join-Path $taskReport 'index.html'),$html)
$metrics | ConvertTo-Json -Depth 8 -Compress
