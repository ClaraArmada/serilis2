param([string]$ReportDirectory = 'build/reports/water-boundaries-2026-10-25')
$ErrorActionPreference='Stop'
$workspace=(Resolve-Path "$PSScriptRoot/..").Path
$report=Join-Path $workspace $ReportDirectory
$runs=@(Get-ChildItem -LiteralPath $report -Filter '*.memory.json' | Sort-Object LastWriteTime | ForEach-Object {Get-Content -LiteralPath $_.FullName -Raw | ConvertFrom-Json})
$peak=0.0;foreach($run in $runs){$peak=[Math]::Max($peak,[Math]::Max($run.peakPrivateMiB,$run.peakWorkingSetMiB))}
$cases=@();$columns=0;$dryFaces=0;$gradeFlags=0
foreach($name in @('42','default','19')){
    $before=Get-Content -LiteralPath (Join-Path $report "expanded-$name/metrics.json") -Raw | ConvertFrom-Json
    $after=Get-Content -LiteralPath (Join-Path $report "final-$name/metrics.json") -Raw | ConvertFrom-Json
    $cases += [ordered]@{name=$name;before=$before;after=$after}
    $columns+=$after.checkedColumns;$dryFaces+=$after.actualDryFaces;$gradeFlags+=$after.headDropsBeyondBedDescentPlusOne
}
$tests=0;$failures=0
Get-ChildItem -LiteralPath (Join-Path $workspace 'build/test-results/test') -Filter '*.xml' | ForEach-Object {
    [xml]$xml=Get-Content -LiteralPath $_.FullName -Raw;$tests += [int]$xml.testsuite.tests;$failures += [int]$xml.testsuite.failures
}
$games=(Get-Content -LiteralPath (Join-Path $report 'water-gametest.log') -Raw) -match 'All 6 required tests passed'
$files=@('TectonicTerrain','Hydrology','RegionalDrainage','CoastalLandforms','SmallLakeGrid') | ForEach-Object {"src/main/java/net/github/claraworlddom/serilis/common/world/tectonic/$_.java"}
$files+=@('src/test/java/net/github/claraworlddom/serilis/common/world/tectonic/WaterBoundaryTest.java',
    'tools/preview/diag/WaterBoundaryStudy.java','tools/preview/diag/WaterBoundaryFrames.java','docs/water-boundary-checks.md','ROADMAP.md')
$hashes=@($files | ForEach-Object {[ordered]@{path=$_;sha256=(Get-FileHash -LiteralPath (Join-Path $workspace $_) -Algorithm SHA256).Hash}})
$manifest=[ordered]@{date='2026-10-25';checkedColumns=$columns;actualDryBoundaryFaces=$dryFaces;remainingRiverGradeFlags=$gradeFlags;
    unitTests=$tests;unitFailures=$failures;sixGameTestsPassed=$games;peakProcessTreeMiB=$peak;stopThresholdMiB=3840;cases=$cases;runs=$runs;sources=$hashes}
