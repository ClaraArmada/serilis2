param([string]$ReportDirectory = 'build/reports/terrain-systems-2026-10-25')
$ErrorActionPreference = 'Stop'
$workspace = (Resolve-Path "$PSScriptRoot/..").Path
$report = Join-Path $workspace $ReportDirectory
New-Item -ItemType Directory -Force $report | Out-Null
# Preserve the initial guarded measurements, made before the durable wrapper was added.
$earlierLogs = Join-Path $workspace 'build/reports/terrain-preview-2026-10-25'
Get-ChildItem -LiteralPath $earlierLogs -Filter 'systems-*' | ForEach-Object {
    $target = Join-Path $report $_.Name
    if (!(Test-Path -LiteralPath $target)) { Copy-Item -LiteralPath $_.FullName -Destination $target }
}
$runs = @(Get-ChildItem -LiteralPath $report -Filter '*.memory.json' | Sort-Object LastWriteTime | ForEach-Object {
    Get-Content -LiteralPath $_.FullName -Raw | ConvertFrom-Json
})
$peak = 0.0
foreach ($run in $runs) { $peak = [Math]::Max($peak, [Math]::Max($run.peakPrivateMiB, $run.peakWorkingSetMiB)) }
$unitCount = 0; $unitFailures = 0
Get-ChildItem -LiteralPath (Join-Path $workspace 'build/test-results/test') -Filter '*.xml' | ForEach-Object {
    [xml]$result = Get-Content -LiteralPath $_.FullName -Raw
    $unitCount += [int]$result.testsuite.tests; $unitFailures += [int]$result.testsuite.failures
}
$gameLog = Join-Path $report 'systems-gametest.log'
if (Test-Path -LiteralPath (Join-Path $report 'systems-reviewed-gametest.log')) { $gameLog = Join-Path $report 'systems-reviewed-gametest.log' }
$gamesPassed = (Get-Content -LiteralPath $gameLog -Raw) -match 'All 6 required tests passed'
$systems = Get-Content -LiteralPath (Join-Path $report 'systems/metrics.json') -Raw | ConvertFrom-Json
$snow = Get-Content -LiteralPath (Join-Path $report 'snow-pinned/metrics.json') -Raw | ConvertFrom-Json
$sourceFiles = @('ErosionFilter','TectonicTerrain','Hydrology','RegionalDrainage','SolubleCaves','KarstNetwork',
    'Strata','Formation','Geology','TerrainSections','ColumnProfile','SurfaceFeatures','CoastalLandforms','LandformRecipe')
$hashes = @($sourceFiles | ForEach-Object {
    $path = "src/main/java/net/github/claraworlddom/serilis/common/world/tectonic/$_.java"
    [ordered]@{path=$path; sha256=(Get-FileHash -LiteralPath (Join-Path $workspace $path) -Algorithm SHA256).Hash}
})
$hashes += @('src/main/java/net/github/claraworlddom/serilis/common/world/probe/GeoProbe.java',
    'src/test/java/net/github/claraworlddom/serilis/common/world/tectonic/TerrainSystemsTest.java',
    'tools/preview/diag/SystemsStudy.java','tools/preview/diag/SnowStudy.java','tools/RunTerrain.ps1','ROADMAP.md','docs/terrain-systems.md') | ForEach-Object {
    [ordered]@{path=$_; sha256=(Get-FileHash -LiteralPath (Join-Path $workspace $_) -Algorithm SHA256).Hash}
}
$manifest = [ordered]@{
    date='2026-10-25'; terrainSeeds=@('42','6349830439679693665'); width=32768; aspect=2; verticalScale=4
    minY=-1024; maxY=2031; unitTests=$unitCount; unitFailures=$unitFailures; sixGameTestsPassed=$gamesPassed
    peakProcessTreeMiB=$peak; stopThresholdMiB=3840; pollingMilliseconds=500; systems=$systems; snow=$snow
    runs=$runs; sources=$hashes
}
$manifest | ConvertTo-Json -Depth 10 | Set-Content -LiteralPath (Join-Path $report 'manifest.json') -Encoding utf8
function Escape([string]$value) { [System.Net.WebUtility]::HtmlEncode($value) }
function Card([string]$path, [string]$caption) {
    if (Test-Path -LiteralPath (Join-Path $report $path)) {
        "<figure><a href='$path'><img loading='lazy' src='$path' alt='$(Escape $caption)'></a><figcaption>$(Escape $caption)</figcaption></figure>"
    }
}
$pairs = ''
foreach ($frame in @(@('map0.png','Seed 42 mouth: 128 blocks square near (-13424, -784)'),
    @('map1.png','Seed 42 snow face: 128 blocks square near (-15504, 5360)'),
    @('section0.png','Deep section: x 472..855, z -2386, y -1024..349'),
    @('section1.png','Mouth section: x -13810..-13427, z -778, y -180..179'))) {
    $pairs += "<h3>$(Escape $frame[1])</h3><div class='pair'>"
    $pairs += Card "before/$($frame[0])" 'Before this pass — texture-average material colours'
    $pairs += Card "after/$($frame[0])" 'After — identical seed, coordinates and framing'
    $pairs += '</div>'
}
$gallery = ''
foreach ($entry in @(@('systems/coast-section.png','Actual hard-rock coast section; static notch/bench prototype'),
    @('systems/coast-plan.png','Actual hard-rock coast plan, 2 blocks/pixel'),
    @('systems/chalk-coast-section.png','Chalk coast, if found within the scout budget'),
    @('systems/karst-unfolded.png','Unfolded section along the eight trunk segments; horizontal scale varies by segment'),
    @('systems/karst-section.png','Straight section through the curved karst system'),
    @('systems/karst-plan.png','Selected karst inlet neighbourhood, 2 blocks/pixel'),
    @('systems/tributary-plan.png','A sampled tributary-head neighbourhood, 2 blocks/pixel'),
    @('systems/formation-section.png','Same deep transect coloured by formation ID, not material'))) {
    $gallery += Card $entry[0] $entry[1]
}
$snowCards = ''
foreach ($spacing in @(8,16,32)) { $snowCards += Card "snow-pinned/snow-$spacing.png" "Same fixed snow patch, $spacing-block derivative spacing" }
$memoryRows = ''
foreach ($run in $runs) {
    $memoryRows += "<tr><td><a href='$($run.label).log'>$(Escape $run.label)</a></td><td>$($run.seconds)</td><td>$($run.peakPrivateMiB)</td><td>$($run.peakWorkingSetMiB)</td><td>$($run.exitCode)</td></tr>"
}
$snowPercent = '{0:F2}' -f ($snow.fineCoarseMaterialDifferenceFraction * 100)
$peakGiB = '{0:F2}' -f ($peak / 1024)
$html = @"
<!doctype html><html lang='en'><meta charset='utf-8'><meta name='viewport' content='width=device-width, initial-scale=1'>
<title>Serilis terrain systems — 25 October 2026</title>
<style>
body{margin:0;background:#10171d;color:#e8edf0;font:16px/1.6 system-ui,sans-serif}main{max-width:1160px;margin:auto;padding:36px 24px}
h1{font-size:32px;line-height:1.2}h2{margin-top:42px}h3{font-size:18px}a{color:#9bcbd7}p{max-width:88ch}.muted,figcaption{color:#b6c4cd}
.pair,.gallery,.snow{display:grid;grid-template-columns:repeat(2,minmax(0,1fr));gap:18px}.snow{grid-template-columns:repeat(3,minmax(0,1fr))}
figure{margin:0;background:#1b2730;padding:14px;border-radius:10px}img{display:block;width:100%;max-height:600px;object-fit:contain;margin:auto;image-rendering:pixelated}figcaption{margin-top:12px;font-size:14px}
table{border-collapse:collapse;width:100%;font-size:14px}td,th{text-align:left;padding:9px;border-bottom:1px solid #34434e}.status{padding:18px;background:#213a39;border-radius:10px}
@media(max-width:700px){.pair,.gallery,.snow{grid-template-columns:1fr}main{padding:22px 14px}}
</style><main>
<p class='muted'>SERILIS / TERRAIN SYSTEMS / 25 OCTOBER 2026</p><h1>Connected systems, bounded work</h1>
<p>First implementation pass: shared erosion signals, rooted tributaries, host-checked karst graphs, formation provenance,
province hill recipes and a rocky-coast prototype. The height range and temporary rock-thickness settings are unchanged.</p>
<p class='status'>$unitCount unit tests, $unitFailures failures. Six server GameTests passed: $gamesPassed.
Measured peak process-tree memory: <strong>$peakGiB GiB</strong> ($peak MiB), with a 3840 MiB stop guard. No whole-world chunk generation.</p>
<p><a href='manifest.json'>Commands, metrics and source hashes</a> · <a href='../../../docs/terrain-systems.md'>Implementation, references and limits</a> · <a href='../../../ROADMAP.md'>Roadmap</a></p>
<h2>Matched exact-material views</h2><p>Images use the shared column/footprint path and texture-average colours. Click an image for its original size. These are generation previews, not screenshots of the client renderer.</p>$pairs
<h2>Actual system scouts</h2>
<p>$($systems.karstSystemsFound) karst systems found in $($systems.karstRegionsSearched) sampled districts;
$($systems.karstSolidCentreSamples)/$($systems.karstCentreSamples) trunk-centre samples were solid,
and $($systems.disconnectedKarstTrunks) sampled trunks failed six-neighbour voxel connectivity.
Side fissures still had $($systems.fissureSolidCentreSamples) solid centre sample(s). This does not establish player clearance or global cave frequency.</p>
<p>$($systems.tributaryBranches) branches in $($systems.tributaryRegions) catchments; $($systems.tributaryWetHeadSamples)/$($systems.tributaryHeadSamples)
sampled heads were wet after final terrain/water containment. A dry head is not evidence of perennial flow. The hard-rock notch is an actual positive sample;
the bounded seed-42 scout did not find a qualifying chalk notch, so Normandy-style chalk appearance remains unvalidated.</p>
<div class='gallery'>$gallery</div>
<h2>Fixed snow transition</h2><p>Seed 42, centre ($($snow.x), $($snow.z)), 2 blocks/pixel, 16,384 samples.
Fine/coarse material disagreement is $snowPercent%, versus the earlier 19.26% at this location. Terrain recipes also changed in this pass;
this is not an isolated snow-rule experiment. Retention and distant appearance still require client comparison with the supplied gully reference.</p><div class='snow'>$snowCards</div>
<h2>Bounded world overviews</h2><p>128 × 64 pixels at 256 blocks/pixel. These show macro coverage and cannot resolve small caves, benches or tributaries.</p>
<div class='pair'>$(Card 'world.png' 'Terrain seed 42')$(Card 'world-default.png' 'Default terrain seed 6349830439679693665')</div>
<h2>Coastal targets and remaining work</h2>
<p>The supplied photographs guide rock benches, pocket coves and cliffs. Chalk is kept distinct from marble. Implemented: cliff/bench profiles, notches and selected sea caves.
Still missing: explicit arches, isolated stacks/stumps, collapse stages, flint-derived shingle, wave/tide/transport systems and distant cliff-void geometry.</p>
<p>Also pending: independent basins away from coarse rivers, full geological event/deposit history, integration of fissures and conduit graphs, groundwater/sumps,
area-averaged distant snow, more seeds and actual play/cancellation/travel profiling. Implemented prototypes are not globally qualified systems.</p>
<h2>Memory and execution records</h2><p>Runs were sequential. The guard samples working set and private memory for each run's process tree every 500 ms;
it does not report total desktop RAM. Small local timings are recorded in the manifest and logs; they are not game frame times.</p>
<table><thead><tr><th>Run / full log</th><th>Seconds</th><th>Private MiB</th><th>Working-set MiB</th><th>Exit</th></tr></thead><tbody>$memoryRows</tbody></table>
</main></html>
"@
[System.IO.File]::WriteAllText((Join-Path $report 'index.html'), $html)
[pscustomobject]@{report=(Join-Path $report 'index.html');unitTests=$unitCount;unitFailures=$unitFailures;gameTestsPassed=$gamesPassed;peakProcessTreeMiB=$peak;runCount=$runs.Count}