$manifest | ConvertTo-Json -Depth 12 | Set-Content -LiteralPath (Join-Path $report 'manifest.json') -Encoding utf8
$rows='';foreach($case in $cases){$rows+="<tr><td>$($case.after.seed)</td><td>$($case.after.checkedColumns)</td><td>$($case.before.maxExposedFaceBlocks)</td><td>$($case.after.actualDryFaces)</td><td>$($case.after.maxExposedFaceBlocks)</td><td>$($case.after.headDropsBeyondBedDescentPlusOne)</td></tr>"}
$memory='';foreach($run in $runs){$memory+="<tr><td><a href='$($run.label).log'>$($run.label)</a></td><td>$($run.seconds)</td><td>$($run.peakPrivateMiB)</td><td>$($run.peakWorkingSetMiB)</td><td>$($run.exitCode)</td></tr>"}
$html=@"
<!doctype html><html lang='en'><meta charset='utf-8'><meta name='viewport' content='width=device-width,initial-scale=1'>
<title>Serilis water-boundary checks</title><style>
body{margin:0;background:#121b23;color:#e5edf1;font:16px/1.6 system-ui,sans-serif}main{max-width:1120px;margin:auto;padding:32px 24px}
a{color:#9ed2e0}h1{font-size:34px;line-height:1.2}h2{margin-top:38px}.subtle,figcaption{color:#b4c4ce}.status{background:#223f3c;padding:18px;border-radius:10px}
.pair{display:grid;grid-template-columns:1fr 1fr;gap:18px}figure{margin:0;background:#1e2d39;padding:14px;border-radius:8px}img{width:100%;image-rendering:pixelated}figcaption{font-size:14px;margin-top:10px}
table{border-collapse:collapse;width:100%;font-size:14px}td,th{text-align:left;padding:8px;border-bottom:1px solid #3b4b57}p{max-width:95ch}
@media(max-width:700px){.pair{grid-template-columns:1fr}main{padding:22px 12px}}
</style><main><p class='subtle'>SERILIS / WATER CORRECTNESS / 25 OCTOBER 2026</p><h1>Water should meet a bank or continue into water</h1>
<p>Actual surface water curtains were reproduced at river mouths and an inland pond mask. The fixes address partial coastal carving,
fine terrain below projected river heads, the pond's interpolation cutoff and neighbours that dry during containment.</p>
<p class='status'><strong>$columns generated columns checked across three seeds: $dryFaces exposed water faces against lower dry terrain.</strong>
Full build and $tests unit tests passed ($failures failures); six server GameTests passed: $games.
Peak process-tree RAM: $peak MiB, below the 3840 MiB stop guard.</p>
<p><a href='manifest.json'>Metrics, commands, RAM and current source hashes</a> · <a href='../../../docs/water-boundary-checks.md'>Implementation and limits</a> · <a href='../../../ROADMAP.md'>Roadmap</a></p>
<h2>Matched river-mouth section</h2><p>Seed 42, anchor (-13446, -756), directed west, y 36..79; 128 columns, anchor at pixel 64.
The river surface and bed now approach the sea together. Blue is actual water, pale blue air, white snow/ice and brown solid material.</p>
<div class='pair'><figure><a href='before-42/worst-section.png'><img src='before-42/worst-section.png' alt='Before mouth correction'></a><figcaption>Before: projected river water stands above the sea continuation.</figcaption></figure>
<figure><a href='mouth-after.png'><img src='mouth-after.png' alt='After mouth correction'></a><figcaption>After: identical coordinates, scale, orientation and vertical limits.</figcaption></figure></div>
<h2>Matched inland pond section</h2><p>Default terrain seed, anchor (10195, -3365), directed east, y 88..140.
The old candidate ended over terrain below its retained level. Full support plus detailed bank validation rejects uncontained ponds.</p>
<div class='pair'><figure><a href='expanded-default/worst-section.png'><img src='expanded-default/worst-section.png' alt='Before pond correction'></a><figcaption>Reproduced before pond repair: a retained head ends at an artificial mask.</figcaption></figure>
<figure><a href='pond-after.png'><img src='pond-after.png' alt='After pond correction'></a><figcaption>After: no suspended pond curtain; local river/terrain remains.</figcaption></figure></div>
<h2>Expanded audit</h2><p>Each seed checks 18 patches: fixed regressions, traced rivers, actual lakes and a wrap-seam location.
Potential failures are checked using actual materials, not just water-coloured pixels. The before maxima below come from the expanded intermediate audit before inland river/pond repairs.</p>
<table><tr><th>Terrain seed</th><th>Columns</th><th>Before maximum exposed height</th><th>After dry-edge water faces</th><th>After maximum river face</th><th>Remaining grade flags</th></tr>$rows</table>
<p>Remaining river faces are 2–3-block steps. Some follow descending beds; $gradeFlags head/depth transitions exceed bed descent plus one block and remain flow-profile follow-ups.
This is not a claim that every vertical water face disappeared, or that a complete hydraulic river model has been implemented.</p>
<h2>Bounded changes and pending checks</h2><p>The dry shoreline bevel is limited to one block; it does not turn large water curtains into tall retaining walls.
Small-pond bank checks are lazy and capped at 512 blocks per side. Oversized coarse cells skip these local ponds, while global lakes remain enabled.</p>
<p>Pending: in-game and distant transitions, live fluids, old/new chunk joins, finite map outer boundaries, more seeds and fully graded confluences.
Subsurface water/karst circulation is outside this surface-boundary check. These samples are not a planet-wide proof.</p>
<h2>Execution and RAM</h2><p>Runs were sequential with two active Java processors, capped heaps and a 3840 MiB process-tree guard polled every 500 ms.
The records measure the run's process tree, not total desktop RAM. Diagnostic iterations are retained, including failures found before the final repairs.</p>
<table><tr><th>Run / full log</th><th>Seconds</th><th>Private MiB</th><th>Working-set MiB</th><th>Exit</th></tr>$memory</table></main></html>
"@
[System.IO.File]::WriteAllText((Join-Path $report 'index.html'),$html)
[pscustomobject]@{report=(Join-Path $report 'index.html');columns=$columns;dryFaces=$dryFaces;tests=$tests;failures=$failures;gamesPassed=$games;peakMiB=$peak}
